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

// --- Cập nhật phần mềm (chỉ bản desktop Tauri) ---
// App tự kiểm tra bản mới trên GitHub Releases (latest.json), tải gói cập nhật
// đã ký, cài đặt tại chỗ rồi tự khởi động lại — không cần gỡ bản cũ.
// Chữ ký Ed25519 của gói cập nhật được kiểm tra bằng khóa công khai trong
// tauri.conf.json (plugins.updater.pubkey); khóa riêng chỉ nằm ở CI (secret
// TAURI_SIGNING_PRIVATE_KEY), không có trong repo.
#[cfg(desktop)]
#[tauri::command]
async fn check_app_update(app: tauri::AppHandle) -> Result<serde_json::Value, String> {
    use tauri_plugin_updater::UpdaterExt;
    let update = app
        .updater()
        .map_err(|e| e.to_string())?
        .check()
        .await
        .map_err(|e| e.to_string())?;
    match update {
        Some(u) => Ok(serde_json::json!({
            "available": true,
            "currentVersion": u.current_version,
            "version": u.version,
            "notes": u.body.clone().unwrap_or_default(),
        })),
        None => Ok(serde_json::json!({
            "available": false,
            "currentVersion": app.package_info().version.to_string(),
            "version": null,
            "notes": "",
        })),
    }
}

#[cfg(desktop)]
#[tauri::command]
async fn install_app_update(app: tauri::AppHandle) -> Result<(), String> {
    use tauri_plugin_updater::UpdaterExt;
    let update = app
        .updater()
        .map_err(|e| e.to_string())?
        .check()
        .await
        .map_err(|e| e.to_string())?;
    let Some(update) = update else {
        return Ok(());
    };
    update
        .download_and_install(|_, _| {}, || {})
        .await
        .map_err(|e| e.to_string())?;
    // restart() không bao giờ trả về (kiểu `!`): app tắt và mở lại bản mới.
    app.restart()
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
        .setup(|app| {
            // Updater đăng ký trong setup (theo hướng dẫn Tauri v2), không
            // gắn trực tiếp vào Builder như các plugin khác.
            #[cfg(desktop)]
            app.handle()
                .plugin(tauri_plugin_updater::Builder::new().build())?;
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_machine_id,
            #[cfg(desktop)]
            check_app_update,
            #[cfg(desktop)]
            install_app_update
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
