package com.lumen.launcher;

import android.content.Context;
import android.content.pm.PackageInfo;

/** The release version: 1, 2, 3 ... (CI run number minus 64). */
final class BuildInfo {
    private BuildInfo() {}

    static int number(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Math.max(1, p.versionCode - 164);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** "Lumen OS build 64". */
    static String label(Context c) {
        return "Lumen OS " + number(c);
    }
}
