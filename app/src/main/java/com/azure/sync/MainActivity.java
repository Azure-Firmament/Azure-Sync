package com.azure.sync;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private TextView srcText, dstText, status;
    private Button srcButton, dstButton, copyButton;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(R.style.App); // leave the splash theme
        super.onCreate(state);
        prefs = getSharedPreferences("sync", MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setPadding(40, 40, 40, 40);

        srcButton = button(root, "Choose source folder", v -> pick(1));
        srcText = text(root);
        dstButton = button(root, "Choose destination folder", v -> pick(2));
        dstText = text(root);
        copyButton = button(root, "Copy", v -> startSync());
        status = text(root);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(root);
        setContentView(scroll);
        showFolders();
    }

    private Button button(LinearLayout parent, String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(l);
        parent.addView(b);
        return b;
    }

    private TextView text(LinearLayout parent) {
        TextView t = new TextView(this);
        t.setPadding(0, 8, 0, 32);
        parent.addView(t);
        return t;
    }

    private void pick(int code) {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), code);
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        getContentResolver().takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        prefs.edit().putString(code == 1 ? "src" : "dst", uri.toString()).apply();
        showFolders();
    }

    private void showFolders() {
        srcText.setText(name("src"));
        dstText.setText(name("dst"));
    }

    private String name(String key) {
        String s = prefs.getString(key, null);
        return s == null ? "Not set" : DocumentsContract.getTreeDocumentId(Uri.parse(s));
    }

    private void startSync() {
        String s = prefs.getString("src", null), d = prefs.getString("dst", null);
        if (s == null || d == null) {
            status.setText("Choose both folders first.");
            return;
        }
        Uri src = Uri.parse(s), dst = Uri.parse(d);
        String a = DocumentsContract.getTreeDocumentId(src);
        String b = DocumentsContract.getTreeDocumentId(dst);
        if (src.getAuthority().equals(dst.getAuthority())
                && (inside(a, b) || inside(b, a))) {
            status.setText("Folders must be separate, not the same or nested.");
            return;
        }
        busy(true);
        status.setText("Comparing...");
        new Thread(() -> {
            String message;
            try {
                Syncer syncer = new Syncer(getContentResolver(),
                        getSharedPreferences("state", MODE_PRIVATE), src, dst);
                syncer.run();
                message = syncer.summary();
            } catch (Exception e) {
                message = "Stopped: " + e.getMessage();
            }
            final String result = message;
            runOnUiThread(() -> {
                status.setText(result);
                busy(false);
            });
        }).start();
    }

    private static boolean inside(String child, String parent) {
        String p = parent.endsWith(":") || parent.endsWith("/") ? parent : parent + "/";
        return child.equalsIgnoreCase(parent)
                || child.toLowerCase().startsWith(p.toLowerCase());
    }

    private void busy(boolean on) {
        srcButton.setEnabled(!on);
        dstButton.setEnabled(!on);
        copyButton.setEnabled(!on);
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
}
