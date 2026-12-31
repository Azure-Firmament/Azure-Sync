package com.azure.sync;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.Gravity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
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
    private TextView srcText, dstText, status, copyButton, backButton, saveButton;
    private EditText nameInput;
    private String draftName;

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
            draftName = state.getString("name");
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
        out.putString("name", editing ? nameInput.getText().toString() : null);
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

    private LinearLayout box(int orientation) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(orientation);
        return l;
    }

    private TextView label(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private void icon(TextView t, int drawable) {
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(drawable, 0, 0, 0);
        t.setCompoundDrawablePadding(dp(12));
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private TextView action(String value, int size, int color, View.OnClickListener l) {
        TextView t = label(value, size, color);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(48));
        t.setMinHeight(dp(48));
        t.setOnClickListener(l);
        return t;
    }

    /** Clears the window and returns the scrolling content column under an optional top bar. */
    private LinearLayout screen(View bar) {
        LinearLayout page = box(LinearLayout.VERTICAL);
        if (bar != null) page.addView(bar, -1, dp(56));
        LinearLayout content = box(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(8), dp(12), dp(88));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        page.addView(scroll, -1, -1);
        frame.removeAllViews();
        frame.addView(page);
        return content;
    }

    private void showHome() {
        editing = false;
        LinearLayout bar = null; // first install stays empty apart from "+"
        if (presets.length() > 0) {
            bar = box(LinearLayout.HORIZONTAL);
            bar.setPadding(dp(16), 0, dp(16), 0);
            bar.addView(label("Synced folders", 20, Color.WHITE), -1, -1);
        }
        LinearLayout list = screen(bar);
        for (int i = 0; i < presets.length(); i++) card(list, i);

        TextView add = action("+", 26, Color.WHITE, v -> open(-1));
        add.setPadding(0, 0, 0, dp(3));
        add.setBackground(shape(getColor(R.color.azure), 28));
        add.setContentDescription("New folder pair");
        FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, dp(20), dp(20));
        frame.addView(add, lp);
    }

    private void card(LinearLayout list, int at) {
        JSONObject p = presets.optJSONObject(at);
        LinearLayout card = box(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(2), dp(4), dp(8));
        card.setBackground(shape(getColor(R.color.card), 10));
        card.setOnClickListener(v -> open(at));

        FrameLayout head = new FrameLayout(this);
        TextView title = label(p.optString("name"), 15, getColor(R.color.azure));
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(38), 0, dp(48), 0);
        head.addView(title, -1, dp(40));
        TextView more = action("\u22EE", 20, Color.GRAY, v -> options(at));
        more.setContentDescription("Preset options");
        head.addView(more, new FrameLayout.LayoutParams(dp(48), dp(40), Gravity.END));
        card.addView(head);

        TextView from = label(name(p.optString("src")), 14, Color.LTGRAY);
        icon(from, R.drawable.ic_folder);
        card.addView(from);
        TextView to = label(name(p.optString("dst")), 14, Color.LTGRAY);
        icon(to, R.drawable.ic_target);
        card.addView(to);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(10));
        list.addView(card, lp);
    }

    private void open(int at) {
        index = at;
        JSONObject p = at < 0 ? new JSONObject() : presets.optJSONObject(at);
        draftName = p.optString("name");
        draftSrc = p.has("src") ? p.optString("src") : null;
        draftDst = p.has("dst") ? p.optString("dst") : null;
        showEditor();
    }

    private TextView field(LinearLayout c, String caption, View value) {
        TextView t = label(caption, 13, Color.GRAY);
        t.setPadding(0, dp(16), 0, dp(2));
        c.addView(t);
        c.addView(value, -1, -2);
        return t;
    }

    private TextView folder(int drawable, int code) {
        TextView t = label("", 15, Color.WHITE);
        icon(t, drawable);
        t.setMinHeight(dp(44));
        t.setOnClickListener(v -> pick(code));
        return t;
    }

    private void showEditor() {
        editing = true;
        LinearLayout bar = box(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(4), 0, dp(8), 0);
        backButton = action("\u2039", 28, Color.WHITE, v -> showHome());
        backButton.setContentDescription("Back");
        bar.addView(backButton, dp(48), -1);
        TextView title = label("Folder pair", 20, Color.WHITE);
        title.setPadding(dp(12), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        saveButton = action("SAVE", 14, getColor(R.color.azure), v -> save());
        bar.addView(saveButton, dp(64), -1);

        LinearLayout c = screen(bar);
        c.setPadding(dp(20), 0, dp(20), dp(24));
        nameInput = new EditText(this);
        nameInput.setSingleLine();
        nameInput.setTextSize(15);
        nameInput.setText(draftName);
        field(c, "Folder pair name", nameInput);
        srcText = folder(R.drawable.ic_folder, 1);
        field(c, "Source folder", srcText);
        dstText = folder(R.drawable.ic_target, 2);
        field(c, "Destination folder", dstText);

        copyButton = action("COPY", 14, Color.WHITE, v -> startSync());
        copyButton.setBackground(shape(getColor(R.color.azure), 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(44));
        lp.setMargins(0, dp(24), 0, dp(8));
        c.addView(copyButton, lp);
        status = label("", 14, Color.LTGRAY);
        c.addView(status);
        showFolders();
    }

    private void save() {
        if (draftSrc == null || draftDst == null) {
            status.setText("Choose both folders first.");
            return;
        }
        String name = nameInput.getText().toString().trim();
        if (name.isEmpty()) name = "Preset " + (presets.length() + 1);
        try {
            JSONObject p = new JSONObject().put("name", name)
                    .put("src", draftSrc).put("dst", draftDst);
            presets.put(index < 0 ? presets.length() : index, p);
            store();
            showHome();
            Toast.makeText(this, "Saved successfully", Toast.LENGTH_SHORT).show();
        } catch (JSONException e) {
            status.setText("Could not save: " + e.getMessage());
        }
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
        for (View v : new View[]{nameInput, srcText, dstText, copyButton, backButton, saveButton}) {
            v.setEnabled(!on);
            v.setAlpha(on ? 0.5f : 1f);
        }
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
}
