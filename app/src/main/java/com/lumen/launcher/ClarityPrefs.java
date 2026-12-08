package com.lumen.launcher;

import android.content.Context;

/** Everything about Clarity Mode that the user can change. */
final class ClarityPrefs {
    private ClarityPrefs() {}

    static final String STYLE = "cl_style";       // 0 list, 1 tiles
    static final String ACCENT = "cl_accent";
    static final String ICONS = "cl_icons";
    static final String CLOCK = "cl_clock";       // 0 large, 1 small, 2 hidden
    static final String BG = "cl_bg";             // 0 black, 1 graphite
    static final String APPS = "cl_apps";         // set of "pkg/class"
    static final String NET = "cl_net_apps";
    static final String B_PHONE = "cl_b_phone";
    static final String B_MSG = "cl_b_msg";
    static final String B_NET = "cl_b_net";
    static final String B_HOT = "cl_b_hot";
    static final String B_CLOCK = "cl_b_clock";
    static final String O_SYNC = "cl_o_sync";
    static final String O_BT = "cl_o_bt";
    static final String O_WIFI = "cl_o_wifi";
    static final String O_BRIGHT = "cl_o_bright";
    static final String O_MUTE = "cl_o_mute";
    static final String O_PURGE = "cl_o_purge";
    static final String LEVEL = "cl_level";       // screen brightness 1..100 percent

    static final String[] ACCENT_NAMES = {"White", "Blue", "Green", "Amber", "Rose", "Purple"};
    static final int[] ACCENTS = {0xFFFFFFFF, 0xFF0A84FF, 0xFF30D158, 0xFFFF9F0A, 0xFFFF375F, 0xFFBF5AF2};

    static int accent(Context c) {
        int i = Cfg.sp(c).getInt(ACCENT, 1);
        return ACCENTS[Math.max(0, Math.min(ACCENTS.length - 1, i))];
    }

    static int bg(Context c) {
        return Cfg.sp(c).getInt(BG, 0) == 1 ? 0xFF111114 : 0xFF000000;
    }

    static float level(Context c) {
        return Math.max(1, Math.min(100, Cfg.sp(c).getInt(LEVEL, 3))) / 100f;
    }

    /** One string that changes whenever a visible option changes, so the view knows when to rebuild. */
    static String signature(Context c) {
        android.content.SharedPreferences s = Cfg.sp(c);
        return s.getInt(STYLE, 0) + "|" + s.getInt(ACCENT, 1) + "|" + s.getBoolean(ICONS, true) + "|" + s.getInt(CLOCK, 0) + "|"
                + s.getInt(BG, 0) + "|" + Cfg.set(c, APPS) + "|" + s.getBoolean(B_PHONE, true) + s.getBoolean(B_MSG, true)
                + s.getBoolean(B_NET, true) + s.getBoolean(B_HOT, true) + s.getBoolean(B_CLOCK, true);
    }
}
