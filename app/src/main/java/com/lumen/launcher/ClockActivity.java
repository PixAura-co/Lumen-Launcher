package com.lumen.launcher;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.TimePicker;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Lumen Clock: analog + world clocks, real system alarms through the alarm intent, and a stopwatch. */
public class ClockActivity extends Activity {

    private static final String[][] CITIES = {{"Lagos", "Africa/Lagos"}, {"London", "Europe/London"},
            {"Paris", "Europe/Paris"}, {"Dubai", "Asia/Dubai"}, {"Mumbai", "Asia/Kolkata"}, {"Tokyo", "Asia/Tokyo"},
            {"Sydney", "Australia/Sydney"}, {"New York", "America/New_York"}, {"Los Angeles", "America/Los_Angeles"}};

    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout content;
    private int tab;
    private Face face;
    private TextView stopText;
    private boolean swRunning;
    private long swBase;
    private long swElapsed;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (face != null) {
                face.invalidate();
            }
            if (stopText != null && swRunning) {
                stopText.setText(fmt(swElapsed + SystemClock.elapsedRealtime() - swBase));
            }
            h.postDelayed(this, 50);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(0, Insets.statusBar(this), 0, Insets.navBar(this));
        LinearLayout tabs = new LinearLayout(this);
        String[] names = {"World", "Alarm", "Stopwatch"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, names[i], 15, Ui.FG);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Cfg.dp(this, 14), 0, Cfg.dp(this, 14));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tab = idx;
                    render();
                }
            });
            tabs.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(tabs);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(content);
        sv.setPadding(0, 0, 0, Cfg.dp(this, 40));
        sv.setClipToPadding(false);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
    }

    private static String fmt(long ms) {
        long cs = ms / 10 % 100;
        long s = ms / 1000 % 60;
        long m = ms / 60000;
        return String.format(Locale.US, "%02d:%02d.%02d", m, s, cs);
    }

    private void render() {
        content.removeAllViews();
        face = null;
        stopText = null;
        if (tab == 0) {
            face = new Face(this);
            content.addView(face, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 230)));
            LinearLayout g = Ui.group(this);
            Date now = new Date();
            for (String[] c : CITIES) {
                TimeZone tz = TimeZone.getTimeZone(c[1]);
                SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.getDefault());
                f.setTimeZone(tz);
                int offH = (tz.getOffset(now.getTime()) - TimeZone.getDefault().getOffset(now.getTime())) / 3600000;
                String rel = offH == 0 ? "Same time" : (offH > 0 ? "+" : "") + offH + "h";
                LinearLayout row = Ui.row(this, c[0], rel, null);
                TextView tv = Ui.text(this, f.format(now), 22, Ui.FG);
                row.addView(tv);
                Ui.addTo(g, row);
            }
            content.addView(g);
        } else if (tab == 1) {
            LinearLayout g = Ui.group(this);
            g.setPadding(0, 0, 0, 0);
            Ui.addTo(g, Ui.row(this, "Add alarm", "Pick a time; it is created in the phone's real alarm clock",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            new TimePickerDialog(ClockActivity.this, new TimePickerDialog.OnTimeSetListener() {
                                @Override public void onTimeSet(TimePicker p, int hr, int min) {
                                    Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
                                            .putExtra(AlarmClock.EXTRA_HOUR, hr).putExtra(AlarmClock.EXTRA_MINUTES, min);
                                    try {
                                        startActivity(i);
                                    } catch (Throwable t) {
                                        Ui.toast(ClockActivity.this, "No alarm app found");
                                    }
                                }
                            }, 7, 0, true).show();
                        }
                    }));
            Ui.addTo(g, Ui.row(this, "Show alarms", "Open the phone's alarm list", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        startActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS));
                    } catch (Throwable t) {
                        Ui.toast(ClockActivity.this, "No alarm app found");
                    }
                }
            }));
            content.addView(g);
            ((LinearLayout.LayoutParams) g.getLayoutParams()).topMargin = Cfg.dp(this, 16);
        } else {
            stopText = Ui.text(this, fmt(swElapsed + (swRunning ? SystemClock.elapsedRealtime() - swBase : 0)), 56, Ui.FG);
            stopText.setGravity(Gravity.CENTER);
            stopText.setTypeface(android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL));
            stopText.setPadding(0, Cfg.dp(this, 60), 0, Cfg.dp(this, 40));
            content.addView(stopText);
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER);
            final TextView go = btn(swRunning ? "Stop" : "Start", swRunning ? 0xFFFF453A : 0xFF30D158);
            TextView reset = btn("Reset", 0xFF3A3A3C);
            go.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (swRunning) {
                        swElapsed += SystemClock.elapsedRealtime() - swBase;
                        swRunning = false;
                    } else {
                        swBase = SystemClock.elapsedRealtime();
                        swRunning = true;
                    }
                    render();
                }
            });
            reset.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    swRunning = false;
                    swElapsed = 0;
                    render();
                }
            });
            r.addView(reset);
            r.addView(go);
            content.addView(r);
        }
    }

    private TextView btn(String s, int color) {
        TextView t = Ui.text(this, s, 17, 0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.rounded(color, Cfg.dp(this, 40)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Cfg.dp(this, 80), Cfg.dp(this, 80));
        lp.setMargins(Cfg.dp(this, 16), 0, Cfg.dp(this, 16), 0);
        t.setLayoutParams(lp);
        return t;
    }

    /** Analog face with smooth second hand. */
    private static final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Face(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            float h2 = getHeight();
            float r = Math.min(w, h2) / 2f - Cfg.dp(getContext(), 14);
            float cx = w / 2f;
            float cy = h2 / 2f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Cfg.dp(getContext(), 2));
            p.setColor(0xFF3A3A3C);
            cv.drawCircle(cx, cy, r, p);
            p.setColor(Ui.FG);
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6;
                cv.drawLine((float) (cx + Math.sin(a) * r * 0.88), (float) (cy - Math.cos(a) * r * 0.88),
                        (float) (cx + Math.sin(a) * r * 0.96), (float) (cy - Math.cos(a) * r * 0.96), p);
            }
            java.util.Calendar c = java.util.Calendar.getInstance();
            float sec = c.get(java.util.Calendar.SECOND) + c.get(java.util.Calendar.MILLISECOND) / 1000f;
            float min = c.get(java.util.Calendar.MINUTE) + sec / 60f;
            float hr = c.get(java.util.Calendar.HOUR) + min / 60f;
            hand(cv, cx, cy, hr / 12f, r * 0.5f, 5, Ui.FG);
            hand(cv, cx, cy, min / 60f, r * 0.75f, 3, Ui.FG);
            hand(cv, cx, cy, sec / 60f, r * 0.85f, 1.5f, 0xFFFF9F0A);
        }

        private void hand(Canvas cv, float cx, float cy, float frac, float len, float widthDp, int color) {
            p.setStrokeWidth(Cfg.dp(getContext(), widthDp));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(color);
            double a = frac * 2 * Math.PI;
            cv.drawLine(cx, cy, (float) (cx + Math.sin(a) * len), (float) (cy - Math.cos(a) * len), p);
        }
    }
}
