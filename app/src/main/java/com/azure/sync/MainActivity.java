package com.azure.sync;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.Gravity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.style.RelativeSizeSpan;
import org.json.*;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private FrameLayout frame;
    private JSONArray presets;
    private boolean editing, copying;
    private int index = -1; // preset being edited, -1 for a new one
    private String draftSrc, draftDst;
    private TextView srcText, dstText, status;
    private Button srcButton, dstButton, copyButton, backButton, saveButton;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(R.style.App); // leave the splash theme
        super.onCreate(state);
        prefs = getSharedPreferences("presets", MODE_PRIVATE);
        try {
            presets = new JSONArray(prefs.getString("list", "[]"));
        } catch (JSONException e) {
            presets = new JSONArray();
        }
        sortPresets();
        frame = new FrameLayout(this);
        frame.setFitsSystemWindows(true);
        setContentView(frame);
        if (state != null && state.getBoolean("editing")) {
            index = state.getInt("index");
            draftSrc = state.getString("src");
            draftDst = state.getString("dst");
            showEditor();
        } else {
            showHome();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("editing", editing);
        out.putInt("index", index);
        out.putString("src", draftSrc);
        out.putString("dst", draftDst);
    }

    @Override
    public void onBackPressed() {
        if (copying) return;
        if (editing) showHome();
        else super.onBackPressed();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(72), dp(16), dp(88)); // clear of the corner buttons
        ScrollView scroll = new ScrollView(this);
        scroll.addView(c);
        frame.removeAllViews();
        frame.addView(scroll);
        return c;
    }

    private Button corner(String label, int size, int gravity, View.OnClickListener l) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(label);
        b.setTextSize(size);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, gravity);
        lp.setMargins(dp(8), dp(8), dp(8), dp(8));
        frame.addView(b, lp);
        return b;
    }

    private void showHome() {
        editing = false;
        LinearLayout list = column();
        for (int i = 0; i < presets.length(); i++) {
            final int at = i;
            Button b = button(list, presets.optJSONObject(i).optString("name"), v -> open(at));
            JSONObject p = presets.optJSONObject(i);
            String title = p.optString("name");
            SpannableString label = new SpannableString(title + "\n"
                    + name(p.optString("src")) + "  \u2192  " + name(p.optString("dst")));
            label.setSpan(new RelativeSizeSpan(0.75f), title.length(), label.length(), 0);
            b.setText(label);
            b.setOnLongClickListener(v -> {
                options(at);
                return true;
            });
        }
        Button add = corner("+", 28, Gravity.TOP | Gravity.END, v -> open(-1));
        add.getLayoutParams().width = add.getLayoutParams().height = dp(56);
        add.setPadding(0, 0, 0, 0);
        filled(add);
    }

    private void open(int at) {
        index = at;
        JSONObject p = at < 0 ? new JSONObject() : presets.optJSONObject(at);
        draftSrc = p.has("src") ? p.optString("src") : null;
        draftDst = p.has("dst") ? p.optString("dst") : null;
        showEditor();
    }

    private void showEditor() {
        editing = true;
        LinearLayout c = column();
        srcButton = button(c, "Choose source folder", v -> pick(1));
        srcText = text(c);
        dstButton = button(c, "Choose destination folder", v -> pick(2));
        dstText = text(c);
        copyButton = button(c, "Copy", v -> startSync());
        copyButton.setGravity(Gravity.CENTER);
        filled(copyButton);
        status = text(c);
        backButton = corner("\u2039", 36, Gravity.TOP | Gravity.START, v -> showHome());
        saveButton = corner("Save", 18, Gravity.BOTTOM | Gravity.END, v -> save());
        filled(saveButton);
        showFolders();
    }

    private void save() {
        if (draftSrc == null || draftDst == null) {
            status.setText("Choose both folders first.");
            return;
        }
        String current = index < 0 ? "" : presets.optJSONObject(index).optString("name");
        askName(current, name -> {
            try {
                JSONObject p = new JSONObject().put("name", name)
                        .put("src", draftSrc).put("dst", draftDst);
                if (index < 0) index = presets.length();
                presets.put(index, p);
                store();
                showHome();
            } catch (JSONException e) {
                status.setText("Could not save: " + e.getMessage());
            }
        });
    }

    private void askName(String current, java.util.function.Consumer<String> done) {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setHint("Preset name");
        input.setText(current);
        new AlertDialog.Builder(this).setTitle("Name this preset").setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    done.accept(name.isEmpty() ? "Preset " + (presets.length() + 1) : name);
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void options(int at) {
        new AlertDialog.Builder(this)
                .setItems(new String[]{"Rename", "Delete"}, (d, which) -> {
                    if (which == 0) {
                        JSONObject p = presets.optJSONObject(at);
                        askName(p.optString("name"), name -> {
                            try {
                                p.put("name", name);
                            } catch (JSONException ignored) {
                            }
                            store();
                            showHome();
                        });
                    } else {
                        new AlertDialog.Builder(this)
                                .setMessage("Delete this preset? Your files are not touched.")
                                .setPositiveButton("Delete", (x, y) -> {
                                    presets.remove(at);
                                    store();
                                    showHome();
                                })
                                .setNegativeButton("Cancel", null).show();
                    }
                }).show();
    }

    private void sortPresets() {
        java.util.List<JSONObject> items = new java.util.ArrayList<>();
        for (int i = 0; i < presets.length(); i++) items.add(presets.optJSONObject(i));
        items.sort((a, b) -> a.optString("name").compareToIgnoreCase(b.optString("name")));
        presets = new JSONArray(items);
    }

    private void store() {
        sortPresets();
        prefs.edit().putString("list", presets.toString()).apply();
    }

    private Button button(LinearLayout parent, String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(l);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(20), dp(16), dp(20), dp(16));
        rounded(b, getColor(R.color.card));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(8));
        parent.addView(b, lp);
        return b;
    }

    private void rounded(Button b, int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(28));
        b.setStateListAnimator(null);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40808080), shape, null));
    }

    private void filled(Button b) {
        rounded(b, getColor(R.color.azure));
        b.setTextColor(0xFFFFFFFF);
    }

    private TextView text(LinearLayout parent) {
        TextView t = new TextView(this);
        t.setPadding(0, dp(4), 0, dp(16));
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
        if (code == 1) draftSrc = uri.toString();
        else draftDst = uri.toString();
        showFolders();
    }

    private void showFolders() {
        srcText.setText(name(draftSrc));
        dstText.setText(name(draftDst));
    }

    private String name(String s) {
        if (s == null) return "Not set";
        String id = DocumentsContract.getTreeDocumentId(Uri.parse(s));
        return id.startsWith("primary:") && id.length() > 8 ? id.substring(8) : id;
    }

    private void startSync() {
        String s = draftSrc, d = draftDst;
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
        copying = on;
        for (Button b : new Button[]{srcButton, dstButton, copyButton, backButton, saveButton})
            { b.setEnabled(!on); b.setAlpha(on ? 0.5f : 1f); }
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
}
