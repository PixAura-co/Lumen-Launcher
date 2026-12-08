package com.lumen.launcher;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.provider.AlarmClock;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Clarity Mode shell: a calm, near-black screen with a large clock and the few things you chose. Everything is
 * plain views (no images, no animation), so the GPU stays idle and an OLED panel stays dark. The accent colour,
 * list or tiles, icons, clock size, background and the shortcut set are all customisable in Clarity settings.
 */
final class ClarityView extends LinearLayout {

    interface Host {
        void exitClarity();

        void openSettings();

        /** Launches an intent; needsNet pauses the API 19 all-or-nothing firewall first. */
        void launch(Intent intent, boolean needsNet);
    }

    private final Host host;
    private TextView clockView;
    private TextView dateView;
    private TextView statusView;
    private TextView hotspotLabel;
    private String sig = "";

    ClarityView(Context c, Host h) {
        super(c);
        host = h;
        setOrientation(VERTICAL);
        setFitsSystemWindows(true);
        build();
    }

    private static final class Entry {
        String label;
        String symbol;
        Intent intent;
        boolean net;
        Runnable action;
        boolean hotspot;
    }

    private List<Entry> entries() {
        Context c = getContext();
        List<Entry> out = new ArrayList<Entry>();
        if (Cfg.bool(c, ClarityPrefs.B_PHONE, true)) {
            Entry e = new Entry();
            e.label = "Phone";
            e.symbol = "phone.fill";
            e.intent = new Intent(c, LumenPhoneActivity.class);
            out.add(e);
        }
        if (Cfg.bool(c, ClarityPrefs.B_MSG, true)) {
            Entry e = new Entry();
            e.label = "Messages";
            e.symbol = "message.fill";
            e.intent = new Intent(c, LumenMessagesActivity.class);
            e.net = true;
            out.add(e);
        }
        if (Cfg.bool(c, ClarityPrefs.B_NET, true)) {
            Entry e = new Entry();
            e.label = "Internet";
            e.symbol = "globe";
            HomeStore.Entry r = Sys.resolve(c, Sys.category(Intent.CATEGORY_APP_BROWSER));
            e.intent = r == null ? null : r.intent;
            e.net = true;
            out.add(e);
        }
        if (Cfg.bool(c, ClarityPrefs.B_HOT, true)) {
            Entry e = new Entry();
            e.label = "Hotspot";
            e.symbol = "personalhotspot";
            e.hotspot = true;
            e.action = new Runnable() {
                @Override public void run() {
                    toggleHotspot();
                }
            };
            out.add(e);
        }
        if (Cfg.bool(c, ClarityPrefs.B_CLOCK, true)) {
            Entry e = new Entry();
            e.label = "Clock";
            e.symbol = "clock.fill";
            e.intent = clockIntent();
            out.add(e);
        }
        Set<String> apps = Cfg.set(c, ClarityPrefs.APPS);
        PackageManager pm = c.getPackageManager();
        List<Entry> extra = new ArrayList<Entry>();
        for (String s : apps) {
            int slash = s.indexOf('/');
            if (slash < 0) {
                continue;
            }
            try {
                ComponentName cn = new ComponentName(s.substring(0, slash), s.substring(slash + 1));
                Entry e = new Entry();
                e.label = String.valueOf(pm.getActivityInfo(cn, 0).loadLabel(pm));
                e.symbol = null;
                e.intent = HomeStore.launcherIntent(cn);
                e.net = Cfg.bool(c, ClarityPrefs.NET, true);
                extra.add(e);
            } catch (Throwable ignored) {
                // app removed
            }
        }
        java.util.Collections.sort(extra, new java.util.Comparator<Entry>() {
            @Override public int compare(Entry a, Entry b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        out.addAll(extra);
        return out;
    }

    private void build() {
        final Context c = getContext();
        removeAllViews();
        sig = ClarityPrefs.signature(c);
        setBackgroundColor(ClarityPrefs.bg(c));
        final int accent = ClarityPrefs.accent(c);
        int pad = Cfg.dp(c, 26);
        setPadding(pad, Cfg.dp(c, 14), pad, Cfg.dp(c, 16));

        int clockMode = Cfg.sp(c).getInt(ClarityPrefs.CLOCK, 0);
        clockView = null;
        if (clockMode != 2) {
            clockView = new TextView(c);
            clockView.setTextColor(0xFFFFFFFF);
            clockView.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
            clockView.setTextSize(clockMode == 0 ? 84 : 40);
            clockView.setIncludeFontPadding(false);
            clockView.setPadding(0, Cfg.dp(c, clockMode == 0 ? 18 : 6), 0, 0);
            addView(clockView);
        }
        dateView = Ui.text(c, "", 16, accent);
        dateView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        dateView.setPadding(Cfg.dp(c, 2), Cfg.dp(c, 4), 0, 0);
        addView(dateView);
        statusView = Ui.text(c, "", 13, 0xFF7C7C80);
        statusView.setPadding(Cfg.dp(c, 2), Cfg.dp(c, 4), 0, Cfg.dp(c, 18));
        addView(statusView);

        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(VERTICAL);
        sv.addView(body);
        addView(sv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        boolean tiles = Cfg.sp(c).getInt(ClarityPrefs.STYLE, 0) == 1;
        boolean icons = Cfg.bool(c, ClarityPrefs.ICONS, true);
        List<Entry> list = entries();
        hotspotLabel = null;
        if (tiles) {
            LinearLayout rowL = null;
            for (int i = 0; i < list.size(); i++) {
                if (i % 2 == 0) {
                    rowL = new LinearLayout(c);
                    body.addView(rowL, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                View t = tile(c, list.get(i), accent, icons);
                LayoutParams lp = new LayoutParams(0, Cfg.dp(c, 96), 1f);
                lp.setMargins(Cfg.dp(c, 4), Cfg.dp(c, 4), Cfg.dp(c, 4), Cfg.dp(c, 4));
                rowL.addView(t, lp);
            }
        } else {
            for (Entry e : list) {
                body.addView(listRow(c, e, accent, icons));
            }
        }

        LinearLayout bottom = new LinearLayout(c);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, Cfg.dp(c, 10), 0, 0);
        TextView exit = Ui.text(c, "Exit Clarity", 16, accent == 0xFFFFFFFF ? 0xFF000000 : 0xFFFFFFFF);
        exit.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        exit.setGravity(Gravity.CENTER);
        exit.setBackground(Ui.rounded(accent, Cfg.dp(c, 26)));
        exit.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                host.exitClarity();
            }
        });
        bottom.addView(exit, new LayoutParams(0, Cfg.dp(c, 52), 1f));
        Sf.SymView gear = new Sf.SymView(c, "gearshape.fill", 0xFF8E8E93).fill(0.5f);
        gear.setBackground(Ui.rounded(0xFF1C1C1E, Cfg.dp(c, 26)));
        gear.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                host.openSettings();
            }
        });
        LayoutParams gp = new LayoutParams(Cfg.dp(c, 52), Cfg.dp(c, 52));
        gp.leftMargin = Cfg.dp(c, 10);
        bottom.addView(gear, gp);
        addView(bottom);
        refresh();
    }

    private View listRow(Context c, final Entry e, int accent, boolean icons) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Cfg.dp(c, 13), 0, Cfg.dp(c, 13));
        r.setBackground(Ui.pressed(0x00000000, 0xFF1C1C1E));
        if (icons) {
            r.addView(badge(c, e, accent, 38), new LayoutParams(Cfg.dp(c, 38), Cfg.dp(c, 38)));
        }
        TextView t = Ui.text(c, e.label, 26, 0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        t.setPadding(icons ? Cfg.dp(c, 16) : 0, 0, 0, 0);
        if (e.hotspot) {
            hotspotLabel = t;
        }
        r.addView(t);
        r.setOnClickListener(clicker(e));
        if (e.hotspot) {
            r.setOnLongClickListener(new OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    host.launch(ClarityController.tetherSettingsIntent(), true);
                    return true;
                }
            });
        }
        return r;
    }

    private View tile(Context c, Entry e, int accent, boolean icons) {
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(VERTICAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(Cfg.dp(c, 14), 0, Cfg.dp(c, 8), 0);
        t.setBackground(Ui.rounded(0xFF1C1C1E, Cfg.dp(c, 20)));
        if (icons) {
            t.addView(badge(c, e, accent, 32), new LayoutParams(Cfg.dp(c, 32), Cfg.dp(c, 32)));
        }
        TextView l = Ui.text(c, e.label, 17, 0xFFFFFFFF);
        l.setSingleLine(true);
        l.setPadding(0, Cfg.dp(c, icons ? 8 : 0), 0, 0);
        if (e.hotspot) {
            hotspotLabel = l;
        }
        t.addView(l);
        t.setOnClickListener(clicker(e));
        return t;
    }

    private View badge(Context c, Entry e, int accent, int dp) {
        if (e.symbol != null) {
            Sf.SymView s = new Sf.SymView(c, e.symbol, accent == 0xFFFFFFFF ? 0xFF000000 : 0xFFFFFFFF).fill(0.58f);
            s.setBackground(Ui.rounded(accent, Cfg.dp(c, dp / 3)));
            return s;
        }
        final String letter = e.label.length() == 0 ? "?" : e.label.substring(0, 1).toUpperCase(Locale.getDefault());
        final int fg = accent == 0xFFFFFFFF ? 0xFF000000 : 0xFFFFFFFF;
        View v = new View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override protected void onDraw(Canvas cv) {
                p.setColor(fg);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(getWidth() * 0.5f);
                p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                cv.drawText(letter, getWidth() / 2f, getHeight() / 2f + getWidth() * 0.18f, p);
            }
        };
        v.setBackground(Ui.rounded(accent == 0xFFFFFFFF ? 0xFFFFFFFF : accent, Cfg.dp(c, dp / 3)));
        return v;
    }

    private OnClickListener clicker(final Entry e) {
        return new OnClickListener() {
            @Override public void onClick(View v) {
                if (e.action != null) {
                    e.action.run();
                } else {
                    host.launch(e.intent, e.net);
                }
            }
        };
    }

    /** Re-reads clock, battery, firewall and hotspot state, and rebuilds if a Clarity option changed. */
    void refresh() {
        Context c = getContext();
        if (!sig.equals(ClarityPrefs.signature(c))) {
            build();
            return;
        }
        Date now = new Date();
        if (clockView != null) {
            clockView.setText(new SimpleDateFormat(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm", Locale.getDefault()).format(now));
        }
        dateView.setText(new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now));
        StringBuilder sb = new StringBuilder();
        Intent b = c.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (level >= 0 && scale > 0) {
                sb.append("Battery ").append(level * 100 / scale).append("%");
            }
        }
        if (ClarityFirewallVpnService.isRunning()) {
            sb.append("  •  Network blocked");
        } else if (ClarityFirewallVpnService.isPaused()) {
            sb.append("  •  Network open");
        }
        statusView.setText(sb.toString());
        if (hotspotLabel != null) {
            hotspotLabel.setText(ClarityController.isHotspotEnabled(c) ? "Hotspot on" : "Hotspot");
        }
    }

    private void toggleHotspot() {
        Context c = getContext();
        boolean want = !ClarityController.isHotspotEnabled(c);
        if (ClarityController.setHotspot(c, want)) {
            Ui.toast(c, want ? "Hotspot starting" : "Hotspot off");
            postDelayed(new Runnable() {
                @Override public void run() {
                    refresh();
                }
            }, 1500);
        } else {
            host.launch(ClarityController.tetherSettingsIntent(), true);
        }
    }

    private Intent clockIntent() {
        Context c = getContext();
        HomeStore.Entry e = Sys.resolve(c, new Intent(AlarmClock.ACTION_SHOW_ALARMS));
        if (e != null) {
            return e.intent;
        }
        return new Intent(c, ClockActivity.class);
    }

    static void safeLaunch(Context c, Intent i) {
        if (i == null) {
            Ui.toast(c, "No app available for that");
            return;
        }
        try {
            Intent copy = new Intent(i);
            boolean own = copy.getComponent() != null && copy.getComponent().getPackageName().equals(c.getPackageName());
            if (!own || !(c instanceof android.app.Activity)) {
                copy.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            c.startActivity(copy);
        } catch (ActivityNotFoundException e) {
            Ui.toast(c, "No app available for that");
        } catch (SecurityException e) {
            Ui.toast(c, "System locked");
        }
    }
}
