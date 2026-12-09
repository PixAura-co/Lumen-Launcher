package com.lumen.launcher;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/**
 * Keeps the phone's own status bar hidden on every Lumen screen. The flag is set when a screen is created,
 * started, resumed and regains focus, and again a moment after anything makes the bar slide back in
 * (a pulled-down shade, a heads-up notification, an immersive-mode exit).
 */
final class SysBars implements Application.ActivityLifecycleCallbacks {
    private static final int FLAGS = View.SYSTEM_UI_FLAG_FULLSCREEN
            | (android.os.Build.VERSION.SDK_INT >= 19 ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
    private final Handler h = new Handler(Looper.getMainLooper());

    static void install(Application a) {
        a.registerActivityLifecycleCallbacks(new SysBars());
    }

    private static boolean wanted(Activity a) {
        return Cfg.bool(a, Cfg.STATUS_BAR, false);
    }

    private void hide(final Activity a) {
        if (!wanted(a)) {
            return;
        }
        try {
            Window w = a.getWindow();
            w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            final View v = w.getDecorView();
            v.setSystemUiVisibility(FLAGS);
            v.setOnSystemUiVisibilityChangeListener(new View.OnSystemUiVisibilityChangeListener() {
                @Override public void onSystemUiVisibilityChange(int vis) {
                    if ((vis & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
                        h.postDelayed(new Runnable() {
                            @Override public void run() {
                                v.setSystemUiVisibility(FLAGS);
                            }
                        }, 120);
                    }
                }
            });
        } catch (Throwable ignored) {
            // cosmetic only
        }
    }

    @Override public void onActivityCreated(Activity a, Bundle b) { hide(a); }
    @Override public void onActivityStarted(Activity a) { hide(a); }
    @Override public void onActivityResumed(final Activity a) {
        hide(a);
        h.postDelayed(new Runnable() {
            @Override public void run() {
                hide(a);
            }
        }, 350);
        try {
            a.getWindow().getDecorView().getViewTreeObserver().addOnWindowFocusChangeListener(
                    new android.view.ViewTreeObserver.OnWindowFocusChangeListener() {
                        @Override public void onWindowFocusChanged(boolean focus) {
                            if (focus) {
                                hide(a);
                            }
                        }
                    });
        } catch (Throwable ignored) {
            // not attached yet
        }
    }
    @Override public void onActivityPaused(Activity a) { }
    @Override public void onActivityStopped(Activity a) { }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
    @Override public void onActivityDestroyed(Activity a) { }
}
