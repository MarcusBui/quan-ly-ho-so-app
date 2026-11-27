package vn.qlhs.quanlyhoso;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.getcapacitor.BridgeActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        }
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
                    // Fallback sang hộp thoại chia sẻ nếu lưu MediaStore thất bại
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
    }
}
