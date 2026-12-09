package com.lumen.launcher;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.InputStream;

/** The wallpaper collection shipped inside the APK (assets/wallpapers). */
final class BundledWallpapers {
    private BundledWallpapers() {}

    static final String[] IDS = {"dune", "midnight", "orb", "beam", "fold", "circles"};
    static final String[] NAMES = {"Dune", "Midnight", "Orb", "Light Beam", "Fold", "Circles"};
    static final String DEFAULT_DONE = "default_wallpaper_v1";

    static Bitmap decode(Context c, String id, int reqW) {
        InputStream in = null;
        try {
            in = c.getAssets().open("wallpapers/" + id + ".jpg");
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            int s = 1;
            while (o.outWidth / (s * 2) >= reqW) {
                s *= 2;
            }
            in = c.getAssets().open("wallpapers/" + id + ".jpg");
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeStream(in, null, o2);
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                    // closed
                }
            }
        }
    }

    static boolean apply(Context c, String id) {
        try {
            Bitmap b = decode(c, id, 720);
            if (b == null) {
                return false;
            }
            WallpaperManager.getInstance(c).setBitmap(b);
            Blur.invalidate();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** First run only: the Dune wallpaper becomes the default so the lock screen matches the design. */
    static void applyDefaultOnce(final Context c) {
        final Context app = c.getApplicationContext();
        if (Cfg.bool(app, DEFAULT_DONE, false)) {
            return;
        }
        Cfg.putBool(app, DEFAULT_DONE, true);
        new Thread(new Runnable() {
            @Override public void run() {
                apply(app, IDS[0]);
            }
        }).start();
    }
}
