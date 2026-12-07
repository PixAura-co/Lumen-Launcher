package com.lumen.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Drives the stock App Info screen for each queued package, the same taps a person would make:
 * open Settings > App info, press Disable / Turn off / Freeze (or Force stop), then confirm with OK.
 * It only acts on the Settings screens it opened itself, only for packages that passed
 * BloatDatabase.isProtected(), and it gives up on a package after a timeout instead of looping.
 * Labels cover stock AOSP 4.4 and Funtouch OS (English and Simplified Chinese).
 */
public class SystemNeutralizerService extends AccessibilityService {

    static final int MODE_DISABLE = 0;
    static final int MODE_FORCE_STOP = 1;
    static final int MODE_ENABLE = 2;

    private static final String[] L_DISABLE = {"Disable", "Turn off", "Freeze", "Disable app", "停用", "禁用", "关闭", "冻结"};
    private static final String[] L_FORCE_STOP = {"Force stop", "强行停止", "强制停止", "结束运行"};
    private static final String[] L_ENABLE = {"Enable", "Turn on", "Unfreeze", "启用", "开启", "解冻"};
    private static final String[] L_CONFIRM = {"OK", "Disable app", "Yes", "确定", "确认", "是"};

    private static final int ST_IDLE = 0;
    private static final int ST_ACTION = 1;
    private static final int ST_CONFIRM = 2;
    private static final int ST_WAIT = 3;

    private static final long JOB_TIMEOUT_MS = 11000;
    private static final long CONFIRM_WAIT_MS = 2600;

    static final class Job {
        final String pkg;
        final int mode;

        Job(String pkg, int mode) {
            this.pkg = pkg;
            this.mode = mode;
        }
    }

    interface Listener {
        void onProgress(String message);
    }

    private static SystemNeutralizerService instance;
    private static final ArrayDeque<Job> QUEUE = new ArrayDeque<Job>();
    private static Listener listener;
    private static String lastSummary = "Idle";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int state = ST_IDLE;
    private Job current;
    private int done;
    private int skipped;
    private int failed;
    private boolean actionClicked;

    private final Runnable scan = new Runnable() {
        @Override public void run() {
            step();
        }
    };
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            finishCurrent("timeout");
        }
    };
    private final Runnable confirmTimeout = new Runnable() {
        @Override public void run() {
            // Some builds (Freeze / Turn off) act immediately with no dialog.
            finishCurrent(null);
        }
    };

    // ------------------------------------------------------------------ public API

    static void setListener(Listener l) {
        listener = l;
    }

    static String lastSummary() {
        return lastSummary;
    }

    /** Performs a global action (Back, Home, Recents) if the accessibility service is running. */
    static boolean globalAction(int action) {
        SystemNeutralizerService s = instance;
        return s != null && s.performGlobalAction(action);
    }

    static boolean isConnected() {
        return instance != null;
    }

    static boolean isEnabled(Context c) {
        try {
            if (Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) {
                return false;
            }
            String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (s == null) {
                return false;
            }
            ComponentName me = new ComponentName(c, SystemNeutralizerService.class);
            for (String part : s.split(":")) {
                if (part.equalsIgnoreCase(me.flattenToString()) || part.equalsIgnoreCase(me.flattenToShortString())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            // treated as not enabled
        }
        return false;
    }

    static Intent settingsIntent() {
        return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /**
     * Queues packages. Protected packages are dropped here, not just hidden in the UI. Returns how many were queued.
     * If the service is connected the batch starts at once; otherwise it starts when the service connects.
     */
    static int enqueue(Context c, Collection<String> pkgs, int mode) {
        Set<String> dyn = BloatDatabase.dynamicProtected(c);
        int n = 0;
        synchronized (QUEUE) {
            Set<String> queued = new HashSet<String>();
            for (Job j : QUEUE) {
                queued.add(j.pkg + "#" + j.mode);
            }
            for (String p : pkgs) {
                if (mode != MODE_ENABLE && BloatDatabase.isProtected(c, dyn, p)) {
                    continue;
                }
                if (queued.add(p + "#" + mode)) {
                    QUEUE.add(new Job(p, mode));
                    n++;
                }
            }
        }
        final SystemNeutralizerService s = instance;
        if (s != null && n > 0) {
            s.handler.post(new Runnable() {
                @Override public void run() {
                    s.kick();
                }
            });
        }
        return n;
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        kick();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        handler.removeCallbacksAndMessages(null);
        state = ST_IDLE;
        if (instance == this) {
            instance = null;
        }
        return super.onUnbind(intent);
    }

    @Override
    public void onInterrupt() {
        // nothing to release
    }

    // ------------------------------------------------------------------ state machine

    private void kick() {
        if (state == ST_IDLE) {
            boolean empty;
            synchronized (QUEUE) {
                empty = QUEUE.isEmpty();
            }
            if (!empty) {
                done = 0;
                skipped = 0;
                failed = 0;
                startNext();
            }
        }
    }

    private void startNext() {
        handler.removeCallbacks(scan);
        handler.removeCallbacks(watchdog);
        handler.removeCallbacks(confirmTimeout);
        Job j;
        int left;
        synchronized (QUEUE) {
            j = QUEUE.poll();
            left = QUEUE.size();
        }
        if (j == null) {
            state = ST_IDLE;
            current = null;
            lastSummary = "Finished: " + done + " done, " + skipped + " skipped, " + failed + " failed";
            report(lastSummary);
            returnToLauncher();
            return;
        }
        current = j;
        actionClicked = false;
        state = ST_ACTION;
        report("Processing " + label(j.pkg) + " (" + left + " left)");
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + j.pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(i);
            handler.postDelayed(watchdog, JOB_TIMEOUT_MS);
        } catch (Throwable t) {
            failed++;
            handler.post(new Runnable() {
                @Override public void run() {
                    startNext();
                }
            });
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (state == ST_IDLE || current == null || event == null) {
            return;
        }
        CharSequence pkg = event.getPackageName();
        if (pkg == null || !isSettingsPackage(pkg.toString())) {
            return;
        }
        handler.removeCallbacks(scan);
        handler.postDelayed(scan, 220);
    }

    private static boolean isSettingsPackage(String p) {
        if (p.contains("settings") || p.contains("packageinstaller")) {
            return true;
        }
        return BloatDatabase.isVendor(p);
    }

    private void step() {
        if (state == ST_IDLE || current == null) {
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return;
        }
        try {
            if (state == ST_ACTION) {
                stepAction(root);
            } else if (state == ST_CONFIRM) {
                stepConfirm(root);
            }
        } finally {
            root.recycle();
        }
    }

    private void stepAction(AccessibilityNodeInfo root) {
        int mode = current.mode;
        if (mode == MODE_ENABLE) {
            AccessibilityNodeInfo n = find(root, L_ENABLE, true);
            if (n != null) {
                clickAndAwait(n);
            } else if (find(root, L_DISABLE, false) != null || find(root, L_FORCE_STOP, false) != null) {
                markAlreadyDone("already enabled");
            }
            return;
        }
        if (mode == MODE_DISABLE) {
            if (find(root, L_ENABLE, false) != null && find(root, L_DISABLE, false) == null) {
                markAlreadyDone("already disabled");
                return;
            }
            AccessibilityNodeInfo n = find(root, L_DISABLE, true);
            if (n != null) {
                clickAndAwait(n);
                return;
            }
            // Core app: Disable is greyed out. Fall back to a plain force stop.
            AccessibilityNodeInfo fs = find(root, L_FORCE_STOP, true);
            if (fs != null) {
                clickAndAwait(fs);
                return;
            }
            if (find(root, L_DISABLE, false) != null || find(root, L_FORCE_STOP, false) != null) {
                markAlreadyDone("locked by system");
            }
            return;
        }
        AccessibilityNodeInfo fs = find(root, L_FORCE_STOP, true);
        if (fs != null) {
            clickAndAwait(fs);
        } else if (find(root, L_FORCE_STOP, false) != null) {
            markAlreadyDone("not running");
        }
    }

    private void stepConfirm(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo ok = find(root, L_CONFIRM, true);
        if (ok != null && performClick(ok)) {
            handler.removeCallbacks(confirmTimeout);
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    finishCurrent(null);
                }
            }, 650);
        }
    }

    private void clickAndAwait(AccessibilityNodeInfo node) {
        if (actionClicked) {
            return;
        }
        if (performClick(node)) {
            actionClicked = true;
            state = ST_CONFIRM;
            handler.postDelayed(confirmTimeout, CONFIRM_WAIT_MS);
        }
    }

    private void markAlreadyDone(String why) {
        skipped++;
        report(label(current.pkg) + ": " + why);
        advance();
    }

    private void finishCurrent(String problem) {
        if (current == null) {
            return;
        }
        if (problem != null) {
            failed++;
        } else if (verify(current)) {
            done++;
            if (current.mode == MODE_DISABLE) {
                Set<String> s = Cfg.set(this, Cfg.DISABLED_BY_US);
                s.add(current.pkg);
                Cfg.putSet(this, Cfg.DISABLED_BY_US, s);
            } else if (current.mode == MODE_ENABLE) {
                Set<String> s = Cfg.set(this, Cfg.DISABLED_BY_US);
                s.remove(current.pkg);
                Cfg.putSet(this, Cfg.DISABLED_BY_US, s);
            }
        } else {
            failed++;
        }
        advance();
    }

    /** Re-reads the package state so counts reflect what actually happened, not what we clicked. */
    private boolean verify(Job j) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(j.pkg, 0);
            if (j.mode == MODE_DISABLE) {
                return !ai.enabled || (ai.flags & ApplicationInfo.FLAG_STOPPED) != 0;
            }
            if (j.mode == MODE_ENABLE) {
                return ai.enabled;
            }
            return (ai.flags & ApplicationInfo.FLAG_STOPPED) != 0;
        } catch (Throwable t) {
            return true;
        }
    }

    private void advance() {
        handler.removeCallbacks(scan);
        handler.removeCallbacks(watchdog);
        handler.removeCallbacks(confirmTimeout);
        state = ST_WAIT;
        current = null;
        performGlobalAction(GLOBAL_ACTION_BACK);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                startNext();
            }
        }, 450);
    }

    private void returnToLauncher() {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        } catch (Throwable t) {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
    }

    // ------------------------------------------------------------------ node helpers

    /** First node whose text/description equals one of the labels; optionally requires it to be enabled. */
    private AccessibilityNodeInfo find(AccessibilityNodeInfo root, String[] labels, boolean mustBeEnabled) {
        int[] budget = {500};
        return search(root, labels, mustBeEnabled, budget);
    }

    private AccessibilityNodeInfo search(AccessibilityNodeInfo n, String[] labels, boolean mustBeEnabled, int[] budget) {
        if (n == null || budget[0]-- <= 0) {
            return null;
        }
        if (matches(n, labels) && (!mustBeEnabled || isActionable(n))) {
            return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo hit = search(n.getChild(i), labels, mustBeEnabled, budget);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private static boolean matches(AccessibilityNodeInfo n, String[] labels) {
        CharSequence t = n.getText();
        CharSequence d = n.getContentDescription();
        for (String l : labels) {
            if (t != null && l.equalsIgnoreCase(t.toString().trim())) {
                return true;
            }
            if (d != null && l.equalsIgnoreCase(d.toString().trim())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isActionable(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo p = n;
        while (p != null) {
            if (p.isClickable()) {
                return p.isEnabled();
            }
            p = p.getParent();
        }
        return n.isEnabled();
    }

    private static boolean performClick(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo p = n;
        while (p != null) {
            if (p.isClickable() && p.isEnabled()) {
                return p.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            p = p.getParent();
        }
        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private String label(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Throwable t) {
            return pkg;
        }
    }

    private void report(String msg) {
        final Listener l = listener;
        if (l != null) {
            l.onProgress(msg);
        }
        if (msg.startsWith("Finished")) {
            Ui.toastLong(this, "Neutralizer: " + msg);
        }
    }
}
