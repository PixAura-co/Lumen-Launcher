package com.lumen.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Lumi: "Search or Ask" over a blurred wallpaper, with a glowing orb that pulses while thinking. */
public class LumiActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private ScrollView scroll;
    private Orb orb;
    private EditText input;
    private TextView sub;

    @Override
    protected void onResume() {
        super.onResume();
        if (sub != null) {
            sub.setText(LumenAI.ready(this) ? "Online · " + LumenAI.model(this) : "Powered by Lumen Intelligence");
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new GlassDrawable(this, root, 0, Ui.light ? 0xCCF2F2F7 : 0xB3000000));
        root.setPadding(0, Insets.statusBar(this), 0, Insets.navBar(this));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 12), Cfg.dp(this, 20), Cfg.dp(this, 4));
        orb = new Orb(this);
        head.addView(orb, new LinearLayout.LayoutParams(Cfg.dp(this, 44), Cfg.dp(this, 44)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(Cfg.dp(this, 12), 0, 0, 0);
        TextView n = Ui.text(this, "Lumi", 22, Ui.FG);
        n.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.addView(n);
        sub = Ui.text(this, "Powered by Lumen Intelligence", 12, Ui.SUB);
        t.addView(sub);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView cog = Ui.text(this, "Model", 16, Ui.BLUE);
        cog.setPadding(0, 0, Cfg.dp(this, 16), 0);
        cog.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new android.content.Intent(LumiActivity.this, LumiSettingsActivity.class));
            }
        });
        head.addView(cog);
        TextView close = Ui.text(this, "Done", 16, Ui.BLUE);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finish();
            }
        });
        head.addView(close);
        root.addView(head);

        scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 10), Cfg.dp(this, 16), Cfg.dp(this, 10));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        bubble("How can I help? Try \"open camera\", \"call Mum\", \"timer 5 minutes\", \"weather in Lagos\" or ask me anything.", false);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Cfg.dp(this, 12), Cfg.dp(this, 8), Cfg.dp(this, 12), Cfg.dp(this, 10));
        input = new EditText(this);
        input.setHint("Search or Ask");
        input.setHintTextColor(Ui.SUB);
        input.setTextColor(Ui.FG);
        input.setTextSize(16);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setBackground(new GlassDrawable(this, input, Cfg.dp(this, 24), Ui.light ? 0x66FFFFFF : 0x40808080));
        input.setPadding(Cfg.dp(this, 18), Cfg.dp(this, 12), Cfg.dp(this, 18), Cfg.dp(this, 12));
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int a, KeyEvent e) {
                send();
                return true;
            }
        });
        bar.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView s = Ui.text(this, "Send", 16, Ui.BLUE);
        s.setPadding(Cfg.dp(this, 14), 0, Cfg.dp(this, 4), 0);
        s.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                send();
            }
        });
        bar.addView(s);
        root.addView(bar);
        setContentView(root);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private void bubble(String text, boolean mine) {
        TextView t = Ui.text(this, text, 16, mine ? 0xFFFFFFFF : Ui.FG);
        t.setBackground(Ui.rounded(mine ? Ui.BLUE : (Ui.light ? 0xFFFFFFFF : 0x44808080), Cfg.dp(this, 20)));
        t.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 10), Cfg.dp(this, 14), Cfg.dp(this, 10));
        t.setMaxWidth(Cfg.dp(this, 290));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = mine ? Gravity.RIGHT : Gravity.LEFT;
        lp.topMargin = Cfg.dp(this, 8);
        list.addView(t, lp);
        scroll.post(new Runnable() {
            @Override public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private void send() {
        final String q = input.getText().toString().trim();
        if (q.length() == 0) {
            return;
        }
        input.setText("");
        bubble(q, true);
        orb.thinking(true);
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                LumenIntelligence.Reply rep;
                try {
                    rep = LumenIntelligence.ask(app, q);
                } catch (Throwable t) {
                    rep = new LumenIntelligence.Reply();
                    rep.text = "Something went wrong on my side. Try again.";
                }
                final LumenIntelligence.Reply fr = rep;
                main.post(new Runnable() {
                    @Override public void run() {
                        orb.thinking(false);
                        bubble(fr.text, false);
                        if (fr.action != null) {
                            main.postDelayed(new Runnable() {
                                @Override public void run() {
                                    try {
                                        fr.action.run();
                                    } catch (Throwable ignored) {
                                        // action refused
                                    }
                                }
                            }, 350);
                        }
                    }
                });
            }
        }).start();
    }

    /** Soft aurora orb: three drifting colour blobs, faster while thinking. */
    static final class Orb extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean busy;
        private float t;

        Orb(Context c) {
            super(c);
        }

        void thinking(boolean b) {
            busy = b;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            float r = w / 2f;
            t += busy ? 0.09f : 0.02f;
            int[] cols = {0xFF0A84FF, 0xFFBF5AF2, 0xFF30D5C8};
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(0xFF101020);
            cv.drawCircle(r, r, r * 0.96f, p);
            for (int i = 0; i < 3; i++) {
                float a = t + i * 2.09f;
                float x = r + (float) Math.cos(a) * r * 0.35f;
                float y = r + (float) Math.sin(a * 1.3f) * r * 0.35f;
                p.setShader(new RadialGradient(x, y, r * 0.8f, new int[]{cols[i] & 0x00FFFFFF | 0xE0000000, cols[i] & 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                cv.drawCircle(r, r, r * 0.96f, p);
            }
            p.setShader(new LinearGradient(0, 0, 0, w, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            cv.drawCircle(r, r * 0.8f, r * 0.7f, p);
            p.setShader(null);
            postInvalidateDelayed(32);
        }
    }
}
