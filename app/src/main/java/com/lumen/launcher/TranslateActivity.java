package com.lumen.launcher;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.os.AsyncTask;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

/** Lumen Translate: text translation using the free MyMemory service. */
public class TranslateActivity extends Activity {
    private static final String[] NAMES = {"English", "French", "Spanish", "German", "Portuguese", "Italian", "Arabic", "Hausa", "Yoruba", "Igbo", "Swahili", "Chinese", "Hindi", "Russian", "Japanese"};
    private static final String[] CODES = {"en", "fr", "es", "de", "pt", "it", "ar", "ha", "yo", "ig", "sw", "zh-CN", "hi", "ru", "ja"};
    private int from, to = 1;
    private TextView fromBtn, toBtn, out;
    private EditText in;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        from = Integer.parseInt(Cfg.str(this, "tr_from", "0"));
        to = Integer.parseInt(Cfg.str(this, "tr_to", "1"));
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Cfg.dp(this, 14), Insets.statusBar(this) + Cfg.dp(this, 6), Cfg.dp(this, 14), Insets.navBar(this) + Cfg.dp(this, 20));
        sv.addView(body);
        TextView title = Ui.text(this, "Translate", 30, Ui.FG);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        body.addView(title);
        LinearLayout langs = new LinearLayout(this);
        langs.setGravity(Gravity.CENTER_VERTICAL);
        langs.setPadding(0, Cfg.dp(this, 12), 0, Cfg.dp(this, 8));
        fromBtn = chip();
        toBtn = chip();
        TextView swap = Ui.text(this, "⇄", 22, Ui.BLUE);
        swap.setPadding(Cfg.dp(this, 14), 0, Cfg.dp(this, 14), 0);
        swap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int t = from;
                from = to;
                to = t;
                labels();
            }
        });
        langs.addView(fromBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        langs.addView(swap);
        langs.addView(toBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(langs);
        fromBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                choose(true);
            }
        });
        toBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                choose(false);
            }
        });
        in = MsgUi.field(this, "Type or paste text", "", true);
        in.setMinLines(4);
        body.addView(in);
        TextView go = Ui.text(this, "Translate", 17, 0xFFFFFFFF);
        go.setGravity(Gravity.CENTER);
        go.setBackground(Ui.rounded(Ui.BLUE, Cfg.dp(this, 14)));
        go.setPadding(0, Cfg.dp(this, 14), 0, Cfg.dp(this, 14));
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                run();
            }
        });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gl.topMargin = Cfg.dp(this, 12);
        body.addView(go, gl);
        out = Ui.text(this, "", 20, Ui.FG);
        out.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 18), Cfg.dp(this, 6), Cfg.dp(this, 8));
        out.setTextIsSelectable(true);
        body.addView(out);
        TextView copy = Ui.text(this, "Copy translation", 15, Ui.BLUE);
        copy.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 8), 0, 0);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (out.getText().length() > 0) {
                    ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Translation", out.getText()));
                    Ui.toast(TranslateActivity.this, "Copied");
                }
            }
        });
        body.addView(copy);
        TextView note = Ui.text(this, "Needs internet. Free service, long texts are cut at about 500 characters.", 12, Ui.SUB);
        note.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 16), 0, 0);
        body.addView(note);
        setContentView(sv);
        labels();
    }

    private TextView chip() {
        TextView t = Ui.text(this, "", 16, Ui.FG);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 12)));
        t.setPadding(0, Cfg.dp(this, 12), 0, Cfg.dp(this, 12));
        return t;
    }

    private void labels() {
        fromBtn.setText(NAMES[from]);
        toBtn.setText(NAMES[to]);
        Cfg.putStr(this, "tr_from", "" + from);
        Cfg.putStr(this, "tr_to", "" + to);
    }

    private void choose(final boolean src) {
        new IosDialog.Builder(this).setTitle(src ? "Translate from" : "Translate to").setItems(NAMES, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (src) {
                    from = w;
                } else {
                    to = w;
                }
                labels();
            }
        }).show();
    }

    private void run() {
        String q = in.getText().toString().trim();
        if (q.length() == 0) {
            return;
        }
        if (q.length() > 500) {
            q = q.substring(0, 500);
        }
        out.setText("Translating...");
        final String text = q;
        new AsyncTask<Void, Void, String>() {
            @Override protected String doInBackground(Void... v) {
                try {
                    String u = "https://api.mymemory.translated.net/get?q=" + java.net.URLEncoder.encode(text, "UTF-8") + "&langpair=" + CODES[from] + "%7C" + CODES[to];
                    JSONObject o = new JSONObject(MusicNet.getText(TranslateActivity.this, u));
                    String r = o.getJSONObject("responseData").getString("translatedText");
                    return android.text.Html.fromHtml(r).toString();
                } catch (Throwable t) {
                    return "Could not translate. Check your internet.";
                }
            }

            @Override protected void onPostExecute(String r) {
                out.setText(r);
            }
        }.execute();
    }
}
