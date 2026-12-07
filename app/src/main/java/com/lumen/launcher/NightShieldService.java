package com.lumen.launcher;

import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.view.View;
import android.view.WindowManager;

/** Owns the touch-through dimming overlay. Idle cost is zero: it is just one static view. */
public class NightShieldService extends Service {

    static final String ACTION_APPLY = "com.lumen.launcher.NS_APPLY";
    static final String ACTION_STOP = "com.lumen.launcher.NS_STOP";

    private static volatile boolean showing;

    private View overlay;

    static boolean isShowing() {
        return showing;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? ACTION_APPLY : intent.getAction();
        if (ACTION_STOP.equals(a)) {
            remove();
            stopSelf();
            return START_NOT_STICKY;
        }
        apply();
        return START_STICKY;
    }

    private void apply() {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        int color = NightShield.overlayColor(this);
        try {
            if (overlay == null) {
                overlay = new View(this);
                overlay.setBackgroundColor(color);
                int type = Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY;
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        PixelFormat.TRANSLUCENT);
                wm.addView(overlay, lp);
            } else {
                overlay.setBackgroundColor(color);
            }
            showing = true;
        } catch (Throwable t) {
            // Overlay permission missing or refused by the ROM: stay off rather than crash.
            overlay = null;
            showing = false;
            stopSelf();
        }
    }

    private void remove() {
        if (overlay != null) {
            try {
                ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(overlay);
            } catch (Throwable ignored) {
                // already gone
            }
            overlay = null;
        }
        showing = false;
    }

    @Override
    public void onDestroy() {
        remove();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
