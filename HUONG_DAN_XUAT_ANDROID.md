# Hướng dẫn xuất ứng dụng Android (APK)

Dự án đã được đóng gói sẵn theo chuẩn **Capacitor Android** tại thư mục hiện tại:
- Mã nguồn web hoàn chỉnh (dùng được trực tiếp trên trình duyệt máy tính & điện thoại): `www/index.html`
- Dự án Android gốc: `android/`
- Cầu nối lưu/chia sẻ tệp sao lưu JSON & CSV trên Android: `android/app/src/main/java/vn/qlhs/quanlyhoso/MainActivity.java`
- Quy trình đóng gói tự động trên GitHub: `.github/workflows/build-android-apk.yml`

---

## Cách 1: Đưa lên GitHub và dùng Workflow xuất file APK tự động (Không cần cài Android Studio)

### Bước 1: Đưa mã nguồn lên GitHub
Mở terminal / PowerShell tại thư mục `C:\Users\Bui The Nhi\.gemini\antigravity\scratch\quan-ly-ho-so-app` và chạy:

```bash
git init
git add .
git commit -m "Khoi tao ung dung Quan ly Ho so Android"
git branch -M main
git remote add origin https://github.com/MarcusBui/Quan-ly-ho-so.git
git push -u origin main
```

*(Tệp `.gitignore` đã cấu hình sẵn để tự động loại bỏ thư mục `node_modules/` nặng, GitHub Actions sẽ tự cài lại qua `npm ci`.)*

> **Nếu tải trực tiếp trên giao diện web GitHub**: không kéo thư mục `node_modules` lên, và nhớ tải kèm thư mục ẩn `.github/workflows/build-android-apk.yml`.

### Bước 2: Chạy Workflow và tải file `.apk`
1. Sau khi `push` lên nhánh `main` (hoặc vào tab **Actions** trên GitHub -> chọn **Build Android APK** -> bấm **Run workflow**).
2. Chờ khoảng 2–4 phút cho workflow chạy xong (hiện dấu tích xanh ✓).
3. Bấm vào lượt chạy vừa hoàn tất, kéo xuống mục **Artifacts** và tải tệp **`quan-ly-ho-so-android-apk`**.
4. Giải nén tệp zip tải về để lấy `app-debug.apk`, chép sang điện thoại Android và mở để cài đặt.

---

## Cách 2: Xuất APK trực tiếp trên máy tính (dùng Android Studio)

1. Tải và cài đặt **Android Studio** (đã kèm sẵn Java JDK và Android SDK).
2. Mở Android Studio -> chọn **Open** -> trỏ vào thư mục `android/` trong dự án.
3. Chọn **Build** -> **Build App Bundle(s) / APK(s)** -> **Build APK(s)** (hoặc chạy `build-apk.bat`).
4. Lấy tệp APK tại `android\app\build\outputs\apk\debug\app-debug.apk`.

## Lưu ý khi chỉnh sửa mã nguồn về sau
Nếu bạn chỉnh sửa tệp `www/index.html`, chỉ cần `git push` lên GitHub là workflow sẽ tự chạy `npx cap sync android` và tạo bản APK mới.
