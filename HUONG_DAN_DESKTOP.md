# Hướng dẫn chạy bản Desktop (Tauri + Rust) — Quản lý Hồ sơ

Bản desktop dùng **Tauri 2**: giao diện vẫn là `www/index.html` như bản
Android/Web, phần lõi chạy bằng Rust nên app nhẹ (vài MB) và mở rất nhanh.
Không cần viết lại giao diện.

## 1. Cài đặt trên máy Windows (chỉ làm 1 lần)

1. **Rust**: vào https://rustup.rs, tải `rustup-init.exe` và cài mặc định.
   Kiểm tra: mở PowerShell/Terminal mới, gõ `rustc --version` (phải ra số
   phiên bản, ví dụ `1.8x`).
2. **Node.js 20 trở lên**: https://nodejs.org (bản LTS). Kiểm tra:
   `node --version`.
3. **Visual Studio Build Tools** (phần C++): tải
   https://visualstudio.microsoft.com/visual-cpp-build-tools/, lúc cài tick
   chọn **Desktop development with C++**. (Tauri cần nó để biên dịch Rust
   trên Windows.)
4. **WebView2**: Windows 10/11 thường đã có sẵn. Nếu chưa, tải tại
   https://developer.microsoft.com/microsoft-edge/webview2/.

## 2. Tạo icon cho app (chỉ làm 1 lần)

Repo chỉ lưu file gốc `src-tauri/icons/icon.svg` (file ảnh nhị phân không
đẩy lên GitHub bằng công cụ hiện tại được). Chạy 1 lệnh này để Tauri tự
sinh đủ các cỡ icon (PNG, .ico cho Windows, .icns cho macOS):

```powershell
cd <thư mục repo quan-ly-ho-so-app>
npm install
npm run desktop:icons
```

## 3. Chạy thử (dev)

```powershell
npm run desktop:dev
```

Lệnh này mở một cửa sổ desktop chạy đúng app trong `www/`. Sửa
`www/index.html` rồi lưu là cửa sổ tự tải lại.

## 4. Đóng gói ra file cài đặt

```powershell
npm run desktop:build
```

File cài đặt nằm ở:

```
src-tauri\target\release\bundle\nsis\Quản lý Hồ sơ_1.0.0_x64-setup.exe
```

Gửi file đó cho máy khác cài là dùng được, không cần cài thêm gì.

> Chỉ có bản .exe (NSIS), không có .msi: tên app có dấu tiếng Việt nên
> WiX không đóng gói được MSI (MSI của WiX v3 chỉ dùng được bảng mã
> 1 byte, mà cả 1252 lẫn 1258 đều thiếu chữ ả, ồ, ý). Giữ nguyên tên
> tiếng Việt và chỉ dùng NSIS thì không gặp lỗi này.

## 5. Thông báo nhắc hạn trên máy tính (Windows)

- **Không cần xin quyền như trên điện thoại**: Windows cho phép app đã
  cài đặt tự phát thông báo (toast) ở góc phải màn hình, không có màn
  hình xin quyền.
- **Lịch nhắc chỉ phát khi ứng dụng đang mở**: plugin thông báo của
  Tauri không hẹn giờ được trên desktop (chỉ mobile mới hẹn giờ hệ
  thống), nên app tự hẹn giờ bằng bộ hẹn giờ trong ứng dụng — tới giờ
  hẹn (mặc định 08:00, chỉnh trong Thiết lập) thì phát toast.
- **Muốn nhắc đúng giờ mỗi ngày**: trong Thiết lập > mục 3, bật
  **"Mở ứng dụng cùng Windows"** — máy sẽ tự mở app mỗi lần đăng nhập
  để nhắc lịch. Nút **"Gửi thông báo thử"** để kiểm tra toast có hiện
  không; nếu không hiện, vào Cài đặt Windows > Hệ thống > Thông báo
  để bật thông báo cho Quản lý Hồ sơ.
- Mục 3 trong Thiết lập trên bản desktop chỉ hiện các tùy chọn của
  Windows (không còn mục xin quyền điện thoại hay thêm Lịch Android).

## 6. Kích hoạt bản quyền trên máy tính (QLHS1)

- **Mỗi máy dùng một mã kích hoạt riêng**: mở app lần đầu sẽ hiện màn
  hình kích hoạt. Mã máy của máy tính (tính từ MachineGuid của Windows,
  ổn định kể cả khi gỡ/cài lại app) hiện sẵn trên màn hình — bấm
  **"Sao chép mã máy"** rồi đưa mã đó cho người cấp khóa.
- **Lấy mã kích hoạt ở đâu**: mở app **TuVanBan-Keygen** trên điện thoại,
  chọn hồ sơ **"Quản lý Hồ sơ"**, tab **Cấp khóa**, nhập mã máy vào ô
  mã máy, chọn **Vĩnh viễn** hoặc **Theo số ngày**, bấm tạo khóa rồi
  nhập mã `QLHS1-...` vào app trên máy tính.
- **Chưa kích hoạt vẫn xem được**: dữ liệu hiện tại vẫn xem và xuất sao
  lưu bình thường, chỉ không thêm / sửa / xóa hồ sơ, không phục hồi sao
  lưu và không đồng bộ Supabase được. Kích hoạt xong thì dùng như bình
  thường, không cần nhập lại.
- **Hủy kích hoạt**: chỉ còn qua **"Xóa toàn bộ dữ liệu"** trong Thiết
  lập (xóa luôn cả hồ sơ). Máy chưa kích hoạt vẫn nhập mã được từ màn
  hình kích hoạt lúc mở app hoặc nút "Nhập mã kích hoạt" trên banner
  ở trang Tổng quan.
- **Khóa master**: mã cấp với ô mã máy để trống dùng được cho mọi máy
  (và không hết hạn nếu chọn Vĩnh viễn) — chỉ dùng khi thật sự cần.

## 7. Cập nhật lên bản mới (tự động, không cần gỡ bản cũ)

- **Cách dùng**: mở app lên, nếu có bản mới thì trang Tổng quan hiện
  banner xanh "Có bản cập nhật mới" — bấm **"Cập nhật ngay"** là app tự
  tải, cài tại chỗ rồi khởi động lại. Hoặc vào **Thiết lập > mục 5.
  Cập nhật phần mềm**, bấm **"Kiểm tra cập nhật"**.
- **An toàn**: bản cập nhật được ký số bằng khóa riêng của bạn; app chỉ
  cài đúng bản do bạn phát hành (kiểm tra chữ ký trước khi cài). Dữ liệu
  hồ sơ trong máy không bị động vào khi cập nhật.
- **Lần đầu (bản 1.1.0) vẫn phải cài tay một lần**: tính năng tự cập nhật
  chỉ có từ bản 1.1.0 trở đi, nên máy đang chạy 1.0.0 thì cài file .exe
  bản 1.1.0 đè lên bản cũ (không cần gỡ), từ đó về sau các bản mới đều
  tự cập nhật trong app.
- **Phát hành bản mới (dành cho người phát hành)**:
  1. Tăng số phiên bản lên giống nhau ở 3 chỗ: `tauri.conf.json`
     (`"version"`), `src-tauri/Cargo.toml` (`version`) và
     `package.json` (+ `package-lock.json`).
  2. Commit + push lên `main` như bình thường.
  3. Tạo tag trùng số phiên bản, vd `v1.1.1` (trên github.com: Releases
     > Draft a new release > Choose a tag > gõ `v1.1.1` > Publish,
     hoặc `git tag v1.1.1 && git push origin v1.1.1`).
  4. CI tự build, ký gói cập nhật rồi tạo GitHub Release kèm file
     `latest.json`. App trên các máy sẽ tự thấy bản mới.
- **Khóa ký cập nhật**: cặp khóa Ed25519 riêng của app (khác khóa
  bản quyền QLHS1). Khóa công khai nằm trong `tauri.conf.json`
  (`plugins.updater.pubkey`); **khóa riêng** chỉ nằm ở GitHub secret
  `TAURI_SIGNING_PRIVATE_KEY` của repo. **Mất khóa riêng thì các bản
  đã cài không nhận được bản cập nhật nào nữa**, nên cất bản sao khóa
  riêng ở chỗ an toàn. Muốn app tạo gói cập nhật (`.nsis.zip` +
  `.sig`) thì `tauri.conf.json` phải bật `"createUpdaterArtifacts": true`
  trong `bundle` (bật sau khi secret đã có, vì build không có khóa
  sẽ lỗi ở bước ký).

## 8. Dữ liệu trên bản desktop

- **Dữ liệu lưu riêng trên từng máy**: IndexedDB trên máy tính là kho riêng,
  khác với kho trên điện thoại. Muốn thấy cùng dữ liệu thì đăng nhập cùng
  tài khoản Supabase trong app (mục Thiết lập) rồi bấm **Đồng bộ ngay** —
  dữ liệu sẽ kéo từ cloud về.
- **Offline vẫn dùng được**: không có mạng thì app vẫn chạy bằng dữ liệu
  trong máy, có mạng thì đồng bộ lên Supabase như bản Android.
- **Sao lưu**: mục Sao lưu trong app xuất/khôi phục file JSON như bình thường.

## 9. Những gì khác với bản Android

- **Thông báo nhắc hạn không chạy trên desktop**: tính năng nhắc bằng
  LocalNotifications / AndroidBridge chỉ có trên Android. Trên desktop các
  nút xin quyền thông báo sẽ không làm gì (app đã tự kiểm tra và bỏ qua).
  Muốn có nhắc trên desktop thì dùng plugin notification của Tauri — làm sau
  khi bản desktop chạy ổn.
- **Xuất / chia sẻ file**: trên desktop nút xuất file sẽ tải file về thư mục
  Downloads thay vì gọi AndroidBridge, vì app đã có sẵn đường fallback
  bằng Blob.

## 10. Cấu trúc phần desktop trong repo

```
src-tauri/
  Cargo.toml            # gói Rust: tên quan-ly-ho-so, dùng tauri 2
  tauri.conf.json       # cấu hình: frontendDist = ../www, cửa sổ 1280x800
  src/main.rs           # điểm vào Rust
  src/lib.rs            # khởi tạo Tauri (chưa có command Rust riêng)
  capabilities/default.json  # quyền: core:default + opener:default
  icons/                # icon QLHS (icon.png, icon.ico, 32x32, 128x128)
  build.rs              # tauri_build::build()
```

`package.json` ở gốc repo có thêm 3 script: `tauri`, `desktop:dev`,
`desktop:build`, và devDependency `@tauri-apps/cli`.

## 11. Lỗi thường gặp

- `rustc: command not found` / `cargo: command not found`: đóng Terminal
  cũ, mở Terminal mới sau khi cài Rust.
- Lỗi thiếu `link.exe` / MSVC: chưa cài Visual Studio Build Tools
  (mục 1, bước 3), hoặc cài rồi nhưng chưa mở Terminal mới.
- Chạy `desktop:dev` báo không tải được trang: kiểm tra `www/index.html`
  có tồn tại không; cổng dev mặc định là `http://localhost:1420`.
- Lần build đầu tiên hơi lâu (Rust biên dịch Tauri lần đầu), các lần sau
  nhanh hơn nhiều vì đã có cache trong `src-tauri/target/`.
