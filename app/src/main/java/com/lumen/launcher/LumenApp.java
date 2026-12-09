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
        Ui.refresh(this);
        DeepPurgeEngine.registerScreenOff(this);
        ScreenStateReceiver.register(this);
        PowerModes.register(this); dev/ios27-pass
        BundledWallpapers.applyDefaultOnce(this);
        KeyguardHolder.apply(this); main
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
