package com.lumen.launcher;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;
import android.view.WindowManager;

import java.lang.reflect.Method;

/**
 * Clarity Mode radio, sync and hardware throttling that works without root, Shizuku or Brevent.
 * The previous state of everything it changes is saved first and restored on exit.
 */
final class ClarityController {
    private ClarityController() {}

    private static final String SAVED = "cl_saved";
    private static final String P_SYNC = "cl_sync";
    private static final String P_BT = "cl_bt";
    private static final String P_WIFI = "cl_wifi";
    private static final String P_BRIGHT = "cl_bright";
    private static final String P_BRIGHT_MODE = "cl_bright_mode";
    private static final String P_VOL_MUSIC = "cl_vol_music";
    private static final String P_VOL_SYSTEM = "cl_vol_system";

    static boolean isOn(Context c) {
        return Cfg.clarity(c);
    }

    static boolean canWriteSettings(Context c) {
        if (Build.VERSION.SDK_INT >= 23) {
            return Settings.System.canWrite(c);
        }
        return true;
    }

    static Intent writeSettingsIntent(Context c) {
        Intent i = new Intent("android.settings.action.MANAGE_WRITE_SETTINGS");
        i.setData(android.net.Uri.parse("package:" + c.getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    /** Turns Clarity on and applies the throttles. Returns a short report of what could not be applied. */
    static String enter(Activity a) {
        Context c = a.getApplicationContext();
        SharedPreferences sp = Cfg.sp(c);
        StringBuilder skipped = new StringBuilder();

        WifiManager wm = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
        BluetoothAdapter bt = null;
        try {
            bt = BluetoothAdapter.getDefaultAdapter();
        } catch (Throwable ignored) {
            // no bluetooth on this device
        }
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        ContentResolver cr = c.getContentResolver();

        if (!sp.getBoolean(SAVED, false)) {
            SharedPreferences.Editor e = sp.edit();
            try {
                e.putBoolean(P_SYNC, ContentResolver.getMasterSyncAutomatically());
            } catch (Throwable ignored) {
                e.putBoolean(P_SYNC, true);
            }
            try {
                e.putBoolean(P_BT, bt != null && bt.isEnabled());
            } catch (Throwable ignored) {
                e.putBoolean(P_BT, false);
            }
            e.putBoolean(P_WIFI, wm != null && wm.isWifiEnabled());
            try {
                e.putInt(P_BRIGHT, Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS));
                e.putInt(P_BRIGHT_MODE, Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0));
            } catch (Throwable ignored) {
                e.putInt(P_BRIGHT, 128);
                e.putInt(P_BRIGHT_MODE, 0);
            }
            try {
                e.putInt(P_VOL_MUSIC, am.getStreamVolume(AudioManager.STREAM_MUSIC));
                e.putInt(P_VOL_SYSTEM, am.getStreamVolume(AudioManager.STREAM_SYSTEM));
            } catch (Throwable ignored) {
                e.putInt(P_VOL_MUSIC, -1);
                e.putInt(P_VOL_SYSTEM, -1);
            }
            e.putBoolean(SAVED, true);
            e.apply();
        }
        Cfg.putBool(c, Cfg.CLARITY, true);

        // Background sync off.
        try {
            if (Cfg.bool(c, ClarityPrefs.O_SYNC, true)) {
                ContentResolver.setMasterSyncAutomatically(false);
            }
        } catch (Throwable t) {
            skipped.append("sync ");
        }
        // Bluetooth off.
        try {
            if (Cfg.bool(c, ClarityPrefs.O_BT, true) && bt != null && bt.isEnabled()) {
                bt.disable();
            }
        } catch (Throwable t) {
            skipped.append("bluetooth ");
        }
        // Wi-Fi off unless the hotspot is running (the hotspot owns the Wi-Fi radio).
        try {
            if (Cfg.bool(c, ClarityPrefs.O_WIFI, true) && wm != null && wm.isWifiEnabled() && !isHotspotEnabled(c)) {
                wm.setWifiEnabled(false);
            }
        } catch (Throwable t) {
            skipped.append("wifi ");
        }
        // Brightness to minimum.
        if (!Cfg.bool(c, ClarityPrefs.O_BRIGHT, true)) {
            // user keeps their own brightness
        } else if (canWriteSettings(c)) {
            try {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, Math.max(1, Math.round(ClarityPrefs.level(c) * 255)));
            } catch (Throwable t) {
                skipped.append("brightness ");
            }
        } else {
            skipped.append("brightness(WRITE_SETTINGS) ");
        }
        // Mute media and UI sounds; ring, alarm and call streams stay untouched.
        try {
            if (Cfg.bool(c, ClarityPrefs.O_MUTE, true)) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
                am.setStreamVolume(AudioManager.STREAM_SYSTEM, 0, 0);
            }
        } catch (Throwable t) {
            skipped.append("volume ");
        }
        // Firewall.
        if (Cfg.bool(c, Cfg.FW_ENABLED, false)) {
            if (ClarityFirewallVpnService.consentIntent(c) == null) {
                ClarityFirewallVpnService.start(c);
            } else {
                skipped.append("firewall(VPN permission) ");
            }
        }
        applyWindow(a, true);
        if (Cfg.bool(c, ClarityPrefs.O_PURGE, true)) {
            DeepPurgeEngine.purgeAsync(c, null);
        }
        return skipped.toString().trim();
    }

    static void exit(Activity a) {
        Context c = a.getApplicationContext();
        SharedPreferences sp = Cfg.sp(c);
        Cfg.putBool(c, Cfg.CLARITY, false);
        ClarityFirewallVpnService.stop(c);
        applyWindow(a, false);
        if (!sp.getBoolean(SAVED, false)) {
            return;
        }
        try {
            ContentResolver.setMasterSyncAutomatically(sp.getBoolean(P_SYNC, true));
        } catch (Throwable ignored) {
            // permission missing
        }
        try {
            BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
            if (bt != null && sp.getBoolean(P_BT, false) && !bt.isEnabled()) {
                bt.enable();
            }
        } catch (Throwable ignored) {
            // permission missing
        }
        try {
            WifiManager wm = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
            if (wm != null && sp.getBoolean(P_WIFI, false) && !wm.isWifiEnabled() && !isHotspotEnabled(c)) {
                wm.setWifiEnabled(true);
            }
        } catch (Throwable ignored) {
            // permission missing
        }
        if (canWriteSettings(c)) {
            try {
                ContentResolver cr = c.getContentResolver();
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, sp.getInt(P_BRIGHT, 128));
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, sp.getInt(P_BRIGHT_MODE, 0));
            } catch (Throwable ignored) {
                // permission missing
            }
        }
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            int m = sp.getInt(P_VOL_MUSIC, -1);
            int s = sp.getInt(P_VOL_SYSTEM, -1);
            if (m >= 0) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, m, 0);
            }
            if (s >= 0) {
                am.setStreamVolume(AudioManager.STREAM_SYSTEM, s, 0);
            }
        } catch (Throwable ignored) {
            // do-not-disturb can refuse
        }
        sp.edit().putBoolean(SAVED, false).apply();
    }

    /**
     * Window-level part of the lockdown: dim this window below the system minimum (needs no permission) and
     * strip transitions. Real system-wide animation scales need WRITE_SECURE_SETTINGS, which a normal app
     * cannot hold, so only the launcher's own windows are affected.
     */
    static void applyWindow(Activity a, boolean on) {
        try {
            WindowManager.LayoutParams lp = a.getWindow().getAttributes();
            lp.screenBrightness = on ? ClarityPrefs.level(a) : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            a.getWindow().setAttributes(lp);
            a.getWindow().setWindowAnimations(0);
        } catch (Throwable ignored) {
            // cosmetic
        }
    }

    // ------------------------------------------------------------------ hotspot

    static boolean isHotspotEnabled(Context c) {
        try {
            WifiManager wm = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
            Method m = wm.getClass().getMethod("isWifiApEnabled");
            return Boolean.TRUE.equals(m.invoke(wm));
        } catch (Throwable t) {
            return false;
        }
    }

    /** One-tap portable hotspot via the hidden setWifiApEnabled(). Returns false when the ROM refuses it. */
    static boolean setHotspot(Context c, boolean enable) {
        try {
            WifiManager wm = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
            Method m = wm.getClass().getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class);
            Object r = m.invoke(wm, null, enable);
            return Boolean.TRUE.equals(r);
        } catch (Throwable t) {
            return false;
        }
    }

    static Intent tetherSettingsIntent() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(new ComponentName("com.android.settings", "com.android.settings.TetherSettings"));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    static Intent tetherSettingsAlt() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(new ComponentName("com.android.settings", "com.android.settings.Settings$TetherSettingsActivity"));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }
}
