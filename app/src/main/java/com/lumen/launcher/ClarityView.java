package com.lumen.launcher;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.provider.AlarmClock;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Date;
import java.util.List;

/**
 * Pitch-black, text-only shell: six rows, no icons, no animation, no images. Everything it shows is a plain
 * TextView on #000000, which keeps the GPU idle and (on OLED) the panel dark.
 */
final class ClarityView extends LinearLayout {

    interface Host {
        void exitClarity();

        void openSettings();

        /** Launches an intent; needsNet pauses the API 19 all-or-nothing firewall first. */
        void launch(Intent intent, boolean needsNet);
    }

    private final Host host;
    private final TextView status;
    private final TextView hotspotRow;
    private final int white = 0xFFFFFFFF;

    ClarityView(Context c, Host h) {
        super(c);
        host = h;
        setOrientation(VERTICAL);
        setBackgroundColor(0xFF000000);
        setFitsSystemWindows(true);
        int pad = Cfg.dp(c, 28);
        setPadding(pad, Cfg.dp(c, 20), pad, Cfg.dp(c, 20));

        status = Ui.text(c, "", 14, 0xFF777777);
        addView(status);

        View spacer = new View(c);
        addView(spacer, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        addView(row(c, "Phone", new OnClickListener() {
            @Override public void onClick(View v) {
                host.launch(new Intent(Intent.ACTION_DIAL), false);
            }
        }));
        addView(row(c, "Messages", new OnClickListener() {
            @Override public void onClick(View v) {
                host.launch(resolveOrNull(Sys.category(Intent.CATEGORY_APP_MESSAGING)), false);
            }
        }));
        addView(row(c, "Internet", new OnClickListener() {
            @Override public void onClick(View v) {
                host.launch(resolveOrNull(Sys.category(Intent.CATEGORY_APP_BROWSER)), true);
            }
        }));
        hotspotRow = row(c, "Hotspot & Tethering", new OnClickListener() {
            @Override public void onClick(View v) {
                toggleHotspot();
            }
        });
        hotspotRow.setOnLongClickListener(new OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                host.launch(ClarityController.tetherSettingsIntent(), true);
                return true;
            }
        });
        addView(hotspotRow);
        addView(row(c, "Clock / Alarms", new OnClickListener() {
            @Override public void onClick(View v) {
                host.launch(clockIntent(), false);
            }
        }));

        LinearLayout last = new LinearLayout(c);
        last.setOrientation(HORIZONTAL);
        last.setGravity(Gravity.CENTER_VERTICAL);
        TextView exit = row(c, "Exit Clarity", new OnClickListener() {
            @Override public void onClick(View v) {
                host.exitClarity();
            }
        });
        last.addView(exit, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView set = Ui.text(c, "Settings", 15, 0xFF888888);
        set.setPadding(Cfg.dp(c, 12), Cfg.dp(c, 18), 0, Cfg.dp(c, 18));
        set.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                host.openSettings();
            }
        });
        last.addView(set);
        addView(last);

        refresh();
    }

    private TextView row(Context c, String label, OnClickListener l) {
        TextView t = Ui.text(c, label, 30, white);
        t.setTypeface(Typeface.DEFAULT);
        t.setPadding(0, Cfg.dp(c, 16), 0, Cfg.dp(c, 16));
        t.setBackground(Ui.pressed(0x00000000, 0xFF1A1A1A));
        t.setOnClickListener(l);
        return t;
    }

    /** Re-reads clock, battery, firewall and hotspot state. Cheap enough to call every minute. */
    void refresh() {
        Context c = getContext();
        StringBuilder sb = new StringBuilder();
        sb.append(DateFormat.getTimeFormat(c).format(new Date()));
        Intent b = c.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (level >= 0 && scale > 0) {
                sb.append("  ·  ").append(level * 100 / scale).append("%");
            }
        }
        if (ClarityFirewallVpnService.isRunning()) {
            sb.append("  ·  network blocked");
        } else if (ClarityFirewallVpnService.isPaused()) {
            sb.append("  ·  network open");
        }
        status.setText(sb.toString());
        hotspotRow.setText(ClarityController.isHotspotEnabled(c) ? "Hotspot & Tethering  ON" : "Hotspot & Tethering");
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
            // The ROM refused the hidden call (Android 6+ or a Funtouch restriction): open the stock screen.
            host.launch(ClarityController.tetherSettingsIntent(), true);
        }
    }

    private Intent resolveOrNull(Intent probe) {
        HomeStore.Entry e = Sys.resolve(getContext(), probe);
        return e == null ? null : e.intent;
    }

    private Intent clockIntent() {
        Context c = getContext();
        HomeStore.Entry e = Sys.resolve(c, new Intent(AlarmClock.ACTION_SHOW_ALARMS));
        if (e != null) {
            return e.intent;
        }
        // Fallback: any launcher app whose name contains "clock".
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> all = pm.queryIntentActivities(main, 0);
        for (ResolveInfo ri : all) {
            String l = String.valueOf(ri.loadLabel(pm)).toLowerCase();
            if (l.contains("clock") || l.contains("alarm") || l.contains("时钟") || l.contains("闹钟")) {
                return HomeStore.launcherIntent(new android.content.ComponentName(
                        ri.activityInfo.packageName, ri.activityInfo.name));
            }
        }
        return null;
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
