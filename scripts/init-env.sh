#!/usr/bin/env bash
set -euo pipefail

project_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$project_dir"

if [[ -e .env ]]; then
    echo '.env already exists; leaving it unchanged.'
    exit 0
fi

command -v openssl >/dev/null || { echo 'openssl is required to generate secrets.' >&2; exit 1; }
mysql_password="$(openssl rand -hex 24)"
mysql_root_password="$(openssl rand -hex 24)"
jwt_secret="$(openssl rand -hex 32)"

umask 077
(
    set -o noclobber
    while IFS= read -r line || [[ -n "$line" ]]; do
        case "$line" in
            MYSQL_PASSWORD=*) echo "MYSQL_PASSWORD=$mysql_password" ;;
            MYSQL_ROOT_PASSWORD=*) echo "MYSQL_ROOT_PASSWORD=$mysql_root_password" ;;
            SPRING_DATASOURCE_PASSWORD=*) echo "SPRING_DATASOURCE_PASSWORD=$mysql_password" ;;
            JWT_SECRET=*) echo "JWT_SECRET=$jwt_secret" ;;
            *) printf '%s\n' "$line" ;;
        esac
    done < .env.example > .env
)
echo 'Created .env with random secrets. Do not commit this file.'
