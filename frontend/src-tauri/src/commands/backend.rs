#[tauri::command]
pub fn get_backend_port() -> Option<u16> {
    None
}

#[tauri::command]
pub fn start_backend() -> Result<(), String> {
    Err("Connect to your HHV PDF server to use this client".to_string())
}
