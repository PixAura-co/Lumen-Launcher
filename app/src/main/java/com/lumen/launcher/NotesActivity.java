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

    private String query = "";

    private void showList() {
        editing = -1;
        LinearLayout body0 = Ui.page(this, "Notes");
        final EditText q = MsgUi.field(this, "Search notes", query, false);
        q.setSingleLine(true);
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b2, int d) {
            }

            @Override public void onTextChanged(CharSequence c, int a, int b2, int d) {
            }

            @Override public void afterTextChanged(android.text.Editable e) {
                String n = e.toString();
                if (!n.equals(query)) {
                    query = n;
                    fillList();
                }
            }
        });
        body0.addView(q);
        listHost = new LinearLayout(this);
        listHost.setOrientation(LinearLayout.VERTICAL);
        body0.addView(listHost);
        fillList();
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

    private LinearLayout listHost;

    private void fillList() {
        listHost.removeAllViews();
        LinearLayout g = Ui.group(this);
        String ql = query.toLowerCase();
        int shown = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = notes.length() - 1; i >= 0; i--) {
                try {
                    final JSONObject o = notes.getJSONObject(i);
                    boolean pin = o.optBoolean("p");
                    if ((pass == 0) != pin) {
                        continue;
                    }
                    if (ql.length() > 0 && !(o.optString("t").toLowerCase().contains(ql) || o.optString("b").toLowerCase().contains(ql))) {
                        continue;
                    }
                    final int idx = i;
                    LinearLayout r = Ui.row(this, (pin ? "\u2605  " : "") + o.optString("t", "Note"),
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(o.optLong("d"))),
                            new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    showEditor(idx);
                                }
                            });
                    r.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            noteMenu(idx);
                            return true;
                        }
                    });
                    Ui.addTo(g, r);
                    shown++;
                } catch (Exception ignored) {
                    // skip bad entry
                }
            }
        }
        if (shown == 0) {
            Ui.addTo(g, Ui.row(this, notes.length() == 0 ? "No notes yet" : "No matches", null, null));
        }
        listHost.addView(g);
        TextView hint = Ui.text(this, "Hold a note to pin, share or delete.", 12, Ui.SUB);
        hint.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 8), 0, 0);
        listHost.addView(hint);
    }

    private void noteMenu(final int idx) {
        final JSONObject o = notes.optJSONObject(idx);
        if (o == null) {
            return;
        }
        new IosDialog.Builder(this).setTitle(o.optString("t", "Note")).setItems(
                new CharSequence[]{o.optBoolean("p") ? "Unpin" : "Pin to top", "Share", "Delete"},
                new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            if (w == 0) {
                                o.put("p", !o.optBoolean("p"));
                            } else if (w == 1) {
                                share(o.optString("t"), o.optString("b"));
                                return;
                            } else {
                                JSONArray n = new JSONArray();
                                for (int i = 0; i < notes.length(); i++) {
                                    if (i != idx) {
                                        n.put(notes.get(i));
                                    }
                                }
                                notes = n;
                            }
                            persist();
                            showList();
                        } catch (Exception ignored) {
                            // keep going
                        }
                    }
                }).show();
    }

    private void share(String t, String b) {
        android.content.Intent s = new android.content.Intent(android.content.Intent.ACTION_SEND);
        s.setType("text/plain");
        s.putExtra(android.content.Intent.EXTRA_SUBJECT, t);
        s.putExtra(android.content.Intent.EXTRA_TEXT, (t.length() > 0 ? t + "\n\n" : "") + b);
        startActivity(android.content.Intent.createChooser(s, "Share note"));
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
        LinearLayout bar = new LinearLayout(this);
        final TextView count = Ui.text(this, "", 12, Ui.SUB);
        bar.addView(count, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView sh = Ui.text(this, "Share", 15, Ui.BLUE);
        sh.setPadding(Cfg.dp(this, 12), Cfg.dp(this, 6), Cfg.dp(this, 12), Cfg.dp(this, 6));
        sh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                share(title.getText().toString(), body.getText().toString());
            }
        });
        bar.addView(sh);
        TextView dl = Ui.text(this, "Delete", 15, 0xFFFF453A);
        dl.setPadding(Cfg.dp(this, 12), Cfg.dp(this, 6), 0, Cfg.dp(this, 6));
        dl.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                title.setText("");
                body.setText("");
                saveEditing();
                showList();
            }
        });
        bar.addView(dl);
        body.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b2, int d) {
            }

            @Override public void onTextChanged(CharSequence c, int a, int b2, int d) {
            }

            @Override public void afterTextChanged(android.text.Editable e) {
                String t = e.toString().trim();
                count.setText((t.length() == 0 ? 0 : t.split("\\s+").length) + " words, " + e.length() + " characters");
            }
        });
        root.addView(bar);
        root.addView(title);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }
}
