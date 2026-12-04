// Bản desktop Tauri của app Quản lý Hồ sơ.
// Giao diện là file www/index.html (HTML/CSS/JS), Rust chỉ làm vỏ desktop.
// Mọi logic nghiệp vụ (IndexedDB, đồng bộ Supabase) vẫn chạy trong webview
// như trên bản Android/Web, nên không cần viết lại.
//
// Mã máy cho kích hoạt bản quyền: đọc MachineGuid của Windows từ registry
// (HKLM\SOFTWARE\Microsoft\Cryptography\MachineGuid). Giá trị này ổn định
// kể cả khi gỡ/cài lại app hoặc xóa dữ liệu, nên khóa gắn theo máy không
// bị mất. Chỉ đọc, không ghi registry.
// Pop-up nhắc hạn dùng Emitter (emit event sang cửa sổ pop-up / chính)
// và Manager (lấy cửa sổ theo label). Chỉ dùng trong lệnh desktop.
#[cfg(desktop)]
use tauri::{Emitter, Manager};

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


// --- Pop-up nhắc hạn cửa sổ riêng (desktop, kèm toast Windows) ---
// Cửa sổ pop-up khai báo sẵn trong tauri.conf.json (label
// "qlhs-reminder-popup", visible:false, load www/popup.html từ lúc app mở).
// Cửa sổ chính chỉ gọi các lệnh dưới đây — KHÔNG tự tạo cửa sổ động —
// nên không cần quyền tạo cửa sổ, và pop-up đã load sẵn listener từ lúc
// app mở nên emit không bị mất do race lúc tạo cửa sổ. Lệnh Rust là
// đường chính; JS cửa sổ chính còn có fallback phát event trực tiếp
// nếu lệnh này lỗi (xem showReminderPopup trong www/index.html).
#[cfg(desktop)]
#[tauri::command]
fn show_reminder_popup(app: tauri::AppHandle, payload: serde_json::Value) -> Result<(), String> {
    let Some(window) = app.get_webview_window("qlhs-reminder-popup") else {
        return Err("popup window not found".to_string());
    };
    // Emit trước, show sau: listener trong popup.html đã đăng ký từ lúc load.
    let _ = app.emit_to(
        "qlhs-reminder-popup",
        "qlhs-reminder-show",
        payload,
    );
    // Đặt góc dưới-phải màn hình chứa cửa sổ chính (best-effort: lỗi thì
    // giữ vị trí mặc định của cửa sổ). Trừ ~64px cho taskbar Windows.
    if let Ok(Some(monitor)) = window.current_monitor() {
        let scale = window.scale_factor().unwrap_or(1.0);
        let w = (420.0 * scale) as i32;
        let h = (240.0 * scale) as i32;
        let x = monitor.position().x + monitor.size().width as i32 - w - (16.0 * scale) as i32;
        let y = monitor.position().y + monitor.size().height as i32 - h - (64.0 * scale) as i32;
        let _ = window.set_position(tauri::Position::Physical(tauri::PhysicalPosition::new(
            x, y,
        )));
    }
    // Chỉ show, KHÔNG set_focus: pop-up nổi lên nhưng không cướp bàn phím
    // khi người dùng đang gõ ở chỗ khác (Word, trình duyệt...).
    window.show().map_err(|e| e.to_string())?;
    Ok(())
}

#[cfg(desktop)]
#[tauri::command]
fn hide_reminder_popup(app: tauri::AppHandle) -> Result<(), String> {
    if let Some(window) = app.get_webview_window("qlhs-reminder-popup") {
        window.hide().map_err(|e| e.to_string())?;
    }
    Ok(())
}

#[cfg(desktop)]
#[tauri::command]
fn open_reminder_case(app: tauri::AppHandle, module: String, code: String) -> Result<(), String> {
    if let Some(main) = app.get_webview_window("main") {
        let _ = main.show();
        let _ = main.set_focus();
    }
    // Cửa sổ chính nghe event "qlhs-open-case" rồi gọi viewDetail(code).
    let _ = app.emit_to(
        "main",
        "qlhs-open-case",
        serde_json::json!({"module": module, "code": code}),
    );
    if let Some(popup) = app.get_webview_window("qlhs-reminder-popup") {
        let _ = popup.hide();
    }
    Ok(())
}

#[cfg(desktop)]
#[tauri::command]
fn snooze_reminder_popup(
    app: tauri::AppHandle,
    keys: Vec<String>,
    until_ms: i64,
) -> Result<(), String> {
    // Cửa sổ chính nghe event "qlhs-reminder-snoozed" rồi lưu mốc hoãn
    // vào localStorage + hẹn lại (xem bindPopupEvents trong index.html).
    // until_ms do JS ở pop-up tính (giờ hiện tại + 15 phút) để Rust
    // khỏi cần thêm dependency tính giờ (chrono).
    let _ = app.emit_to(
        "main",
        "qlhs-reminder-snoozed",
        serde_json::json!({"keys": keys, "untilMs": until_ms}),
    );
    if let Some(popup) = app.get_webview_window("qlhs-reminder-popup") {
        let _ = popup.hide();
    }
    Ok(())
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
            install_app_update,
            #[cfg(desktop)]
            show_reminder_popup,
            #[cfg(desktop)]
            hide_reminder_popup,
            #[cfg(desktop)]
            open_reminder_case,
            #[cfg(desktop)]
            snooze_reminder_popup
        ])
        .on_window_event(|window, event| {
            // Nút X của pop-up chỉ ẩn cửa sổ, không hủy nó: cửa sổ khai
            // báo sẵn, hủy rồi thì lần nhắc sau không show lại được.
            if window.label() == "qlhs-reminder-popup" {
                if let tauri::WindowEvent::CloseRequested { api, .. } = event {
                    api.prevent_close();
                    let _ = window.hide();
                }
            }
        })
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
