package com.lumen.launcher;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.provider.Settings;

/**
 * Reads the phone's own "show battery percentage" switch. Vivo / Funtouch OS keeps it in the system settings table,
 * but the key name differs between ROM versions, so the known names are tried first and then the table is scanned
 * once for a row that mentions both "batt" and "percent".
 */
final class BatteryPct {
    private BatteryPct() {}

    private static final String[] KNOWN = {
            "status_bar_show_battery_percent", "show_battery_percent", "battery_percentage", "battery_percentage_display",
            "battery_percent", "show_battery_percentage", "status_bar_battery_percent", "battery_percent_show",
            "vivo_show_battery_percent", "display_battery_percentage", "battery_percentage_switch"
    };

    private static String key;
    private static int keyTable = -1;   // 0 system, 1 secure
    private static boolean scanned;

    /** The setting name that was found, or "" when the phone does not expose one. */
    static String foundKey() {
        return key == null ? "" : key;
    }

    /** True or false from the phone's setting, or null when it cannot be found (callers then default to showing it). */
    static Boolean read(Context c) {
        try {
            ContentResolver cr = c.getContentResolver();
            if (key == null) {
                for (String k : KNOWN) {
                    if (Settings.System.getString(cr, k) != null) {
                        key = k;
                        keyTable = 0;
                        break;
                    }
                    if (Settings.Secure.getString(cr, k) != null) {
                        key = k;
                        keyTable = 1;
                        break;
                    }
                }
                if (key == null && !scanned) {
                    scanned = true;
                    scan(cr, Settings.System.CONTENT_URI, 0);
                    if (key == null) {
                        scan(cr, Settings.Secure.CONTENT_URI, 1);
                    }
                }
            }
            if (key == null) {
                return null;
            }
            String v = keyTable == 1 ? Settings.Secure.getString(cr, key) : Settings.System.getString(cr, key);
            if (v == null) {
                return null;
            }
            v = v.trim().toLowerCase(java.util.Locale.US);
            return !(v.equals("0") || v.equals("false") || v.equals("off") || v.length() == 0);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void scan(ContentResolver cr, android.net.Uri uri, int table) {
        Cursor cur = null;
        try {
            cur = cr.query(uri, new String[]{"name"}, null, null, null);
            while (cur != null && cur.moveToNext()) {
                String n = cur.getString(0);
                if (n == null) {
                    continue;
                }
                String l = n.toLowerCase(java.util.Locale.US);
                if (l.contains("batt") && (l.contains("percent") || l.contains("pct")) && !l.contains("low") && !l.contains("saver")
                        && !l.contains("trigger") && !l.contains("level") && !l.contains("warning")) {
                    key = n;
                    keyTable = table;
                    return;
                }
            }
        } catch (Throwable ignored) {
            // provider not readable
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
    }
}
