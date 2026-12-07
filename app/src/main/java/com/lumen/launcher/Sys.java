package com.lumen.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.List;

/** Intent resolution helpers. */
final class Sys {
    private Sys() {}

    /**
     * Resolves a generic intent (dialer, browser, messaging...) to the concrete app that handles it
     * and returns an explicit launcher-style entry, or null when nothing handles it.
     */
    static HomeStore.Entry resolve(Context c, Intent probe) {
        PackageManager pm = c.getPackageManager();
        ResolveInfo ri = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY);
        // "android" is the system chooser: no default has been picked, so take the first real handler.
        if (ri == null || ri.activityInfo == null || "android".equals(ri.activityInfo.packageName)) {
            List<ResolveInfo> l = pm.queryIntentActivities(probe, 0);
            if (l == null || l.isEmpty()) {
                return null;
            }
            ri = l.get(0);
        }
        ComponentName cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
        return new HomeStore.Entry(String.valueOf(ri.loadLabel(pm)), HomeStore.launcherIntent(cn));
    }

    static Intent category(String cat) {
        return new Intent(Intent.ACTION_MAIN).addCategory(cat);
    }

    static boolean isPackageInstalled(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }
}
