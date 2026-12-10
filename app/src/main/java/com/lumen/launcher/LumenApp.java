package com.lumen.launcher;

import android.app.Application;

/** Registers the screen-off Deep Purge hook and the lock-screen receiver as soon as the process starts. */
public class LumenApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        CrashReporter.install(this);
        if (isCrashProcess()) {
            return;
        }
        FontManager.apply(this);
        Ui.refresh(this);
        DeepPurgeEngine.registerScreenOff(this);
        ScreenStateReceiver.register(this);
        PowerModes.register(this);
        KeyguardHolder.apply(this);
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) {
                hideBar(a);
            }
            @Override public void onActivityStarted(android.app.Activity a) { }
            @Override public void onActivityResumed(android.app.Activity a) {
                hideBar(a);
                if (!(a instanceof MainActivity) && !(a instanceof LockScreenActivity)) {
                    SystemUiOverlayService.own(Cfg.bool(a, Cfg.STATUS_BAR, false));
                }
            }
            @Override public void onActivityPaused(android.app.Activity a) {
                if (!(a instanceof MainActivity) && !(a instanceof LockScreenActivity)) {
                    SystemUiOverlayService.own(false);
                }
            }
            @Override public void onActivityStopped(android.app.Activity a) { }
            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityDestroyed(android.app.Activity a) { }
        });
    }

    /** Keeps the phone's own status bar hidden on every Lumen screen; re-hides it whenever the system brings it back. */
    static void hideBar(final android.app.Activity a) {
        try {
            if (!Cfg.bool(a, Cfg.STATUS_BAR, false)) {
                return;
            }
            a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
            final android.view.View dv = a.getWindow().getDecorView();
            final int flags = android.view.View.SYSTEM_UI_FLAG_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            dv.setSystemUiVisibility(flags);
            dv.setOnSystemUiVisibilityChangeListener(new android.view.View.OnSystemUiVisibilityChangeListener() {
                @Override public void onSystemUiVisibilityChange(int v) {
                    if ((v & android.view.View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
                        dv.postDelayed(new Runnable() {
                            @Override public void run() {
                                dv.setSystemUiVisibility(flags);
                            }
                        }, 120);
                    }
                }
            });
        } catch (Throwable ignored) {
            // best effort
        }
    }

    private boolean isCrashProcess() {
        try {
            int pid = android.os.Process.myPid();
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            for (android.app.ActivityManager.RunningAppProcessInfo i : am.getRunningAppProcesses()) {
                if (i.pid == pid) {
                    return i.processName.endsWith(":crash");
                }
            }
        } catch (Throwable ignored) {
            // assume main process
        }
        return false;
    }
}
