use tauri::{AppHandle, State};

use super::google_drive_oauth::{self, GoogleDriveResult};
use crate::state::connection_state::AppConnectionState;

#[tauri::command]
pub async fn google_drive_authorize(
    app_handle: AppHandle,
    window: tauri::WebviewWindow,
    state: State<'_, AppConnectionState>,
    client_id: String,
    client_secret: Option<String>,
    pick_files: bool,
    folders_only: bool,
    write_access: Option<bool>,
) -> Result<GoogleDriveResult, String> {
    if super::connection::get_connection_config(app_handle, state)
        .await?
        .local_processing_only
    {
        return Err("Chế độ chỉ xử lý trên thiết bị không cho phép kết nối Google Drive.".into());
    }
    let result = google_drive_oauth::authorize(
        client_id,
        client_secret,
        pick_files,
        folders_only,
        write_access.unwrap_or(false),
        |url| {
            tauri_plugin_opener::open_url(url, None::<&str>)
                .map_err(|_| "Không mở được trình duyệt. Hãy kiểm tra trình duyệt mặc định.".into())
        },
    )
    .await;
    let _ = window.set_focus();
    result
}

#[tauri::command]
pub async fn google_drive_refresh(
    app_handle: AppHandle,
    state: State<'_, AppConnectionState>,
    client_id: String,
    client_secret: Option<String>,
    refresh_token: String,
) -> Result<GoogleDriveResult, String> {
    if super::connection::get_connection_config(app_handle, state)
        .await?
        .local_processing_only
    {
        return Err("Chế độ chỉ xử lý trên thiết bị không cho phép kết nối Google Drive.".into());
    }
    google_drive_oauth::refresh_access_token(client_id, client_secret, refresh_token).await
}
