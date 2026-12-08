package com.lumen.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Date;

/** Lumen Notes: plain, instant, stored privately on the phone. Autosaves when you leave a note. */
public class NotesActivity extends Activity {

    private static final String KEY = "notes_json";
    private JSONArray notes = new JSONArray();
    private int editing = -1;
    private EditText title;
    private EditText body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            notes = new JSONArray(Cfg.str(this, KEY, "[]"));
        } catch (Exception e) {
            notes = new JSONArray();
        }
        showList();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveEditing();
    }

    @Override
    public void onBackPressed() {
        if (editing >= 0) {
            saveEditing();
            showList();
        } else {
            super.onBackPressed();
        }
    }

    private void persist() {
        Cfg.putStr(this, KEY, notes.toString());
    }

    private void saveEditing() {
        if (editing < 0 || title == null) {
            return;
        }
        try {
            String t = title.getText().toString().trim();
            String x = body.getText().toString();
            if (t.length() == 0 && x.trim().length() == 0) {
                JSONArray n = new JSONArray();
                for (int i = 0; i < notes.length(); i++) {
                    if (i != editing) {
                        n.put(notes.get(i));
                    }
                }
                notes = n;
            } else {
                JSONObject o = notes.getJSONObject(editing);
                o.put("t", t.length() == 0 ? x.split("\n")[0] : t);
                o.put("b", x);
                o.put("d", System.currentTimeMillis());
            }
            persist();
        } catch (Exception ignored) {
            // keep going
        }
    }

    private void showList() {
        editing = -1;
        LinearLayout body0 = Ui.page(this, "Notes");
        LinearLayout g = Ui.group(this);
        for (int i = notes.length() - 1; i >= 0; i--) {
            try {
                JSONObject o = notes.getJSONObject(i);
                final int idx = i;
                Ui.addTo(g, Ui.row(this, o.optString("t", "Note"),
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(o.optLong("d"))),
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                showEditor(idx);
                            }
                        }));
            } catch (Exception ignored) {
                // skip bad entry
            }
        }
        if (notes.length() == 0) {
            Ui.addTo(g, Ui.row(this, "No notes yet", null, null));
        }
        body0.addView(g);
        TextView add = Ui.text(this, "New note", 17, 0xFFFFFFFF);
        add.setGravity(android.view.Gravity.CENTER);
        add.setBackground(Ui.rounded(0xFFFFD60A, Cfg.dp(this, 26)));
        add.setTextColor(0xFF000000);
        add.setPadding(0, Cfg.dp(this, 14), 0, Cfg.dp(this, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Cfg.dp(this, 16), Cfg.dp(this, 18), Cfg.dp(this, 16), 0);
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    JSONObject o = new JSONObject();
                    o.put("t", "");
                    o.put("b", "");
                    o.put("d", System.currentTimeMillis());
                    notes.put(o);
                    showEditor(notes.length() - 1);
                } catch (Exception ignored) {
                    // cannot happen
                }
            }
        });
        body0.addView(add, lp);
    }

    private void showEditor(int idx) {
        editing = idx;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Cfg.dp(this, 18), Insets.statusBar(this) + Cfg.dp(this, 10), Cfg.dp(this, 18), Insets.navBar(this) + Cfg.dp(this, 12));
        title = new EditText(this);
        title.setHint("Title");
        title.setHintTextColor(0xFF666666);
        title.setTextColor(Ui.FG);
        title.setTextSize(24);
        title.setSingleLine(true);
        title.setBackgroundColor(0);
        body = new EditText(this);
        body.setHint("Start typing");
        body.setHintTextColor(0xFF666666);
        body.setTextColor(Ui.FG);
        body.setTextSize(17);
        body.setGravity(android.view.Gravity.TOP);
        body.setBackgroundColor(0);
        try {
            JSONObject o = notes.getJSONObject(idx);
            title.setText(o.optString("t"));
            body.setText(o.optString("b"));
        } catch (Exception ignored) {
            // empty note
        }
        root.addView(title);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }
}
