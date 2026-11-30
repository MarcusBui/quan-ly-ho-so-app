// Bản desktop Tauri của app Quản lý Hồ sơ.
// Giao diện là file www/index.html (HTML/CSS/JS), Rust chỉ làm vỏ desktop.
// Mọi logic nghiệp vụ (IndexedDB, đồng bộ Supabase) vẫn chạy trong webview
// như trên bản Android/Web, nên không cần viết lại.
#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_notification::init())
        .plugin(tauri_plugin_autostart::init(
            tauri_plugin_autostart::MacosLauncher::LaunchAgent,
            None,
        ))
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
