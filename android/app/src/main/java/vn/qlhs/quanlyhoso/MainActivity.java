package vn.qlhs.quanlyhoso;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.CalendarContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.getcapacitor.BridgeActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.TimeZone;

public class MainActivity extends BridgeActivity {

    private static final int REQ_CALENDAR_PERM = 4021;

    // Updater trong app: chờ DownloadManager báo tải APK xong rồi gọi lại JS.
    private long pendingApkDownloadId = -1;
    private String pendingApkFileName = null;
    private long pendingApkExpectedSize = -1;
    private BroadcastReceiver apkDownloadReceiver = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        }
        apkDownloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (!DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) return;
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id != pendingApkDownloadId) return;
                JSONObject res = queryApkDownload(id);
                pendingApkDownloadId = -1;
                notifyApkDownloadResult(res);
            }
        };
        try {
            IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(apkDownloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(apkDownloadReceiver, filter);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        try {
            if (apkDownloadReceiver != null) unregisterReceiver(apkDownloadReceiver);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    private void notifyApkDownloadResult(JSONObject res) {
        try {
            final String json = res.toString();
            runOnUiThread(() -> {
                try {
                    if (bridge != null) {
                        bridge.eval("window.onApkDownloadResult && window.onApkDownloadResult(" + json + ");", null);
                    }
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    private JSONObject queryApkDownload(long downloadId) {
        JSONObject res = new JSONObject();
        try {
            res.put("downloadId", downloadId);
            if (downloadId == pendingApkDownloadId && pendingApkFileName != null) {
                res.put("fileName", pendingApkFileName);
            }
            res.put("expectedSize", pendingApkExpectedSize);
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) {
                res.put("ok", false);
                res.put("error", "no_dm");
                return res;
            }
            DownloadManager.Query q = new DownloadManager.Query();
            q.setFilterById(downloadId);
            try (Cursor c = dm.query(q)) {
                if (c == null || !c.moveToFirst()) {
                    res.put("ok", false);
                    res.put("error", "not_found");
                    return res;
                }
                int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long downloaded = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                long size = total > 0 ? total : downloaded;
                res.put("status", status);
                res.put("downloaded", downloaded);
                res.put("size", size);
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    boolean sizeOk = size > 0 && (pendingApkExpectedSize <= 0 || size == pendingApkExpectedSize);
                    res.put("ok", sizeOk);
                    if (size <= 0) res.put("error", "empty_file");
                    else if (!sizeOk) res.put("error", "size_mismatch");
                } else if (status == DownloadManager.STATUS_FAILED) {
                    res.put("ok", false);
                    int reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                    res.put("error", "failed_" + reason);
                } else {
                    res.put("ok", false);
                    res.put("error", "in_progress");
                }
            }
        } catch (Exception e) {
            try {
                res.put("ok", false);
                res.put("error", String.valueOf(e.getMessage()));
            } catch (Exception ignored) {
            }
        }
        return res;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CALENDAR_PERM && this.bridge != null) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            this.bridge.eval(
                "window.onAndroidCalendarPermResult && window.onAndroidCalendarPermResult(" + granted + ");",
                null
            );
        }
    }

    private boolean hasCalendarPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
            && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    private long findWritableCalendarId() {
        ContentResolver cr = getContentResolver();
        String[] projection = new String[]{
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        };
        String selection = CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + " >= ?";
        String[] args = new String[]{String.valueOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR)};

        long fallbackId = -1;
        try (Cursor cur = cr.query(CalendarContract.Calendars.CONTENT_URI, projection, selection, args, null)) {
            if (cur != null) {
                while (cur.moveToNext()) {
                    long id = cur.getLong(0);
                    int isPrimary = cur.getInt(1);
                    if (fallbackId == -1) {
                        fallbackId = id;
                    }
                    if (isPrimary == 1) {
                        return id;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return fallbackId;
    }

    private class AndroidBridge {

        private String safeName(String filename) {
            if (filename == null || filename.trim().isEmpty()) {
                return "sao-luu-ho-so.json";
            }
            return filename.replaceAll("[^a-zA-Z0-9._-]", "_");
        }

        @JavascriptInterface
        public String saveFile(String filename, String content, String mimeType) {
            final String cleanName = safeName(filename);
            final String safeMime = (mimeType == null || mimeType.trim().isEmpty()) ? "application/octet-stream" : mimeType;
            final byte[] data = (content == null ? "" : content).getBytes(StandardCharsets.UTF_8);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, cleanName);
                    values.put(MediaStore.Downloads.MIME_TYPE, safeMime);
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);

                    ContentResolver resolver = getContentResolver();
                    Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (uri != null) {
                        try (OutputStream out = resolver.openOutputStream(uri)) {
                            if (out != null) {
                                out.write(data);
                                out.flush();
                            }
                        }
                        runOnUiThread(() -> Toast.makeText(
                            MainActivity.this,
                            "Đã lưu vào Downloads: " + cleanName,
                            Toast.LENGTH_LONG
                        ).show());
                        return "downloads";
                    }
                } catch (Exception ignored) {
                }
            }

            return shareTextFile(cleanName, content, safeMime);
        }

        @JavascriptInterface
        public String shareTextFile(String filename, String content, String mimeType) {
            final String cleanName = safeName(filename);
            final String safeMime = (mimeType == null || mimeType.trim().isEmpty()) ? "text/plain" : mimeType;
            final byte[] data = (content == null ? "" : content).getBytes(StandardCharsets.UTF_8);

            try {
                File outFile = new File(getCacheDir(), cleanName);
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(data);
                    fos.flush();
                }
                Uri contentUri = FileProvider.getUriForFile(
                    MainActivity.this,
                    getPackageName() + ".fileprovider",
                    outFile
                );
                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType(safeMime);
                shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
                shareIntent.putExtra(Intent.EXTRA_SUBJECT, cleanName);
                shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                runOnUiThread(() -> startActivity(Intent.createChooser(shareIntent, "Lưu hoặc chia sẻ tệp")));
                return "shared";
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(
                    MainActivity.this,
                    "Không thể xuất tệp: " + e.getMessage(),
                    Toast.LENGTH_LONG
                ).show());
                return "error";
            }
        }

        // Mã máy cho kích hoạt bản quyền: ANDROID_ID (ổn định trên cùng một
        // máy, kể cả khi gỡ/cài lại app). Giao diện web dùng nó để tính mã
        // máy 5 byte (SHA-256 "QLHS-MACHINE|" + id). Trả về "" nếu không lấy được.
        @JavascriptInterface
        public String getAndroidId() {
            try {
                String id = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
                return id != null ? id : "";
            } catch (Exception e) {
                return "";
            }
        }

        // --- Updater trong app (Android) ---
        // Giao diện web gọi các hàm này để: đọc phiên bản đang cài, kiểm tra
        // chữ ký (kiểm tra có khớp keystore release không), tải APK từ GitHub Releases bằng
        // DownloadManager rồi mở trình cài đặt hệ thống.

        @JavascriptInterface
        public String getAppVersion() {
            JSONObject obj = new JSONObject();
            try {
                PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                obj.put("versionName", pi.versionName != null ? pi.versionName : "");
                long code;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    code = pi.getLongVersionCode();
                } else {
                    code = pi.versionCode;
                }
                obj.put("versionCode", code);
            } catch (Exception e) {
                try {
                    obj.put("versionName", "");
                    obj.put("versionCode", 0);
                } catch (Exception ignored) {
                }
            }
            return obj.toString();
        }

        private String sha256Hex(byte[] data) {
            try {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] digest = md.digest(data);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < digest.length; i++) {
                    if (i > 0) sb.append(':');
                    sb.append(String.format("%02X", digest[i]));
                }
                return sb.toString();
            } catch (Exception e) {
                return "";
            }
        }

        // SHA-256 (dạng AA:BB:...) của chứng chỉ ký app đang cài — giao diện
        // web so với fingerprint keystore release để kiểm tra chữ ký có khớp không.
        @JavascriptInterface
        public String getSigningCertSha256() {
            JSONObject obj = new JSONObject();
            try {
                String fp = "";
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                    if (pi.signingInfo != null) {
                        Signature[] sigs = pi.signingInfo.getApkContentsSigners();
                        if (sigs != null && sigs.length > 0) fp = sha256Hex(sigs[0].toByteArray());
                    }
                } else {
                    @SuppressWarnings("deprecation")
                    PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), PackageManager.GET_SIGNATURES);
                    if (pi.signatures != null && pi.signatures.length > 0) fp = sha256Hex(pi.signatures[0].toByteArray());
                }
                obj.put("sha256", fp);
            } catch (Exception e) {
                try {
                    obj.put("sha256", "");
                } catch (Exception ignored) {
                }
            }
            return obj.toString();
        }

        @JavascriptInterface
        public String canInstallUnknownApps() {
            JSONObject obj = new JSONObject();
            try {
                boolean can = true;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    can = getPackageManager().canRequestPackageInstalls();
                }
                obj.put("can", can);
            } catch (Exception e) {
                try {
                    obj.put("can", false);
                } catch (Exception ignored) {
                }
            }
            return obj.toString();
        }

        @JavascriptInterface
        public void openUnknownAppSourcesSettings() {
            runOnUiThread(() -> {
                try {
                    Intent intent;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                        intent.setData(Uri.parse("package:" + getPackageName()));
                    } else {
                        intent = new Intent(Settings.ACTION_SECURITY_SETTINGS);
                    }
                    startActivity(intent);
                } catch (Exception e) {
                    try {
                        Intent fallback = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        fallback.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(fallback);
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        // Bắt đầu tải APK bằng DownloadManager (chạy nền, hiện trong thanh
        // thông báo). Xong thì MainActivity gọi window.onApkDownloadResult.
        // expectedSize = size asset trên GitHub API (byte, -1 nếu không rõ).
        @JavascriptInterface
        public String startApkDownload(String url, String fileName, long expectedSize) {
            JSONObject obj = new JSONObject();
            try {
                String cleanUrl = url == null ? "" : url.trim();
                String cleanName = fileName == null ? "" : fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
                if (cleanUrl.isEmpty() || cleanName.isEmpty() || !cleanName.endsWith(".apk")) {
                    obj.put("ok", false);
                    obj.put("error", "bad_args");
                    return obj.toString();
                }
                // Chỉ tải APK từ GitHub Releases của chính repo (phòng khi
                // phía web bị chèn URL lạ).
                Uri uri = Uri.parse(cleanUrl);
                String host = uri.getHost() == null ? "" : uri.getHost();
                String path = uri.getPath() == null ? "" : uri.getPath();
                boolean allowed = "https".equals(uri.getScheme())
                        && ("github.com".equals(host) || "objects.githubusercontent.com".equals(host))
                        && path.contains("/MarcusBui/quan-ly-ho-so-app/releases/download/");
                if (!allowed) {
                    obj.put("ok", false);
                    obj.put("error", "bad_url");
                    return obj.toString();
                }
                File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir != null && !dir.exists()) dir.mkdirs();
                DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
                if (dm == null) {
                    obj.put("ok", false);
                    obj.put("error", "no_dm");
                    return obj.toString();
                }
                DownloadManager.Request req = new DownloadManager.Request(uri);
                req.setTitle("Quản lý Hồ sơ — bản cập nhật");
                req.setDescription("Đang tải bản cập nhật…");
                req.setMimeType("application/vnd.android.package-archive");
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);
                req.setDestinationInExternalFilesDir(MainActivity.this, Environment.DIRECTORY_DOWNLOADS, cleanName);
                req.setAllowedOverMetered(true);
                req.setAllowedOverRoaming(false);
                long id = dm.enqueue(req);
                pendingApkDownloadId = id;
                pendingApkFileName = cleanName;
                pendingApkExpectedSize = expectedSize;
                obj.put("ok", true);
                obj.put("downloadId", id);
            } catch (Exception e) {
                try {
                    obj.put("ok", false);
                    obj.put("error", String.valueOf(e.getMessage()));
                } catch (Exception ignored) {
                }
            }
            return obj.toString();
        }

        @JavascriptInterface
        public String getApkDownloadStatus(long downloadId) {
            return queryApkDownload(downloadId).toString();
        }

        // Mở trình cài đặt hệ thống cho file APK đã tải (qua FileProvider).
        // Android 8+ mà chưa bật "Cho phép cài đặt ứng dụng không xác định"
        // thì hệ thống sẽ chặn — giao diện web phải kiểm tra trước bằng
        // canInstallUnknownApps() và hướng dẫn bật quyền.
        @JavascriptInterface
        public String installApk(String fileName) {
            JSONObject obj = new JSONObject();
            try {
                String cleanName = fileName == null ? "" : fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
                File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                File apk = new File(dir, cleanName);
                if (!apk.exists() || apk.length() == 0) {
                    obj.put("ok", false);
                    obj.put("error", "no_file");
                    return obj.toString();
                }
                Uri contentUri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", apk);
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(contentUri, "application/vnd.android.package-archive");
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                runOnUiThread(() -> {
                    try {
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "Không mở được trình cài đặt: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
                obj.put("ok", true);
            } catch (Exception e) {
                try {
                    obj.put("ok", false);
                    obj.put("error", String.valueOf(e.getMessage()));
                } catch (Exception ignored) {
                }
            }
            return obj.toString();
        }

        @JavascriptInterface
        public String getAndroidNotificationHealth() {
            JSONObject obj = new JSONObject();
            try {
                boolean canExactAlarm = true;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
                    canExactAlarm = am != null && am.canScheduleExactAlarms();
                }
                boolean ignoringBattery = true;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                    ignoringBattery = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
                }
                obj.put("sdk", Build.VERSION.SDK_INT);
                obj.put("canExactAlarm", canExactAlarm);
                obj.put("ignoringBattery", ignoringBattery);
                obj.put("hasCalendarPermission", hasCalendarPermission());
            } catch (Exception ignored) {
            }
            return obj.toString();
        }

        @JavascriptInterface
        public void requestExactAlarmPermission() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runOnUiThread(() -> {
                    try {
                        Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                        intent.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    } catch (Exception e) {
                        Intent fallback = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        fallback.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(fallback);
                    }
                });
            }
        }

        @SuppressLint("BatteryLife")
        @JavascriptInterface
        public void requestBatteryOptimizationExemption() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runOnUiThread(() -> {
                    try {
                        Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                        intent.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    } catch (Exception e) {
                        Intent fallback = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                        startActivity(fallback);
                    }
                });
            }
        }

        @JavascriptInterface
        public void requestCalendarPermission() {
            runOnUiThread(() -> ActivityCompat.requestPermissions(
                MainActivity.this,
                new String[]{Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR},
                REQ_CALENDAR_PERM
            ));
        }

        @JavascriptInterface
        public String syncCalendarReminders(String eventsJson) {
            JSONObject res = new JSONObject();
            try {
                if (!hasCalendarPermission()) {
                    res.put("ok", false);
                    res.put("needPermission", true);
                    return res.toString();
                }
                long calId = findWritableCalendarId();
                if (calId == -1) {
                    res.put("ok", false);
                    res.put("noCalendar", true);
                    res.put("msg", "Thiết bị chưa có tài khoản Lịch khả dụng.");
                    return res.toString();
                }

                ContentResolver cr = getContentResolver();
                // Xóa các nhắc nhở cũ do QLHS tự đồng bộ để tránh trùng lặp
                cr.delete(
                    CalendarContract.Events.CONTENT_URI,
                    CalendarContract.Events.CALENDAR_ID + " = ? AND " + CalendarContract.Events.DESCRIPTION + " LIKE ?",
                    new String[]{String.valueOf(calId), "%[QLHS_AUTO]%"}
                );

                JSONArray arr = new JSONArray(eventsJson == null ? "[]" : eventsJson);
                String tz = TimeZone.getDefault().getID();
                int inserted = 0;

                for (int i = 0; i < arr.length(); i++) {
                    JSONObject item = arr.getJSONObject(i);
                    long startMs = item.getLong("startMs");
                    long endMs = item.optLong("endMs", startMs + 15 * 60 * 1000L);
                    String title = item.optString("title", "Nhắc hạn hồ sơ");
                    String body = item.optString("body", "");

                    ContentValues ev = new ContentValues();
                    ev.put(CalendarContract.Events.CALENDAR_ID, calId);
                    ev.put(CalendarContract.Events.TITLE, title);
                    ev.put(CalendarContract.Events.DESCRIPTION, body + "\n[QLHS_AUTO]");
                    ev.put(CalendarContract.Events.DTSTART, startMs);
                    ev.put(CalendarContract.Events.DTEND, endMs);
                    ev.put(CalendarContract.Events.EVENT_TIMEZONE, tz);
                    ev.put(CalendarContract.Events.HAS_ALARM, 1);

                    Uri eventUri = cr.insert(CalendarContract.Events.CONTENT_URI, ev);
                    if (eventUri != null) {
                        long eventId = ContentUris.parseId(eventUri);
                        ContentValues rem = new ContentValues();
                        rem.put(CalendarContract.Reminders.EVENT_ID, eventId);
                        rem.put(CalendarContract.Reminders.MINUTES, 0);
                        rem.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT);
                        cr.insert(CalendarContract.Reminders.CONTENT_URI, rem);
                        inserted++;
                    }
                }

                res.put("ok", true);
                res.put("count", inserted);
                return res.toString();
            } catch (Exception e) {
                try {
                    res.put("ok", false);
                    res.put("msg", e.getMessage());
                } catch (Exception ignored) {
                }
                return res.toString();
            }
        }

        @JavascriptInterface
        public void openCalendarEventIntent(String title, String description, long startMs) {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_INSERT)
                    .setData(CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMs + 15 * 60 * 1000L)
                    .putExtra(CalendarContract.Events.TITLE, title)
                    .putExtra(CalendarContract.Events.DESCRIPTION, description);
                startActivity(intent);
            });
        }
    }
}
