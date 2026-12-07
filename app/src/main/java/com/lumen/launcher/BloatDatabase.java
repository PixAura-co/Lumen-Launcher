package com.lumen.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Knows which system packages are worth disabling and, more importantly, which must never be touched.
 * Package names for Vivo/BBK Funtouch OS are best effort: the scan only ever shows packages that are
 * actually installed, vendor packages we do not recognise are listed unselected, and the protection
 * rules below are enforced in code (not just in the UI) by DeepPurgeEngine and SystemNeutralizerService.
 */
final class BloatDatabase {
    private BloatDatabase() {}

    static final int TIER_SAFE = 0;
    static final int TIER_CAUTION = 1;
    static final int TIER_VENDOR = 2;

    static final class Item {
        String pkg;
        String label;
        int tier;
        boolean enabled;
    }

    static final String[] VENDOR_PREFIXES = {"com.vivo.", "com.bbk.", "com.iqoo."};

    /** Exact names that are always protected. */
    private static final Set<String> NEVER_EXACT = new HashSet<String>(Arrays.asList(
            "android", "com.android.systemui", "com.android.settings", "com.android.phone",
            "com.android.server.telecom", "com.android.contacts", "com.android.mms", "com.android.dialer",
            "com.android.packageinstaller", "com.android.shell", "com.android.keychain", "com.android.bluetooth",
            "com.android.nfc", "com.android.deskclock", "com.android.inputdevices", "com.android.location.fused",
            "com.android.defcontainer", "com.android.vpndialogs", "com.android.certinstaller",
            "com.android.sharedstoragebackup", "com.android.backupconfirm", "com.android.proxyhandler",
            "com.android.captiveportallogin", "com.android.stk", "com.android.cellbroadcastreceiver",
            "com.google.android.gms", "com.google.android.gsf", "com.google.android.gsf.login",
            "com.google.android.packageinstaller", "com.google.android.setupwizard", "com.google.android.webview",
            "com.android.webview", "com.android.chrome"));

    /** Any package containing one of these fragments is protected (telephony, radios, input, providers...). */
    private static final String[] NEVER_SUBSTR = {
            "provider", "framework", "telephony", "telecom", ".phone", "systemui", "settings", "inputmethod",
            "keyboard", "bluetooth", "wifi", "vpn", "nfc", ".mms", ".sms", "contacts", "dialer", "launcher",
            "deskclock", "alarm", "setupwizard", "keychain", "packageinstaller", "location", "cellbroadcast",
            "stk", "simcard", "sim.", ".vivo.sim", "services"};

    private static final String[] SAFE_BUILTIN = {
            "com.google.android.youtube", "com.google.android.videos", "com.google.android.music",
            "com.google.android.apps.magazines", "com.google.android.apps.books", "com.google.android.apps.plus",
            "com.google.android.talk", "com.google.android.apps.docs", "com.google.android.keep",
            "com.google.android.street", "com.google.android.apps.genie.geniewidget",
            "com.android.email", "com.android.exchange", "com.android.soundrecorder", "com.android.noisefield",
            "com.android.magicsmoke", "com.android.galaxy4", "com.android.phasebeam",
            "com.android.dreams.basic", "com.android.dreams.phototable", "com.android.wallpaper.holospiral",
            "com.android.videoeditor",
            "com.bbk.appstore", "com.vivo.game", "com.vivo.gamecenter", "com.vivo.easyshare",
            "com.vivo.weather", "com.vivo.upslide"};

    private static final String[] CAUTION_BUILTIN = {
            "com.google.android.apps.maps", "com.google.android.gm", "com.google.android.googlequicksearchbox",
            "com.google.android.apps.photos", "com.android.calendar", "com.android.browser",
            "com.android.gallery3d", "com.android.musicfx", "com.android.calculator2",
            "com.bbk.theme", "com.bbk.cloud", "com.bbk.account", "com.vivo.browser", "com.vivo.email",
            "com.vivo.doubletimezoneclock", "com.iqoo.secure", "com.iqoo.powersaving", "com.vivo.pushservice"};

    private static Set<String> onlineSafe = new HashSet<String>();
    private static Set<String> onlineCaution = new HashSet<String>();
    private static Set<String> onlineNever = new HashSet<String>();
    private static boolean onlineLoaded = false;

    static File onlineFile(Context c) {
        return new File(c.getFilesDir(), "bloat_online.json");
    }

    /** Validates and parses an online definition. Throws when it is not a usable bloat list. */
    static void parseOnline(String json, Set<String> safe, Set<String> caution, Set<String> never) throws Exception {
        JSONObject o = new JSONObject(json);
        if (!o.has("safe") && !o.has("caution") && !o.has("never")) {
            throw new IllegalArgumentException("JSON has none of: safe, caution, never");
        }
        fill(o.optJSONArray("safe"), safe);
        fill(o.optJSONArray("caution"), caution);
        fill(o.optJSONArray("never"), never);
    }

    private static void fill(JSONArray a, Set<String> out) {
        if (a == null) {
            return;
        }
        for (int i = 0; i < a.length(); i++) {
            String s = a.optString(i, "").trim();
            if (s.matches("[A-Za-z0-9_.]{3,200}")) {
                out.add(s);
            }
        }
    }

    static synchronized void reloadOnline(Context c) {
        Set<String> s = new HashSet<String>();
        Set<String> ca = new HashSet<String>();
        Set<String> n = new HashSet<String>();
        File f = onlineFile(c);
        if (f.isFile() && f.length() < 512 * 1024) {
            try {
                InputStream in = new FileInputStream(f);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int r;
                while ((r = in.read(buf)) > 0) {
                    bo.write(buf, 0, r);
                }
                in.close();
                parseOnline(bo.toString("UTF-8"), s, ca, n);
            } catch (Exception ignored) {
                // a bad cache file just means no online additions
            }
        }
        onlineSafe = s;
        onlineCaution = ca;
        onlineNever = n;
        onlineLoaded = true;
    }

    private static synchronized void ensureOnline(Context c) {
        if (!onlineLoaded) {
            reloadOnline(c);
        }
    }

    /** Packages that are protected because of what the phone is currently using. */
    static Set<String> dynamicProtected(Context c) {
        Set<String> s = new HashSet<String>();
        PackageManager pm = c.getPackageManager();
        s.add(c.getPackageName());
        s.addAll(Cfg.set(c, Cfg.PURGE_KEEP));

        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        addAllHandlers(pm, home, s);
        addResolved(pm, new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")), s);
        addResolved(pm, new Intent(Intent.ACTION_DIAL), s);
        addResolved(pm, new Intent(AlarmClock.ACTION_SHOW_ALARMS), s);
        addResolved(pm, Sys.category(Intent.CATEGORY_APP_MESSAGING), s);
        try {
            String sms = android.provider.Telephony.Sms.getDefaultSmsPackage(c);
            if (sms != null) {
                s.add(sms);
            }
        } catch (Throwable ignored) {
            // not available on every ROM
        }
        try {
            String ime = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            ComponentName cn = ime == null ? null : ComponentName.unflattenFromString(ime);
            if (cn != null) {
                s.add(cn.getPackageName());
            }
            InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            List<InputMethodInfo> enabled = imm.getEnabledInputMethodList();
            if (enabled != null) {
                for (InputMethodInfo i : enabled) {
                    s.add(i.getPackageName());
                }
            }
        } catch (Throwable ignored) {
            // keyboard stays protected through the substring rules anyway
        }
        try {
            String acc = Settings.Secure.getString(c.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (acc != null) {
                for (String part : acc.split(":")) {
                    ComponentName cn = ComponentName.unflattenFromString(part);
                    if (cn != null) {
                        s.add(cn.getPackageName());
                    }
                }
            }
        } catch (Throwable ignored) {
            // optional
        }
        return s;
    }

    private static void addResolved(PackageManager pm, Intent i, Set<String> out) {
        ResolveInfo ri = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        if (ri != null && ri.activityInfo != null && !"android".equals(ri.activityInfo.packageName)) {
            out.add(ri.activityInfo.packageName);
        }
        addAllHandlers(pm, i, out);
    }

    private static void addAllHandlers(PackageManager pm, Intent i, Set<String> out) {
        List<ResolveInfo> l = pm.queryIntentActivities(i, 0);
        if (l != null) {
            for (ResolveInfo ri : l) {
                if (ri.activityInfo != null) {
                    out.add(ri.activityInfo.packageName);
                }
            }
        }
    }

    static boolean isProtected(Context c, Set<String> dynamic, String pkg) {
        if (dynamic.contains(pkg) || NEVER_EXACT.contains(pkg)) {
            return true;
        }
        ensureOnline(c);
        if (onlineNever.contains(pkg)) {
            return true;
        }
        for (String frag : NEVER_SUBSTR) {
            if (pkg.contains(frag)) {
                return true;
            }
        }
        return false;
    }

    static boolean isVendor(String pkg) {
        for (String p : VENDOR_PREFIXES) {
            if (pkg.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    /** Installed system packages that look like bloat, safest first. Protected packages never appear. */
    static List<Item> scan(Context c) {
        ensureOnline(c);
        Set<String> safe = new HashSet<String>(Arrays.asList(SAFE_BUILTIN));
        safe.addAll(onlineSafe);
        Set<String> caution = new HashSet<String>(Arrays.asList(CAUTION_BUILTIN));
        caution.addAll(onlineCaution);
        Set<String> dyn = dynamicProtected(c);
        PackageManager pm = c.getPackageManager();
        List<Item> out = new ArrayList<Item>();
        List<ApplicationInfo> all = pm.getInstalledApplications(0);
        for (ApplicationInfo ai : all) {
            if ((ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0) {
                continue;
            }
            if (isProtected(c, dyn, ai.packageName)) {
                // Safe-listed Google/Vivo apps contain protected fragments rarely; protection always wins.
                continue;
            }
            int tier;
            if (safe.contains(ai.packageName)) {
                tier = TIER_SAFE;
            } else if (caution.contains(ai.packageName)) {
                tier = TIER_CAUTION;
            } else if (isVendor(ai.packageName)) {
                tier = TIER_VENDOR;
            } else {
                continue;
            }
            Item it = new Item();
            it.pkg = ai.packageName;
            it.tier = tier;
            it.enabled = ai.enabled;
            CharSequence l = ai.loadLabel(pm);
            it.label = l == null ? ai.packageName : l.toString();
            out.add(it);
        }
        Collections.sort(out, new Comparator<Item>() {
            @Override public int compare(Item a, Item b) {
                if (a.tier != b.tier) {
                    return a.tier - b.tier;
                }
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    static boolean isKitKatOrOlder() {
        return Build.VERSION.SDK_INT <= 19;
    }
}
