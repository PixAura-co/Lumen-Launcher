package com.lumen.launcher;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Picks the vendor background apps (com.vivo.*, com.bbk.*) that are safe to hibernate with the Neutralizer. */
final class Hibernate {
    private Hibernate() {}

    static List<String> targets(Context c) {
        Set<String> dyn = BloatDatabase.dynamicProtected(c);
        List<String> out = new ArrayList<String>();
        PackageManager pm = c.getPackageManager();
        for (PackageInfo pi : pm.getInstalledPackages(0)) {
            String n = pi.packageName;
            if ((n.startsWith("com.vivo.") || n.startsWith("com.bbk.")) && pi.applicationInfo != null
                    && pi.applicationInfo.enabled && !BloatDatabase.isProtected(c, dyn, n)) {
                out.add(n);
            }
        }
        return out;
    }
}
