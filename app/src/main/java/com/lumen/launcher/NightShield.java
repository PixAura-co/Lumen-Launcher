package com.lumen.launcher;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.util.Calendar;

/**
 * "Force dark" for every app, as far as a non-root app can go. Android has no way to re-theme other apps, so
 * Night Shield draws one touch-through overlay over the whole screen that darkens bright apps below the
 * panel's minimum brightness and can add a warm amber tint. It can be always on or scheduled
 * (default 19:00 to 06:00); the schedule is checked once a minute while the screen is on.
 */
final class NightShield {
    private NightShield() {}

    static final String MODE = "ns_mode";
    static final String LEVEL = "ns_level";
    static final String WARM = "ns_warm";
    static final String START = "ns_start";
    static final String END = "ns_end";

    static final int MODE_OFF = 0;
    static final int MODE_ALWAYS = 1;
    static final int MODE_SCHEDULED = 2;

    static final String[] LEVEL_NAMES = {"Light (25%)", "Medium (45%)", "Strong (65%)", "Extreme (80%)"};
    private static final int[] ALPHA = {0x40, 0x73, 0xA6, 0xCC};

    static int mode(Context c) {
        return Cfg.sp(c).getInt(MODE, MODE_OFF);
    }

    static int level(Context c) {
        return Math.max(0, Math.min(3, Cfg.sp(c).getInt(LEVEL, 1)));
    }

    static int startHour(Context c) {
        return Cfg.sp(c).getInt(START, 19);
    }

    static int endHour(Context c) {
        return Cfg.sp(c).getInt(END, 6);
    }

    static boolean canDraw(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    static Intent permissionIntent(Context c) {
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    static boolean inWindow(Context c) {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int s = startHour(c);
        int e = endHour(c);
        return s == e ? true : (s < e ? (h >= s && h < e) : (h >= s || h < e));
    }

    static boolean shouldBeOn(Context c) {
        int m = mode(c);
        return m == MODE_ALWAYS || (m == MODE_SCHEDULED && inWindow(c));
    }

    static int overlayColor(Context c) {
        int a = ALPHA[level(c)];
        return Cfg.bool(c, WARM, false) ? Color.argb(a, 48, 14, 0) : Color.argb(a, 0, 0, 0);
    }

    /** Starts, updates or stops the overlay to match the current settings and time. Cheap; call freely. */
    static void evaluate(Context c) {
        Context app = c.getApplicationContext();
        Intent i = new Intent(app, NightShieldService.class);
        if (shouldBeOn(app) && canDraw(app)) {
            i.setAction(NightShieldService.ACTION_APPLY);
            app.startService(i);
        } else if (NightShieldService.isShowing()) {
            i.setAction(NightShieldService.ACTION_STOP);
            app.startService(i);
        }
    }
}
