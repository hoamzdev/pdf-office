#!/usr/bin/env bash
set -euo pipefail

project_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$project_dir"

if [[ ! -f .env ]]; then
    bash scripts/init-env.sh
fi

echo "Starting mysql, backend, nginx and quick-tunnel..."
docker compose --profile quick-tunnel up -d --build --wait

url=""
for _ in $(seq 1 30); do
    url="$(docker compose --profile quick-tunnel logs quick-tunnel 2>&1 | grep -oE 'https://[a-z0-9-]+\.trycloudflare\.com' | tail -n1 || true)"
    if [[ -n "$url" ]]; then
        break
    fi
    sleep 1
done

if [[ -z "$url" ]]; then
    echo "Could not detect trycloudflare.com URL from quick-tunnel logs." >&2
    docker compose --profile quick-tunnel logs --tail=30 quick-tunnel >&2
    exit 1
fi

redirect_uri="${url}/login/oauth2/code/google"
cors_origins="http://tauri.localhost,https://tauri.localhost,${url},http://localhost:5173"

python3 - "$url" "$redirect_uri" "$cors_origins" <<'PY'
import sys
from pathlib import Path

url, redirect_uri, cors_origins = sys.argv[1:4]
env_path = Path(".env")
lines = env_path.read_text(encoding="utf-8").splitlines()
updates = {
    "FRONTEND_URL": url,
    "GOOGLE_REDIRECT_URI": redirect_uri,
    "CORS_ALLOWED_ORIGINS": cors_origins,
    "AUTH_COOKIE_SECURE": "true",
}
seen = set()
out = []
for line in lines:
    key = line.split("=", 1)[0] if "=" in line and not line.lstrip().startswith("#") else None
    if key in updates:
        out.append(f"{key}={updates[key]}")
        seen.add(key)
    else:
        out.append(line)
for key, value in updates.items():
    if key not in seen:
        out.append(f"{key}={value}")
env_path.write_text("\n".join(out) + "\n", encoding="utf-8")
PY

echo "Updating backend with URL: $url"
docker compose up -d backend
docker compose restart nginx

echo ""
echo "================================================================="
echo "Web & Backend URL : $url"
echo "Google Redirect   : $redirect_uri"
echo "================================================================="
echo "Neu dung Google login, them Google Redirect tren vao Google Cloud Console:"
echo "  https://console.cloud.google.com/apis/credentials"
