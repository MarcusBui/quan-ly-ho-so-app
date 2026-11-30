package vn.qlhs.quanlyhoso;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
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
import java.util.TimeZone;

public class MainActivity extends BridgeActivity {

    private static final int REQ_CALENDAR_PERM = 4021;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        }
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
