package com.lumen.launcher;

import android.content.Context;
import android.content.pm.PackageInfo;

/** The running build number (the CI run number that produced this APK). */
final class BuildInfo {
    private BuildInfo() {}

    static int number(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return p.versionCode > 100 ? p.versionCode - 100 : p.versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** "Lumen OS build 64". */
    static String label(Context c) {
        return "Lumen OS build " + number(c);
    }
}
