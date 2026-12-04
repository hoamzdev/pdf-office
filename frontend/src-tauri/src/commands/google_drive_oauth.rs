//! Google installed-app OAuth + PKCE, with the picker hosted in the system browser.
use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine as _};
use rand::{distr::Alphanumeric, RngExt};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::time::{Duration, Instant};
use tiny_http::{Header, Response, Server, StatusCode};
use url::Url;

const DRIVE_FILE_SCOPE: &str = "https://www.googleapis.com/auth/drive.file";
const DRIVE_READ_SCOPE: &str = "https://www.googleapis.com/auth/drive.readonly";
const CALLBACK_PATH: &str = "/google-drive/callback";

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GoogleDriveResult {
    access_token: String,
    expires_in: u64,
    refresh_token: Option<String>,
    picked_file_ids: Vec<String>,
}

#[derive(Deserialize)]
struct TokenResponse {
    access_token: String,
    expires_in: u64,
    refresh_token: Option<String>,
    scope: Option<String>,
}

fn random_string() -> String {
    rand::rng()
        .sample_iter(Alphanumeric)
        .take(64)
        .map(char::from)
        .collect()
}

fn code_challenge(verifier: &str) -> String {
    URL_SAFE_NO_PAD.encode(Sha256::digest(verifier.as_bytes()))
}

fn authorization_url(
    client_id: &str,
    redirect: &str,
    state: &str,
    verifier: &str,
    pick_files: bool,
    folders_only: bool,
    write_access: bool,
) -> Url {
    let mut url =
        Url::parse("https://accounts.google.com/o/oauth2/v2/auth").expect("constant Google URL");
    let scope = if pick_files || write_access {
        DRIVE_FILE_SCOPE
    } else {
        DRIVE_READ_SCOPE
    };
    {
        let mut query = url.query_pairs_mut();
        query.extend_pairs([
            ("client_id", client_id),
            ("redirect_uri", redirect),
            ("response_type", "code"),
            ("scope", scope),
            ("include_granted_scopes", "false"),
            ("state", state),
            ("code_challenge", &code_challenge(verifier)),
            ("code_challenge_method", "S256"),
            ("prompt", "consent select_account"),
            ("access_type", if pick_files { "online" } else { "offline" }),
        ]);
        if pick_files {
            query.append_pair("trigger_onepick", "true");
            query.append_pair(
                "allow_multiple",
                if folders_only { "false" } else { "true" },
            );
            if folders_only {
                query.append_pair("allow_folder_selection", "true");
                query.append_pair("mimetypes", "application/vnd.google-apps.folder");
            }
        }
    }
    url
}

/// Ignore unrelated requests, and require a single matching state before using a code.
fn parse_callback(raw: &str, expected_state: &str) -> Result<(String, Vec<String>), String> {
    let url = Url::parse(&format!("http://127.0.0.1{raw}"))
        .map_err(|_| "Callback Google Drive không hợp lệ.")?;
    if url.path() != CALLBACK_PATH {
        return Err("Đường dẫn callback không hợp lệ.".into());
    }
    let pairs: Vec<_> = url.query_pairs().collect();
    let states: Vec<_> = pairs.iter().filter(|(key, _)| key == "state").collect();
    if states.len() != 1 || states[0].1 != expected_state {
        return Err("Không xác minh được phiên đăng nhập Google Drive.".into());
    }
    if pairs.iter().any(|(key, _)| key == "error") {
        return Err("Đã hủy hoặc chưa cấp quyền truy cập Google Drive.".into());
    }
    let codes: Vec<_> = pairs.iter().filter(|(key, _)| key == "code").collect();
    if codes.len() != 1 || codes[0].1.is_empty() {
        return Err("Google không trả về mã đăng nhập.".into());
    }
    let file_ids = pairs
        .iter()
        .find(|(key, _)| key == "picked_file_ids")
        .map(|(_, value)| {
            value
                .split(',')
                .filter(|id| !id.is_empty())
                .map(str::to_owned)
                .collect()
        })
        .unwrap_or_default();
    Ok((codes[0].1.to_string(), file_ids))
}

fn browser_response(message: &str, status: u16) -> Response<std::io::Cursor<Vec<u8>>> {
    Response::from_string(format!("<!doctype html><html lang=\"vi\"><meta charset=\"utf-8\"><title>HVH PDF — Google Drive</title><body><h1>HVH PDF</h1><p>{message}</p><p>Bạn có thể đóng tab này và quay lại ứng dụng.</p></body></html>"))
        .with_status_code(StatusCode(status))
        .with_header(Header::from_bytes("Content-Type", "text/html; charset=utf-8").expect("constant header"))
        .with_header(Header::from_bytes("Cache-Control", "no-store").expect("constant header"))
        .with_header(Header::from_bytes("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'").expect("constant header"))
}

pub async fn authorize(
    client_id: String,
    client_secret: Option<String>,
    pick_files: bool,
    folders_only: bool,
    write_access: bool,
    open_browser: impl FnOnce(&str) -> Result<(), String>,
) -> Result<GoogleDriveResult, String> {
    if client_id.trim().is_empty() || !client_id.ends_with(".apps.googleusercontent.com") {
        return Err("OAuth Client ID cho desktop chưa hợp lệ.".into());
    }
    let verifier = random_string();
    let oauth_state = random_string();
    let server =
        Server::http("127.0.0.1:0").map_err(|_| "Không mở được cổng nhận kết quả Google Drive.")?;
    let port = server
        .server_addr()
        .to_ip()
        .ok_or("Không tạo được callback Google Drive.")?
        .port();
    let redirect = format!("http://127.0.0.1:{port}{CALLBACK_PATH}");
    let auth_url = authorization_url(
        &client_id,
        &redirect,
        &oauth_state,
        &verifier,
        pick_files,
        folders_only,
        write_access,
    );
    open_browser(auth_url.as_str())?;

    let (code, picked_file_ids) = tokio::task::spawn_blocking(move || {
        let deadline = Instant::now() + Duration::from_secs(180);
        while Instant::now() < deadline {
            let Some(request) = server
                .recv_timeout(Duration::from_secs(1))
                .map_err(|_| "Lỗi nhận callback Google Drive.")?
            else {
                continue;
            };
            if request.method() != &tiny_http::Method::Get
                || !request.url().starts_with(&format!("{CALLBACK_PATH}?"))
            {
                let _ = request.respond(browser_response("Đường dẫn không hợp lệ.", 404));
                continue;
            }
            let parsed = parse_callback(request.url(), &oauth_state);
            // Unrelated/mismatched requests must not consume the pending OAuth flow.
            let valid_state = Url::parse(&format!("http://127.0.0.1{}", request.url()))
                .ok()
                .map(|url| {
                    url.query_pairs()
                        .filter(|(key, _)| key == "state")
                        .map(|(_, value)| value.into_owned())
                        .collect::<Vec<_>>()
                        == [oauth_state.clone()]
                })
                .unwrap_or(false);
            if !valid_state {
                let _ = request.respond(browser_response(
                    "Không xác minh được phiên đăng nhập.",
                    400,
                ));
                continue;
            }
            let message = if parsed.is_ok() {
                "Đã nhận lựa chọn Google Drive. HVH PDF đang hoàn tất kết nối."
            } else {
                "Kết nối Google Drive đã bị hủy hoặc không hợp lệ."
            };
            let _ = request.respond(browser_response(
                message,
                if parsed.is_ok() { 200 } else { 400 },
            ));
            return parsed;
        }
        Err("Hết thời gian chờ Google Drive. Hãy thử lại trong ứng dụng.".into())
    })
    .await
    .map_err(|_| "Không nhận được kết quả Google Drive.")??;

    let client = reqwest::Client::builder()
        .timeout(Duration::from_secs(30))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|_| "Không tạo được kết nối Google.")?;
    let mut token_form = vec![
        ("client_id", client_id.as_str()),
        ("code", code.as_str()),
        ("code_verifier", verifier.as_str()),
        ("grant_type", "authorization_code"),
        ("redirect_uri", redirect.as_str()),
    ];
    if let Some(secret) = client_secret
        .as_deref()
        .map(str::trim)
        .filter(|value| !value.is_empty())
    {
        token_form.push(("client_secret", secret));
    }
    let response = client
        .post("https://oauth2.googleapis.com/token")
        .form(&token_form)
        .send()
        .await
        .map_err(|_| "Không kết nối được Google để hoàn tất đăng nhập.")?;
    if !response.status().is_success() {
        let status = response.status().as_u16();
        let detail = response.text().await.unwrap_or_default();
        log::error!("Google Drive token exchange failed ({status}): {detail}");
        return Err("Có lỗi xảy ra khi kết nối Google Drive. Vui lòng thử lại.".into());
    }
    let token: TokenResponse = response
        .json()
        .await
        .map_err(|_| "Kết quả đăng nhập Google không hợp lệ.")?;
    if token.access_token.is_empty()
        || token.scope.as_ref().is_some_and(|scope| {
            !scope.split_whitespace().any(|value| {
                value
                    == if pick_files || write_access {
                        DRIVE_FILE_SCOPE
                    } else {
                        DRIVE_READ_SCOPE
                    }
            })
        })
    {
        return Err("Bạn chưa cấp quyền Google Drive cho HVH PDF.".into());
    }
    Ok(GoogleDriveResult {
        access_token: token.access_token,
        expires_in: token.expires_in,
        refresh_token: token.refresh_token,
        picked_file_ids,
    })
}

pub async fn refresh_access_token(
    client_id: String,
    client_secret: Option<String>,
    refresh_token: String,
) -> Result<GoogleDriveResult, String> {
    if client_id.trim().is_empty() || !client_id.ends_with(".apps.googleusercontent.com") {
        return Err("OAuth Client ID cho desktop chưa hợp lệ.".into());
    }
    if refresh_token.trim().is_empty() {
        return Err("Phiên Google Drive đã hết hạn. Vui lòng đăng nhập lại.".into());
    }
    let client = reqwest::Client::builder()
        .timeout(Duration::from_secs(30))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|_| "Không tạo được kết nối Google.")?;
    let mut token_form = vec![
        ("client_id", client_id.as_str()),
        ("refresh_token", refresh_token.as_str()),
        ("grant_type", "refresh_token"),
    ];
    if let Some(secret) = client_secret
        .as_deref()
        .map(str::trim)
        .filter(|value| !value.is_empty())
    {
        token_form.push(("client_secret", secret));
    }
    let response = client
        .post("https://oauth2.googleapis.com/token")
        .form(&token_form)
        .send()
        .await
        .map_err(|_| "Không kết nối được Google để làm mới phiên đăng nhập.")?;
    if !response.status().is_success() {
        let status = response.status().as_u16();
        let detail = response.text().await.unwrap_or_default();
        log::error!("Google Drive token refresh failed ({status}): {detail}");
        return Err("Phiên Google Drive đã hết hạn. Vui lòng đăng nhập lại.".into());
    }
    let token: TokenResponse = response
        .json()
        .await
        .map_err(|_| "Kết quả làm mới phiên Google không hợp lệ.")?;
    if token.access_token.is_empty() {
        return Err("Phiên Google Drive không hợp lệ. Vui lòng đăng nhập lại.".into());
    }
    Ok(GoogleDriveResult {
        access_token: token.access_token,
        expires_in: token.expires_in,
        refresh_token: token.refresh_token.or(Some(refresh_token)),
        picked_file_ids: Vec::new(),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pkce_matches_rfc7636_vector() {
        assert_eq!(
            code_challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        );
    }

    #[test]
    fn picker_url_uses_native_pkce_and_folder_filter() {
        let url = authorization_url(
            "client",
            "http://127.0.0.1:1234/google-drive/callback",
            "state",
            "verifier",
            true,
            true,
            false,
        );
        let params: std::collections::HashMap<_, _> = url.query_pairs().collect();
        assert_eq!(params["trigger_onepick"], "true");
        assert_eq!(params["allow_folder_selection"], "true");
        assert_eq!(params["allow_multiple"], "false");
        assert_eq!(params["code_challenge_method"], "S256");
        assert_eq!(params["scope"], DRIVE_FILE_SCOPE);
        assert!(!params.contains_key("client_secret"));
    }

    #[test]
    fn browse_and_upload_request_one_scope_each() {
        for (write_access, scope) in [(false, DRIVE_READ_SCOPE), (true, DRIVE_FILE_SCOPE)] {
            let url = authorization_url(
                "client",
                "http://127.0.0.1:1234/google-drive/callback",
                "state",
                "verifier",
                false,
                false,
                write_access,
            );
            let params: std::collections::HashMap<_, _> = url.query_pairs().collect();
            assert_eq!(params["scope"], scope);
            assert_eq!(params["include_granted_scopes"], "false");
            assert_eq!(params["access_type"], "offline");
            assert!(!params.contains_key("trigger_onepick"));
        }
    }

    #[test]
    fn parses_selection_and_decodes_code() {
        assert_eq!(
            parse_callback(
                "/google-drive/callback?state=nonce&code=a%2Bb&picked_file_ids=one,two",
                "nonce"
            )
            .unwrap(),
            ("a+b".into(), vec!["one".into(), "two".into()])
        );
    }

    #[test]
    fn rejects_missing_wrong_or_duplicate_state() {
        for query in [
            "code=c",
            "state=wrong&code=c",
            "state=nonce&state=wrong&code=c",
        ] {
            assert!(parse_callback(&format!("{CALLBACK_PATH}?{query}"), "nonce").is_err());
        }
    }

    #[test]
    fn rejects_denial_and_missing_or_duplicate_code() {
        for query in [
            "state=nonce&error=access_denied",
            "state=nonce",
            "state=nonce&code=a&code=b",
        ] {
            assert!(parse_callback(&format!("{CALLBACK_PATH}?{query}"), "nonce").is_err());
        }
    }

    #[test]
    fn loopback_ignores_unrelated_requests_and_returns_consent_denial() {
        use std::io::{Read, Write};
        let runtime = tokio::runtime::Runtime::new().unwrap();
        let result = runtime.block_on(authorize(
            "test.apps.googleusercontent.com".into(),
            Some("test-secret".into()),
            true,
            false,
            false,
            |auth_url| {
                let auth = Url::parse(auth_url).unwrap();
                let params: std::collections::HashMap<_, _> = auth.query_pairs().collect();
                let redirect = Url::parse(&params["redirect_uri"]).unwrap();
                let state = params["state"].to_string();
                std::thread::spawn(move || {
                    for (path, status) in [
                        ("/favicon.ico".to_string(), "404"),
                        (format!("{CALLBACK_PATH}?state=wrong&code=bad"), "400"),
                        (
                            format!("{CALLBACK_PATH}?state={state}&error=access_denied"),
                            "400",
                        ),
                    ] {
                        let mut stream =
                            std::net::TcpStream::connect(("127.0.0.1", redirect.port().unwrap()))
                                .unwrap();
                        stream
                            .set_read_timeout(Some(Duration::from_secs(5)))
                            .unwrap();
                        write!(
                            stream,
                            "GET {path} HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n"
                        )
                        .unwrap();
                        let mut response = String::new();
                        stream.read_to_string(&mut response).unwrap();
                        assert!(response.starts_with(&format!("HTTP/1.1 {status}")));
                    }
                });
                Ok(())
            },
        ));
        let error = result.err().unwrap();
        assert!(error.contains("hủy"), "{error}");
    }
}
