package com.lumen.launcher;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Point;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

/**
 * Measures the real screen at runtime instead of assuming sizes. fitsSystemWindows is unreliable on Funtouch,
 * so every screen asks for the actual status-bar and navigation-bar heights and pads itself explicitly.
 */
final class Insets {
    private Insets() {}

    static int statusBar(Context c) {
        Resources r = c.getResources();
        int id = r.getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? r.getDimensionPixelSize(id) : Cfg.dp(c, 24);
    }

    /** Height of the software navigation bar, or 0 on phones with physical/capacitive keys. */
    static int navBar(Context c) {
        if (Build.VERSION.SDK_INT >= 17) {
            try {
                WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
                Display d = wm.getDefaultDisplay();
                DisplayMetrics real = new DisplayMetrics();
                DisplayMetrics usable = new DisplayMetrics();
                d.getRealMetrics(real);
                d.getMetrics(usable);
                int diff = real.heightPixels - usable.heightPixels;
                return Math.max(0, diff);
            } catch (Throwable ignored) {
                // fall through
            }
        }
        return 0;
    }

    static Point screen(Context c) {
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        return new Point(m.widthPixels, m.heightPixels);
    }

    /** Pads a view so content clears the (translucent) status bar and nav bar plus some breathing room. */
    static void pad(View v, Context c, boolean top, boolean bottom, int extraBottomDp) {
        v.setPadding(v.getPaddingLeft(), top ? statusBar(c) : v.getPaddingTop(), v.getPaddingRight(),
                bottom ? navBar(c) + Cfg.dp(c, extraBottomDp) : v.getPaddingBottom());
    }
}
