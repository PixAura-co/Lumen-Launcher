package com.lumen.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Shared preference keys and tiny helpers. */
final class Cfg {
    private Cfg() {}

    static final String FILE = "lumen_prefs";

    static final String IOS = "ios_mode";
    static final String SHOW_WALLPAPER = "show_wallpaper";
    static final String ACCENT = "accent";
    static final String ICON_PACK = "icon_pack";

    static final String CLARITY = "clarity_on";
    static final String FW_ENABLED = "fw_enabled";
    static final String FW_ALLOW = "fw_allow";

    static final String PURGE_SCREEN_OFF = "purge_screen_off";
    static final String PURGE_KEEP = "purge_keep";

    static final String HOME_ITEMS = "home_items";
    static final String DOCK_ITEMS = "dock_items";
    static final String SEEDED = "seeded_v1";

    static final String GAMES = "game_packages";
    static final String BLUR = "blur_strength";
    static final String THEME = "theme_mode";            // 0 dark, 1 light, 2 auto by clock
    static final String DRAWER_STYLE = "drawer_style";   // 0 pages, 1 vertical grid, 2 vertical list
    static final String ALPHA_INDEX = "alpha_index";
    static final String GRID_COLS = "grid_cols";
    static final String GRID_ROWS = "grid_rows";
    static final String ICON_SCALE = "icon_scale";       // percent
    static final String UNIFIED_ICONS = "unified_icons";
    static final String WALLPAPER_DIM = "wallpaper_dim";
    static final String ICON_SIZE = "icon_size";
    static final String SHOW_LABELS = "show_labels";
    static final String HIDDEN_APPS = "hidden_apps";
    static final String REMOVED_APPS = "removed_apps";
    static final String WIZARD_DONE = "wizard_done";
    static final String STATUS_BAR = "ios_statusbar";
    static final String QUICK_BALL = "quick_ball";
    static final String NOTIF_SOLID = "notif_solid";    // true (default): opaque notification cards, false: translucent glass
    static final String BATT_PCT = "batt_pct_mode";      // 0 follow the phone, 1 always show, 2 hide

    static final String DISABLED_BY_US = "disabled_by_us";

    static final String URL_BLOAT = "url_bloat";
    static final String URL_THEMES = "url_themes";
    static final String URL_ICONPACK = "url_iconpack";
    static final String URL_WALLPAPER = "url_wallpaper";
    static final String URL_CATALOG = "url_catalog";
    static final String URL_OTA = "url_ota";

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static boolean bool(Context c, String k, boolean def) {
        return sp(c).getBoolean(k, def);
    }

    static void putBool(Context c, String k, boolean v) {
        sp(c).edit().putBoolean(k, v).apply();
    }

    static String str(Context c, String k, String def) {
        return sp(c).getString(k, def);
    }

    static void putStr(Context c, String k, String v) {
        sp(c).edit().putString(k, v).apply();
    }

    /** Returns a private copy; SharedPreferences string sets must never be mutated in place. */
    static Set<String> set(Context c, String k) {
        Set<String> s = sp(c).getStringSet(k, null);
        return s == null ? new HashSet<String>() : new HashSet<String>(s);
    }

    static void putSet(Context c, String k, Set<String> v) {
        sp(c).edit().putStringSet(k, new HashSet<String>(v)).apply();
    }

    static final String UI_MODE = "ui_mode";            // 0 classic stock, 1 iOS, 2 Android 17

    /** 0 classic, 1 iOS, 2 Android 17. Falls back to the old ios_mode flag. */
    static int mode(Context c) {
        SharedPreferences p = sp(c);
        if (p.contains(UI_MODE)) return p.getInt(UI_MODE, 0);
        return p.getBoolean(IOS, false) ? 1 : 0;
    }

    static void setMode(Context c, int m) {
        sp(c).edit().putInt(UI_MODE, m).putBoolean(IOS, m == 1).apply();
    }

    /** True only for the iOS look, so every existing check keeps meaning "iOS". */
    static boolean ios(Context c) {
        return mode(c) == 1;
    }

    static boolean a17(Context c) {
        return mode(c) == 2;
    }

    static boolean clarity(Context c) {
        return bool(c, CLARITY, false);
    }

    static int accent(Context c) {
        return sp(c).getInt(ACCENT, 0xFF33B5E5);
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
