package com.lumen.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lets each Lumen built-in app (Phone, Messages, Files) be swapped for, or hide, the phone's own app. */
final class AppRouting {
    private AppRouting() {}

    static final String[] SLOTS = {"phone", "messages", "files"};

    static String title(String slot) {
        return "phone".equals(slot) ? "Phone" : "messages".equals(slot) ? "Messages" : "Files";
    }

    static String slotOf(String cls) {
        if (cls.endsWith("LumenPhoneActivity")) return "phone";
        if (cls.endsWith("LumenMessagesActivity")) return "messages";
        if (cls.endsWith("FileManagerActivity")) return "files";
        return null;
    }

    static final String[] MODE_NAMES = {"Lumen", "Phone's", "Both"};

    /** 0 = Lumen only (system twin hidden), 1 = the phone's own app, 2 = keep both. */
    static int mode(Context c, String slot) {
        if (useSystem(c, slot)) return 1;
        return hideSystem(c, slot) ? 0 : 2;
    }

    static void setMode(Context c, String slot, int m) {
        Cfg.putBool(c, "sys_" + slot, m == 1);
        Cfg.putBool(c, "hide_sys_" + slot, m == 0);
    }

    static boolean useSystem(Context c, String slot) {
        return Cfg.bool(c, "sys_" + slot, false);
    }

    static boolean hideSystem(Context c, String slot) {
        return Cfg.bool(c, "hide_sys_" + slot, false);
    }

    /** Launcher-style components of the phone's own app for this slot (never our own package). */
    static List<ComponentName> systemApps(Context c, String slot) {
        PackageManager pm = c.getPackageManager();
        List<ComponentName> out = new ArrayList<ComponentName>();
        List<ResolveInfo> l;
        if ("files".equals(slot)) {
            l = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        } else if ("phone".equals(slot)) {
            l = pm.queryIntentActivities(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:")), 0);
        } else {
            l = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING), 0);
        }
        for (ResolveInfo ri : l) {
            String p = ri.activityInfo.packageName;
            if (p.equals(c.getPackageName())) {
                continue;
            }
            if ("files".equals(slot)) {
                String k = (p + " " + ri.activityInfo.name).toLowerCase(Locale.US);
                if (!(k.contains("filemanager") || k.contains("documentsui") || k.contains("explorer") || k.contains("myfiles"))) {
                    continue;
                }
            }
            out.add(new ComponentName(p, ri.activityInfo.name));
        }
        return out;
    }

    /** The intent that opens the phone's own app for a Lumen built-in class, or null when there is none. */
    static Intent systemIntent(Context c, String cls) {
        String slot = slotOf(cls);
        if (slot == null || !useSystem(c, slot)) {
            return null;
        }
        List<ComponentName> l = systemApps(c, slot);
        if (l.isEmpty()) {
            return null;
        }
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        i.setComponent(l.get(0));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    /** Packages the drawer should hide because the person asked to hide the system twin of a Lumen app. */
    static Set<String> hiddenPackages(Context c) {
        Set<String> out = new HashSet<String>();
        for (String slot : SLOTS) {
            if (hideSystem(c, slot) && !useSystem(c, slot)) {
                for (ComponentName cn : systemApps(c, slot)) {
                    out.add(cn.getPackageName());
                }
            }
        }
        return out;
    }
}
