package com.lumen.launcher;

import android.content.Context;
import android.content.Intent;

/** Starts or stops the system-UI overlay service (status bar, gesture navigation, Quick Ball) to match settings. */
final class Overlays {
    private Overlays() {}

    static final String GESTURES = "gesture_nav";

    static boolean wanted(Context c) {
        return Cfg.bool(c, Cfg.STATUS_BAR, false) || Cfg.bool(c, GESTURES, false) || Cfg.bool(c, Cfg.QUICK_BALL, false);
    }

    static void evaluate(Context c) {
        Context app = c.getApplicationContext();
        Intent i = new Intent(app, SystemUiOverlayService.class);
        if (wanted(app) && NightShield.canDraw(app)) {
            i.setAction(SystemUiOverlayService.ACTION_APPLY);
            app.startService(i);
        } else if (SystemUiOverlayService.isRunning()) {
            i.setAction(SystemUiOverlayService.ACTION_STOP);
            app.startService(i);
        }
    }
}
