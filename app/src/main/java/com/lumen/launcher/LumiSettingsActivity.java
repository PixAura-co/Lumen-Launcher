package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.List;

/** Lumi settings: online AI key, live model list and a switch to keep Lumi fully offline. */
public class LumiSettingsActivity extends Activity {
    private LinearLayout body;
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Lumi");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        body.removeAllViews();
        String k = LumenAI.key(this);
        body.addView(Ui.header(this, "ONLINE AI"));
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.switchRow(this, "Use online AI", "Lumi answers general questions with the model below. Phone commands stay on the device",
                Cfg.bool(this, LumenAI.USE, true), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LumiSettingsActivity.this, LumenAI.USE, on);
                    }
                }));
        Ui.addTo(g, Ui.row(this, "API key", k.length() == 0 ? "Not set. Tap to paste your Groq key"
                : "Saved on this phone (" + k.substring(0, Math.min(4, k.length())) + "...)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                askKey();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Model", LumenAI.model(this) + ". Tap to load the live list", new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickModel();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Clear conversation memory", "Lumi forgets the current chat", new View.OnClickListener() {
            @Override public void onClick(View v) {
                LumenAI.forget();
                Ui.toast(LumiSettingsActivity.this, "Done");
            }
        }));
        body.addView(g);
        body.addView(Ui.header(this, "PRIVACY"));
        LinearLayout g2 = Ui.group(this);
        Ui.addTo(g2, Ui.row(this, "Where your key lives", "Only in this phone's private storage. It is never part of the app file or its source code. Questions you ask go to Groq when online AI is on", null));
        body.addView(g2);
    }

    private void askKey() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint("gsk_...");
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setTextColor(Ui.FG);
        new IosDialog.Builder(this).setTitle("Groq API key").setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Cfg.putStr(LumiSettingsActivity.this, LumenAI.KEY, e.getText().toString().trim());
                        LumenAI.forget();
                        render();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void pickModel() {
        if (LumenAI.key(this).length() == 0) {
            Ui.toast(this, "Add your key first");
            return;
        }
        Ui.toast(this, "Loading models...");
        final android.content.Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                List<String> m = null;
                String err = null;
                try {
                    m = LumenAI.models(app);
                } catch (Throwable t) {
                    err = t.getMessage();
                }
                final List<String> fm = m;
                final String fe = err;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        if (fm == null || fm.isEmpty()) {
                            Ui.toast(LumiSettingsActivity.this, fe == null ? "No models found" : fe);
                            return;
                        }
                        final CharSequence[] items = fm.toArray(new CharSequence[0]);
                        int cur = fm.indexOf(LumenAI.model(LumiSettingsActivity.this));
                        new IosDialog.Builder(LumiSettingsActivity.this).setTitle("Choose a model")
                                .setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        Cfg.putStr(LumiSettingsActivity.this, LumenAI.MODEL, items[w].toString());
                                        LumenAI.forget();
                                        d.dismiss();
                                        render();
                                    }
                                }).show();
                    }
                });
            }
        }).start();
    }
}
