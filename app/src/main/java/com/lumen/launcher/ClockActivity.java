package com.lumen.launcher;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TimePicker;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Lumen Clock: world clock, real alarms, stopwatch with laps and multiple timers, with a floating tab bar. */
public class ClockActivity extends Activity {
    private static final String[] DEFAULT_ZONES = {"Africa/Lagos", "Europe/London", "America/New_York", "Asia/Dubai", "Asia/Tokyo"};
    private static final long[] PRESETS = {60000L, 180000L, 300000L, 600000L, 900000L, 1800000L, 3600000L};

    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout content;
    private int tab;
    private Face face;
    private TextView stopText;
    private boolean swRunning;
    private long swBase;
    private long swElapsed;
    private long lastLapAt;
    private final List<Long> laps = new ArrayList<Long>();
    private LinearLayout lapBox;
    private final List<TextView> timerViews = new ArrayList<TextView>();
    private final List<ClockStore.Timer> timerRefs = new ArrayList<ClockStore.Timer>();
    private final List<TextView> worldViews = new ArrayList<TextView>();
    private final List<String> worldZones = new ArrayList<String>();
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (face != null) {
                face.invalidate();
            }
            if (stopText != null && swRunning) {
                stopText.setText(fmt(swElapsed + SystemClock.elapsedRealtime() - swBase));
            }
            long now = System.currentTimeMillis();
            boolean expired = false;
            for (int i = 0; i < timerViews.size(); i++) {
                long left = timerRefs.get(i).endAt - now;
                timerViews.get(i).setText(hms(Math.max(0, left)));
                if (left <= 0) {
                    expired = true;
                }
            }
            if (expired && tab == 3) {
                render();
            }
            for (int i = 0; i < worldViews.size(); i++) {
                worldViews.get(i).setText(timeIn(worldZones.get(i)));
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
        root.setPadding(0, Insets.statusBar(this), 0, 0);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 8), Cfg.dp(this, 12), Cfg.dp(this, 2));
        TextView title = Ui.text(this, "Clock", 30, Ui.FG);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView set = Ui.text(this, "Settings", 16, Ui.BLUE);
        set.setPadding(Cfg.dp(this, 12), Cfg.dp(this, 8), Cfg.dp(this, 12), Cfg.dp(this, 8));
        set.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(ClockActivity.this, ClockSettingsActivity.class));
            }
        });
        head.addView(set);
        root.addView(head);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        sv.setPadding(0, 0, 0, Cfg.dp(this, 100));
        sv.setClipToPadding(false);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        FloatingTabBar bar = new FloatingTabBar(this, new String[]{"World", "Alarm", "Stopwatch", "Timer"},
                new String[]{"globe", "clock.fill", "stopwatch.fill", "timer"}, tab, new FloatingTabBar.OnSelect() {
                    @Override public void on(int i) {
                        tab = i;
                        render();
                    }
                });
        setContentView(FloatingTabBar.host(this, root, bar));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.refresh(this);
        render();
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

    private static String hms(long ms) {
        long t = (ms + 999) / 1000;
        long hh = t / 3600;
        long mm = t / 60 % 60;
        long ss = t % 60;
        return hh > 0 ? String.format(Locale.US, "%d:%02d:%02d", hh, mm, ss) : String.format(Locale.US, "%02d:%02d", mm, ss);
    }

    private String pattern(boolean seconds) {
        boolean h24 = Cfg.bool(this, "clock_24h", true);
        return (h24 ? "HH:mm" : "h:mm") + (seconds ? ":ss" : "") + (h24 ? "" : " a");
    }

    private String timeIn(String zone) {
        SimpleDateFormat f = new SimpleDateFormat(pattern(Cfg.bool(this, "clock_seconds", false)), Locale.getDefault());
        f.setTimeZone(TimeZone.getTimeZone(zone));
        return f.format(new Date());
    }

    private List<String> zones() {
        String saved = Cfg.str(this, "clock_zones", "");
        List<String> l = new ArrayList<String>();
        if (saved.length() == 0) {
            l.addAll(Arrays.asList(DEFAULT_ZONES));
        } else {
            for (String s : saved.split(",")) {
                if (s.length() > 0) {
                    l.add(s);
                }
            }
        }
        return l;
    }

    private void saveZones(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(s);
        }
        Cfg.putStr(this, "clock_zones", sb.length() == 0 ? "," : sb.toString());
    }

    private void render() {
        content.removeAllViews();
        face = null;
        stopText = null;
        timerViews.clear();
        timerRefs.clear();
        worldViews.clear();
        worldZones.clear();
        if (tab == 0) {
            world();
        } else if (tab == 1) {
            alarms();
        } else if (tab == 2) {
            stopwatch();
        } else {
            timers();
        }
    }

    // ---------------------------------------------------------------- world

    private void world() {
        if (Cfg.bool(this, "clock_analog", true)) {
            face = new Face(this);
            content.addView(face, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 230)));
        } else {
            TextView big = Ui.text(this, timeIn(TimeZone.getDefault().getID()), 64, Ui.FG);
            big.setGravity(Gravity.CENTER);
            big.setTypeface(android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL));
            big.setPadding(0, Cfg.dp(this, 50), 0, Cfg.dp(this, 50));
            content.addView(big);
            worldViews.add(big);
            worldZones.add(TimeZone.getDefault().getID());
        }
        LinearLayout g = Ui.group(this);
        final List<String> zs = zones();
        Date now = new Date();
        for (final String z : zs) {
            if (z.equals(",")) {
                continue;
            }
            TimeZone tz = TimeZone.getTimeZone(z);
            int offMin = (tz.getOffset(now.getTime()) - TimeZone.getDefault().getOffset(now.getTime())) / 60000;
            String rel = offMin == 0 ? "Same time" : (offMin > 0 ? "+" : "-") + Math.abs(offMin) / 60 + (offMin % 60 != 0 ? ":" + String.format(Locale.US, "%02d", Math.abs(offMin) % 60) : "") + "h";
            Calendar0 cal = new Calendar0();
            String day = cal.dayWord(tz);
            LinearLayout row = Ui.row(this, z.substring(z.indexOf('/') + 1).replace('_', ' '), day + ", " + rel, null);
            TextView tv = Ui.text(this, timeIn(z), 22, Ui.FG);
            row.addView(tv);
            worldViews.add(tv);
            worldZones.add(z);
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    new IosDialog.Builder(ClockActivity.this).setTitle("Remove city?").setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            zs.remove(z);
                            saveZones(zs);
                            render();
                        }
                    }).setNegativeButton("Cancel", null).show();
                    return true;
                }
            });
            Ui.addTo(g, row);
        }
        Ui.addTo(g, Ui.row(this, "Add city", "Hold a city to remove it", new View.OnClickListener() {
            @Override public void onClick(View v) {
                addCity();
            }
        }));
        content.addView(g);
    }

    /** Tiny helper that names whether a zone is today, tomorrow or yesterday compared with here. */
    private static final class Calendar0 {
        String dayWord(TimeZone tz) {
            java.util.Calendar here = java.util.Calendar.getInstance();
            java.util.Calendar there = java.util.Calendar.getInstance(tz);
            int a = here.get(java.util.Calendar.DAY_OF_YEAR);
            int b = there.get(java.util.Calendar.DAY_OF_YEAR);
            if (a == b) {
                return "Today";
            }
            return b > a || (b == 1 && a > 300) ? "Tomorrow" : "Yesterday";
        }
    }

    private void addCity() {
        final String[] ids = TimeZone.getAvailableIDs();
        final List<String> all = new ArrayList<String>();
        for (String id : ids) {
            if (id.indexOf('/') > 0 && !id.startsWith("Etc/") && !id.startsWith("SystemV/")) {
                all.add(id);
            }
        }
        Collections.sort(all);
        final EditText q = MsgUi.field(this, "Search city or region", "", false);
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(q);
        final LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        ScrollView rs = new ScrollView(this);
        rs.addView(results);
        box.addView(rs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 260)));
        final IosDialog.Builder bd = new IosDialog.Builder(this).setTitle("Add city").setView(box).setNegativeButton("Close", null);
        final Runnable fill = new Runnable() {
            @Override public void run() {
                results.removeAllViews();
                String f = q.getText().toString().trim().toLowerCase(Locale.US).replace(' ', '_');
                int n = 0;
                for (final String id : all) {
                    if (f.length() > 0 && !id.toLowerCase(Locale.US).contains(f)) {
                        continue;
                    }
                    if (n++ > 40) {
                        break;
                    }
                    TextView t = Ui.text(ClockActivity.this, id.replace('_', ' '), 16, Ui.FG);
                    t.setPadding(Cfg.dp(ClockActivity.this, 8), Cfg.dp(ClockActivity.this, 10), 0, Cfg.dp(ClockActivity.this, 10));
                    t.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            List<String> zs = zones();
                            if (!zs.contains(id)) {
                                zs.add(id);
                                saveZones(zs);
                            }
                            render();
                            Ui.toast(ClockActivity.this, "Added");
                        }
                    });
                    results.addView(t);
                }
            }
        };
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override public void afterTextChanged(Editable e) {
                fill.run();
            }
        });
        fill.run();
        bd.show();
    }

    // ---------------------------------------------------------------- alarms

    private void alarms() {
        final List<ClockStore.Alarm> list = ClockStore.alarms(this);
        LinearLayout g = Ui.group(this);
        for (final ClockStore.Alarm a : list) {
            String t = String.format(Locale.US, "%02d:%02d", a.hour, a.min);
            if (!Cfg.bool(this, "clock_24h", true)) {
                t = (a.hour % 12 == 0 ? 12 : a.hour % 12) + String.format(Locale.US, ":%02d", a.min) + (a.hour < 12 ? " AM" : " PM");
            }
            String sub = (a.label.length() > 0 ? a.label + ", " : "") + ClockStore.repeatText(a.days);
            LinearLayout row = Ui.switchRow(this, t, sub, a.on, new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                    a.on = on;
                    ClockStore.saveAlarms(ClockActivity.this, list);
                    ClockStore.schedule(ClockActivity.this, a);
                    if (on) {
                        Ui.toast(ClockActivity.this, "Rings in " + until(ClockStore.next(a)));
                    }
                }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    editAlarm(a, list);
                    return true;
                }
            });
            Ui.addTo(g, row);
        }
        Ui.addTo(g, Ui.row(this, "Add alarm", list.isEmpty() ? "Set a time" : "Hold an alarm to edit or delete it", new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClockStore.Alarm a = new ClockStore.Alarm();
                a.id = ClockStore.newId();
                a.hour = 7;
                a.min = 0;
                editAlarm(a, list);
            }
        }));
        content.addView(g);
        ((LinearLayout.LayoutParams) g.getLayoutParams()).topMargin = Cfg.dp(this, 12);
    }

    private String until(long at) {
        long m = (at - System.currentTimeMillis()) / 60000;
        return (m / 60) + "h " + (m % 60) + "m";
    }

    private void editAlarm(final ClockStore.Alarm a, final List<ClockStore.Alarm> list) {
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override public void onTimeSet(TimePicker p, int hr, int min) {
                a.hour = hr;
                a.min = min;
                a.on = true;
                options(a, list);
            }
        }, a.hour, a.min, Cfg.bool(this, "clock_24h", true)).show();
    }

    private void options(final ClockStore.Alarm a, final List<ClockStore.Alarm> list) {
        final String[] dn = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
        final boolean[] on = new boolean[7];
        for (int i = 0; i < 7; i++) {
            on[i] = (a.days & (1 << i)) != 0;
        }
        final EditText label = MsgUi.field(this, "Label", a.label, false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(label);
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            LinearLayout r = Ui.switchRow(this, dn[i], null, on[i], new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton v, boolean isOn) {
                    on[idx] = isOn;
                }
            });
            box.addView(r);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new IosDialog.Builder(this).setTitle("Repeat on").setView(sv).setPositiveButton("Save", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                int m = 0;
                for (int i = 0; i < 7; i++) {
                    if (on[i]) {
                        m |= 1 << i;
                    }
                }
                a.days = m;
                a.label = label.getText().toString().trim();
                boolean found = false;
                for (ClockStore.Alarm x : list) {
                    if (x.id.equals(a.id)) {
                        found = true;
                    }
                }
                if (!found) {
                    list.add(a);
                }
                Collections.sort(list, new java.util.Comparator<ClockStore.Alarm>() {
                    @Override public int compare(ClockStore.Alarm x, ClockStore.Alarm y) {
                        return (x.hour * 60 + x.min) - (y.hour * 60 + y.min);
                    }
                });
                ClockStore.saveAlarms(ClockActivity.this, list);
                ClockStore.schedule(ClockActivity.this, a);
                Ui.toast(ClockActivity.this, "Rings in " + until(ClockStore.next(a)));
                render();
            }
        }).setNegativeButton("Delete", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                ClockStore.cancel(ClockActivity.this, a.id, "alarm");
                for (int i = list.size() - 1; i >= 0; i--) {
                    if (list.get(i).id.equals(a.id)) {
                        list.remove(i);
                    }
                }
                ClockStore.saveAlarms(ClockActivity.this, list);
                render();
            }
        }).show();
    }

    // ---------------------------------------------------------------- stopwatch

    private void stopwatch() {
        stopText = Ui.text(this, fmt(swElapsed + (swRunning ? SystemClock.elapsedRealtime() - swBase : 0)), 56, Ui.FG);
        stopText.setGravity(Gravity.CENTER);
        stopText.setTypeface(android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL));
        stopText.setPadding(0, Cfg.dp(this, 40), 0, Cfg.dp(this, 30));
        content.addView(stopText);
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER);
        final TextView go = btn(swRunning ? "Stop" : "Start", swRunning ? 0xFFFF453A : 0xFF30D158);
        TextView second = btn(swRunning ? "Lap" : "Reset", 0xFF3A3A3C);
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
        second.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (swRunning) {
                    long total = swElapsed + SystemClock.elapsedRealtime() - swBase;
                    laps.add(0, total - lastLapAt);
                    lastLapAt = total;
                } else {
                    swElapsed = 0;
                    lastLapAt = 0;
                    laps.clear();
                }
                render();
            }
        });
        r.addView(second);
        r.addView(go);
        content.addView(r);
        lapBox = Ui.group(this);
        if (!laps.isEmpty()) {
            long best = Long.MAX_VALUE;
            long worst = 0;
            for (Long l : laps) {
                best = Math.min(best, l.longValue());
                worst = Math.max(worst, l.longValue());
            }
            for (int i = 0; i < laps.size(); i++) {
                long l = laps.get(i).longValue();
                LinearLayout row = Ui.row(this, "Lap " + (laps.size() - i), laps.size() > 1 && l == best ? "Fastest" : (laps.size() > 1 && l == worst ? "Slowest" : null), null);
                row.addView(Ui.text(this, fmt(l), 18, laps.size() > 1 && l == best ? 0xFF30D158 : (laps.size() > 1 && l == worst ? 0xFFFF453A : Ui.FG)));
                Ui.addTo(lapBox, row);
            }
            content.addView(lapBox);
            ((LinearLayout.LayoutParams) lapBox.getLayoutParams()).topMargin = Cfg.dp(this, 24);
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

    // ---------------------------------------------------------------- timers

    private void timers() {
        List<ClockStore.Timer> list = ClockStore.timers(this);
        long now = System.currentTimeMillis();
        LinearLayout running = Ui.group(this);
        for (final ClockStore.Timer t : list) {
            if (t.endAt <= now) {
                continue;
            }
            LinearLayout row = Ui.row(this, t.label.length() > 0 ? t.label : hms(t.total) + " timer", "Hold to cancel", null);
            TextView tv = Ui.text(this, hms(t.endAt - now), 26, Ui.FG);
            row.addView(tv);
            timerViews.add(tv);
            timerRefs.add(t);
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    ClockStore.removeTimer(ClockActivity.this, t.id);
                    render();
                    return true;
                }
            });
            Ui.addTo(running, row);
        }
        if (!timerViews.isEmpty()) {
            content.addView(running);
            ((LinearLayout.LayoutParams) running.getLayoutParams()).topMargin = Cfg.dp(this, 12);
        }
        content.addView(Ui.header(this, "START A TIMER"));
        LinearLayout g = Ui.group(this);
        for (final long ms : PRESETS) {
            Ui.addTo(g, Ui.row(this, ms >= 3600000L ? (ms / 3600000L) + " hour" : (ms / 60000L) + " minutes", null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClockStore.startTimer(ClockActivity.this, ms, "");
                    render();
                }
            }));
        }
        Ui.addTo(g, Ui.row(this, "Custom", "Pick hours and minutes", new View.OnClickListener() {
            @Override public void onClick(View v) {
                new TimePickerDialog(ClockActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker p, int hr, int min) {
                        long ms = (hr * 60L + min) * 60000L;
                        if (ms > 0) {
                            ClockStore.startTimer(ClockActivity.this, ms, "");
                            render();
                        }
                    }
                }, 0, 10, true).show();
            }
        }));
        content.addView(g);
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
