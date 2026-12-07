package com.lumen.launcher;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.FileReader;

/**
 * Fast Charge, Battery Saver and Super Battery Saver. Everything here uses only what a normal app is allowed to
 * do: kill background processes, turn sync and radios off, lower brightness and screen timeout, and hold the
 * null-route firewall. Each mode remembers the settings it changed and puts them back when it is switched off.
 */
final class PowerModes {
    private PowerModes() {}

    static final String SAVER = "pm_saver";
    static final String SAVER_AT = "pm_saver_at";
    static final String SAVER_AUTO = "pm_saver_auto";
    static final String SAVER_BY_AUTO = "pm_saver_by_auto";
    static final String SAVER_BLUR = "pm_saver_blur";
    static final String SUPER = "pm_super";
    static final String FAST_AUTO = "pm_fast_auto";
    static final String FAST_ON = "pm_fast_on";
    static final String FAST_SCREEN = "pm_fast_screen";
    private static final String OLD_BRIGHT = "pm_old_bright";
    private static final String OLD_BRIGHT_MODE = "pm_old_bright_mode";
    private static final String OLD_TIMEOUT = "pm_old_timeout";
    private static final String OLD_SYNC = "pm_old_sync";
    private static final String OLD_PURGE = "pm_old_purge";

    private static boolean registered;

    static boolean saverActive(Context c) {
        return Cfg.bool(c, SAVER, false) || Cfg.bool(c, SUPER, false);
    }

    static synchronized void register(final Context app) {
        if (registered) {
            return;
        }
        registered = true;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        app.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String a = i.getAction();
                if (Intent.ACTION_POWER_CONNECTED.equals(a)) {
                    if (Cfg.bool(c, FAST_AUTO, false)) {
                        startFast(c);
                    }
                } else if (Intent.ACTION_POWER_DISCONNECTED.equals(a)) {
                    if (Cfg.bool(c, FAST_ON, false)) {
                        stopFast(c);
                    }
                } else if (Intent.ACTION_BATTERY_CHANGED.equals(a)) {
                    onBattery(c, i);
                }
            }
        }, f);
    }

    static int percent(Intent b) {
        int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return level < 0 ? 0 : Math.round(level * 100f / scale);
    }

    static boolean plugged(Intent b) {
        return b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private static void onBattery(Context c, Intent b) {
        int pct = percent(b);
        boolean plugged = plugged(b);
        boolean saver = Cfg.bool(c, SAVER, false);
        if (Cfg.bool(c, SAVER_AUTO, false) && !plugged && !saver && pct <= Cfg.sp(c).getInt(SAVER_AT, 20)) {
            setSaver(c, true);
            Cfg.putBool(c, SAVER_BY_AUTO, true);
        } else if (saver && plugged && Cfg.bool(c, SAVER_BY_AUTO, false)) {
            Cfg.putBool(c, SAVER_BY_AUTO, false);
            setSaver(c, false);
        }
    }

    // ---------------------------------------------------------------- hardware helpers

    private static void saveBrightness(Context c) {
        if (Cfg.sp(c).contains(OLD_BRIGHT)) {
            return;
        }
        try {
            ContentResolver cr = c.getContentResolver();
            Cfg.sp(c).edit()
                    .putInt(OLD_BRIGHT, Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128))
                    .putInt(OLD_BRIGHT_MODE, Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0))
                    .putInt(OLD_TIMEOUT, Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, 60000))
                    .apply();
        } catch (Throwable ignored) {
            // leave unchanged
        }
    }

    static void setBrightness(Context c, int value, int timeoutMs) {
        saveBrightness(c);
        try {
            ContentResolver cr = c.getContentResolver();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, Math.max(1, Math.min(255, value)));
            if (timeoutMs > 0) {
                Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, timeoutMs);
            }
        } catch (Throwable ignored) {
            // WRITE_SETTINGS not granted on this ROM
        }
    }

    private static void restoreBrightness(Context c) {
        if (!Cfg.sp(c).contains(OLD_BRIGHT)) {
            return;
        }
        try {
            ContentResolver cr = c.getContentResolver();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, Cfg.sp(c).getInt(OLD_BRIGHT, 128));
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Cfg.sp(c).getInt(OLD_BRIGHT_MODE, 0));
            Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, Cfg.sp(c).getInt(OLD_TIMEOUT, 60000));
        } catch (Throwable ignored) {
            // nothing to restore
        }
        Cfg.sp(c).edit().remove(OLD_BRIGHT).remove(OLD_BRIGHT_MODE).remove(OLD_TIMEOUT).apply();
    }

    private static void syncOff(Context c) {
        if (!Cfg.sp(c).contains(OLD_SYNC)) {
            Cfg.putBool(c, OLD_SYNC, ContentResolver.getMasterSyncAutomatically());
        }
        ContentResolver.setMasterSyncAutomatically(false);
    }

    private static void syncRestore(Context c) {
        if (Cfg.sp(c).contains(OLD_SYNC)) {
            ContentResolver.setMasterSyncAutomatically(Cfg.bool(c, OLD_SYNC, true));
            Cfg.sp(c).edit().remove(OLD_SYNC).apply();
        }
    }

    // ---------------------------------------------------------------- modes

    static void setSaver(Context c, boolean on) {
        Cfg.putBool(c, SAVER, on);
        Blur.invalidate();
        if (on) {
            setBrightness(c, 45, 15000);
            syncOff(c);
            if (!Cfg.sp(c).contains(OLD_PURGE)) {
                Cfg.putBool(c, OLD_PURGE, Cfg.bool(c, Cfg.PURGE_SCREEN_OFF, false));
            }
            Cfg.putBool(c, Cfg.PURGE_SCREEN_OFF, true);
            DeepPurgeEngine.purgeAsync(c, null);
        } else if (!Cfg.bool(c, SUPER, false) && !Cfg.bool(c, FAST_ON, false)) {
            restoreBrightness(c);
            syncRestore(c);
            if (Cfg.sp(c).contains(OLD_PURGE)) {
                Cfg.putBool(c, Cfg.PURGE_SCREEN_OFF, Cfg.bool(c, OLD_PURGE, false));
                Cfg.sp(c).edit().remove(OLD_PURGE).apply();
            }
        }
    }

    static void startFast(Context c) {
        Cfg.putBool(c, FAST_ON, true);
        setBrightness(c, 10, 15000);
        syncOff(c);
        DeepPurgeEngine.purgeAsync(c, null);
        if (ClarityFirewallVpnService.consentIntent(c) == null && Cfg.bool(c, Cfg.FW_ENABLED, false)) {
            ClarityFirewallVpnService.start(c);
        }
        if (Cfg.bool(c, FAST_SCREEN, true)) {
            Intent i = new Intent(c, ChargingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                c.startActivity(i);
            } catch (Throwable ignored) {
                // cannot start from background on this ROM
            }
        }
    }

    static void stopFast(Context c) {
        Cfg.putBool(c, FAST_ON, false);
        if (!Cfg.bool(c, SAVER, false) && !Cfg.bool(c, SUPER, false)) {
            restoreBrightness(c);
            syncRestore(c);
        }
        if (!Cfg.bool(c, SUPER, false) && !ClarityController.isOn(c)) {
            ClarityFirewallVpnService.stop(c);
        }
    }

    /** Activity-bound parts (Clarity shell) need an Activity, so Super Saver is switched from the Battery screen. */
    static String setSuper(android.app.Activity a, boolean on) {
        Context c = a.getApplicationContext();
        Cfg.putBool(c, SUPER, on);
        Blur.invalidate();
        if (on) {
            setBrightness(c, 20, 10000);
            syncOff(c);
            String r = ClarityController.isOn(c) ? "" : ClarityController.enter(a);
            DeepPurgeEngine.purgeAsync(c, null);
            if (SystemNeutralizerService.isEnabled(c)) {
                SystemNeutralizerService.enqueue(c, Hibernate.targets(c), SystemNeutralizerService.MODE_FORCE_STOP);
            }
            if (ClarityFirewallVpnService.consentIntent(c) == null && Cfg.bool(c, Cfg.FW_ENABLED, false)) {
                ClarityFirewallVpnService.start(c);
            }
            return r;
        }
        if (ClarityController.isOn(c)) {
            ClarityController.exit(a);
        }
        if (!Cfg.bool(c, SAVER, false) && !Cfg.bool(c, FAST_ON, false)) {
            restoreBrightness(c);
            syncRestore(c);
        }
        return "";
    }

    // ---------------------------------------------------------------- charging telemetry

    /** Charge current in mA from the kernel (many Vivo/MTK builds expose it), or -1 if unreadable. */
    static int currentMa() {
        String[] paths = {"/sys/class/power_supply/battery/current_now", "/sys/class/power_supply/battery/batt_current",
                "/sys/class/power_supply/battery/BatteryAverageCurrent"};
        for (String p : paths) {
            try {
                BufferedReader r = new BufferedReader(new FileReader(p));
                try {
                    String s = r.readLine();
                    if (s != null) {
                        long v = Math.abs(Long.parseLong(s.trim()));
                        if (v > 10000) {
                            v /= 1000;
                        }
                        if (v > 0) {
                            return (int) v;
                        }
                    }
                } finally {
                    r.close();
                }
            } catch (Throwable ignored) {
                // try next path
            }
        }
        return -1;
    }
}
