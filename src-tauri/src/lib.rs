// Bản desktop Tauri của app Quản lý Hồ sơ.
// Giao diện là file www/index.html (HTML/CSS/JS), Rust chỉ làm vỏ desktop.
// Mọi logic nghiệp vụ (IndexedDB, đồng bộ Supabase) vẫn chạy trong webview
// như trên bản Android/Web, nên không cần viết lại.
//
// Mã máy cho kích hoạt bản quyền: đọc MachineGuid của Windows từ registry
// (HKLM\SOFTWARE\Microsoft\Cryptography\MachineGuid). Giá trị này ổn định
// kể cả khi gỡ/cài lại app hoặc xóa dữ liệu, nên khóa gắn theo máy không
// bị mất. Chỉ đọc, không ghi registry.
#[tauri::command]
fn get_machine_id() -> Option<String> {
    #[cfg(target_os = "windows")]
    {
        use winreg::enums::*;
        use winreg::RegKey;
        let hklm = RegKey::predef(HKEY_LOCAL_MACHINE);
        if let Ok(key) = hklm.open_subkey("SOFTWARE\\Microsoft\\Cryptography") {
            if let Ok(guid) = key.get_value::<String, _>("MachineGuid") {
                let guid = guid.trim().to_string();
                if !guid.is_empty() {
                    return Some(guid);
                }
            }
        }
        None
    }
    #[cfg(not(target_os = "windows"))]
    {
        None
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_notification::init())
        .plugin(tauri_plugin_autostart::init(
            tauri_plugin_autostart::MacosLauncher::LaunchAgent,
            None,
        ))
        .invoke_handler(tauri::generate_handler![get_machine_id])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
