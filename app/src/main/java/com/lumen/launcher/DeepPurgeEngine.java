package com.lumen.launcher;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Multi-layer, non-root reaper.
 *   1. killBackgroundProcesses() for every non-essential package that has a process or a service running.
 *   2. Reflection into the hidden ActivityManager.forceStopPackage() (needs FORCE_STOP_PACKAGES, a signature
 *      permission, so it works only on system-privileged installs and is skipped after the first denial).
 *   3. Reflection into the hidden ActivityManager.removeTask() for recents (REMOVE_TASKS, same rule).
 * Everything that a phone needs to stay usable is protected by BloatDatabase.isProtected().
 */
final class DeepPurgeEngine {
    private DeepPurgeEngine() {}

    static final class Result {
        int candidates;
        int killed;
        int forceStopped;
        int tasksRemoved;
        boolean forceStopDenied;
        boolean removeTaskDenied;
        final List<String> packages = new ArrayList<String>();

        String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append("Purged ").append(killed).append(" of ").append(candidates).append(" background apps");
            if (forceStopped > 0) {
                sb.append(", force-stopped ").append(forceStopped);
            }
            if (tasksRemoved > 0) {
                sb.append(", cleared ").append(tasksRemoved).append(" recents");
            }
            if (forceStopDenied) {
                sb.append(" (force-stop needs system privileges; used background kill)");
            }
            return sb.toString();
        }
    }

    private static boolean screenOffRegistered = false;

    static Set<String> candidates(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        Set<String> dyn = BloatDatabase.dynamicProtected(c);
        Set<String> out = new HashSet<String>();

        List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
        if (procs != null) {
            for (ActivityManager.RunningAppProcessInfo p : procs) {
                if (p.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                        || p.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) {
                    continue;
                }
                if (p.pkgList != null) {
                    for (String pkg : p.pkgList) {
                        out.add(pkg);
                    }
                }
            }
        }
        List<ActivityManager.RunningServiceInfo> services = am.getRunningServices(Integer.MAX_VALUE);
        if (services != null) {
            for (ActivityManager.RunningServiceInfo s : services) {
                if (s.service != null) {
                    out.add(s.service.getPackageName());
                }
            }
        }
        Set<String> result = new HashSet<String>();
        for (String pkg : out) {
            if (!BloatDatabase.isProtected(c, dyn, pkg)) {
                result.add(pkg);
            }
        }
        return result;
    }

    /** Runs the whole reaper. Call from a worker thread. */
    static Result purge(Context c) {
        Result r = new Result();
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        Set<String> dyn = BloatDatabase.dynamicProtected(c);
        Set<String> targets = candidates(c);
        r.candidates = targets.size();

        Method force = null;
        try {
            force = ActivityManager.class.getMethod("forceStopPackage", String.class);
        } catch (Throwable ignored) {
            r.forceStopDenied = true;
        }
        for (String pkg : targets) {
            try {
                am.killBackgroundProcesses(pkg);
                r.killed++;
                r.packages.add(pkg);
            } catch (Throwable ignored) {
                // keep going
            }
            if (force != null && !r.forceStopDenied) {
                try {
                    force.invoke(am, pkg);
                    r.forceStopped++;
                } catch (Throwable t) {
                    // SecurityException arrives wrapped in InvocationTargetException; stop retrying.
                    r.forceStopDenied = true;
                }
            }
        }

        try {
            Method remove = ActivityManager.class.getMethod("removeTask", int.class, int.class);
            List<ActivityManager.RecentTaskInfo> recents = am.getRecentTasks(40, ActivityManager.RECENT_IGNORE_UNAVAILABLE);
            if (recents != null) {
                for (ActivityManager.RecentTaskInfo t : recents) {
                    if (r.removeTaskDenied) {
                        break;
                    }
                    if (t.baseIntent == null || t.baseIntent.getComponent() == null) {
                        continue;
                    }
                    String pkg = t.baseIntent.getComponent().getPackageName();
                    if (BloatDatabase.isProtected(c, dyn, pkg)) {
                        continue;
                    }
                    try {
                        Object ok = remove.invoke(am, t.persistentId, 0);
                        if (Boolean.TRUE.equals(ok)) {
                            r.tasksRemoved++;
                        }
                    } catch (Throwable denied) {
                        r.removeTaskDenied = true;
                    }
                }
            }
        } catch (Throwable ignored) {
            r.removeTaskDenied = true;
        }
        return r;
    }

    /** Runs a purge off the main thread and reports the one-line summary on the callback thread. */
    static void purgeAsync(final Context c, final Ui.StringCallback done) {
        final Context app = c.getApplicationContext();
        SystemUiOverlayService.flash("Deep Purge...", 6000);
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                try {
                    msg = purge(app).summary();
                    SystemUiOverlayService.flash("Purge done", 2500);
                } catch (Throwable t) {
                    msg = "Deep Purge failed: " + t.getClass().getSimpleName();
                }
                if (done != null) {
                    done.on(msg);
                }
            }
        }, "lumen-purge").start();
    }

    /** ACTION_SCREEN_OFF cannot be declared in the manifest, so the Application registers this once. */
    static synchronized void registerScreenOff(Context app) {
        if (screenOffRegistered) {
            return;
        }
        screenOffRegistered = true;
        final Context ctx = app.getApplicationContext();
        ctx.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (Cfg.bool(ctx, Cfg.PURGE_SCREEN_OFF, true)) {
                    purgeAsync(ctx, null);
                }
            }
        }, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    /** Names of running third-party apps, for the manual force-stop picker. */
    static List<String> runningUserPackages(Context c) {
        PackageManager pm = c.getPackageManager();
        List<String> out = new ArrayList<String>();
        for (String pkg : candidates(c)) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                    out.add(pkg);
                }
            } catch (PackageManager.NameNotFoundException ignored) {
                // skip
            }
        }
        return out;
    }
}
