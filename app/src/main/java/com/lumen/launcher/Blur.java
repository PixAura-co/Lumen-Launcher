package com.lumen.launcher;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/**
 * Integer stack blur (Gaussian approximation). The wallpaper is shrunk first (about 1/8 size), blurred once and
 * cached, so frosted glass costs nothing per frame: panels just draw a window of the cached bitmap.
 */
final class Blur {
    private Blur() {}

    private static Bitmap cached;
    private static int cachedRadius = -1;
    private static long cachedStamp;

    static Bitmap stack(Bitmap src, int radius) {
        Bitmap bmp = src.copy(Bitmap.Config.ARGB_8888, true);
        if (radius < 1) {
            return bmp;
        }
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int[] pix = new int[w * h];
        bmp.getPixels(pix, 0, w, 0, 0, w, h);

        int wm = w - 1;
        int hm = h - 1;
        int wh = w * h;
        int div = radius + radius + 1;
        int[] r = new int[wh];
        int[] g = new int[wh];
        int[] b = new int[wh];
        int rsum, gsum, bsum, x, y, i, p, yp, yi, yw;
        int[] vmin = new int[Math.max(w, h)];
        int divsum = (div + 1) >> 1;
        divsum *= divsum;
        int[] dv = new int[256 * divsum];
        for (i = 0; i < 256 * divsum; i++) {
            dv[i] = i / divsum;
        }
        yw = 0;
        yi = 0;
        int[][] stack = new int[div][3];
        int stackpointer, stackstart;
        int[] sir;
        int rbs;
        int r1 = radius + 1;
        int routsum, goutsum, boutsum, rinsum, ginsum, binsum;

        for (y = 0; y < h; y++) {
            rinsum = ginsum = binsum = routsum = goutsum = boutsum = rsum = gsum = bsum = 0;
            for (i = -radius; i <= radius; i++) {
                p = pix[yi + Math.min(wm, Math.max(i, 0))];
                sir = stack[i + radius];
                sir[0] = (p & 0xff0000) >> 16;
                sir[1] = (p & 0x00ff00) >> 8;
                sir[2] = p & 0x0000ff;
                rbs = r1 - Math.abs(i);
                rsum += sir[0] * rbs;
                gsum += sir[1] * rbs;
                bsum += sir[2] * rbs;
                if (i > 0) {
                    rinsum += sir[0];
                    ginsum += sir[1];
                    binsum += sir[2];
                } else {
                    routsum += sir[0];
                    goutsum += sir[1];
                    boutsum += sir[2];
                }
            }
            stackpointer = radius;
            for (x = 0; x < w; x++) {
                r[yi] = dv[rsum];
                g[yi] = dv[gsum];
                b[yi] = dv[bsum];
                rsum -= routsum;
                gsum -= goutsum;
                bsum -= boutsum;
                stackstart = stackpointer - radius + div;
                sir = stack[stackstart % div];
                routsum -= sir[0];
                goutsum -= sir[1];
                boutsum -= sir[2];
                if (y == 0) {
                    vmin[x] = Math.min(x + radius + 1, wm);
                }
                p = pix[yw + vmin[x]];
                sir[0] = (p & 0xff0000) >> 16;
                sir[1] = (p & 0x00ff00) >> 8;
                sir[2] = p & 0x0000ff;
                rinsum += sir[0];
                ginsum += sir[1];
                binsum += sir[2];
                rsum += rinsum;
                gsum += ginsum;
                bsum += binsum;
                stackpointer = (stackpointer + 1) % div;
                sir = stack[stackpointer % div];
                routsum += sir[0];
                goutsum += sir[1];
                boutsum += sir[2];
                rinsum -= sir[0];
                ginsum -= sir[1];
                binsum -= sir[2];
                yi++;
            }
            yw += w;
        }
        for (x = 0; x < w; x++) {
            rinsum = ginsum = binsum = routsum = goutsum = boutsum = rsum = gsum = bsum = 0;
            yp = -radius * w;
            for (i = -radius; i <= radius; i++) {
                yi = Math.max(0, yp) + x;
                sir = stack[i + radius];
                sir[0] = r[yi];
                sir[1] = g[yi];
                sir[2] = b[yi];
                rbs = r1 - Math.abs(i);
                rsum += r[yi] * rbs;
                gsum += g[yi] * rbs;
                bsum += b[yi] * rbs;
                if (i > 0) {
                    rinsum += sir[0];
                    ginsum += sir[1];
                    binsum += sir[2];
                } else {
                    routsum += sir[0];
                    goutsum += sir[1];
                    boutsum += sir[2];
                }
                if (i < hm) {
                    yp += w;
                }
            }
            yi = x;
            stackpointer = radius;
            for (y = 0; y < h; y++) {
                pix[yi] = 0xff000000 | (dv[rsum] << 16) | (dv[gsum] << 8) | dv[bsum];
                rsum -= routsum;
                gsum -= goutsum;
                bsum -= boutsum;
                stackstart = stackpointer - radius + div;
                sir = stack[stackstart % div];
                routsum -= sir[0];
                goutsum -= sir[1];
                boutsum -= sir[2];
                if (x == 0) {
                    vmin[y] = Math.min(y + r1, hm) * w;
                }
                p = x + vmin[y];
                sir[0] = r[p];
                sir[1] = g[p];
                sir[2] = b[p];
                rinsum += sir[0];
                ginsum += sir[1];
                binsum += sir[2];
                rsum += rinsum;
                gsum += ginsum;
                bsum += binsum;
                stackpointer = (stackpointer + 1) % div;
                sir = stack[stackpointer];
                routsum += sir[0];
                goutsum += sir[1];
                boutsum += sir[2];
                rinsum -= sir[0];
                ginsum -= sir[1];
                binsum -= sir[2];
                yi += w;
            }
        }
        bmp.setPixels(pix, 0, w, 0, 0, w, h);
        return bmp;
    }

    /**
     * The blurred wallpaper at screen proportions, about 1/8 size. Cached until the blur strength changes or
     * invalidate() is called. Returns null if the wallpaper can't be read (then glass falls back to a flat tint).
     */
    private static Bitmap backdrop;
    private static long backdropAt;

    /** Snapshot of the screen just left (the home screen), blurred, so panels frost the real content behind them. */
    static synchronized void capture(Context c, android.view.View v) {
        if (v.getWidth() == 0 || v.getHeight() == 0) {
            return;
        }
        Point s = Insets.screen(c);
        int tw = Math.max(24, s.x / 8);
        int th = Math.max(40, s.y / 8);
        Bitmap small = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(small);
        cv.scale(tw / (float) v.getWidth(), th / (float) v.getHeight());
        v.draw(cv);
        cv.setMatrix(null);
        cv.drawColor(Color.argb(Cfg.sp(c).getInt(Cfg.WALLPAPER_DIM, 25) * 255 / 100, 0, 0, 0));
        backdrop = stack(small, strength(c));
        backdropAt = android.os.SystemClock.elapsedRealtime();
    }

    static synchronized Bitmap wallpaper(Context c) {
        if (backdrop != null && android.os.SystemClock.elapsedRealtime() - backdropAt < 6000) {
            return backdrop;
        }
        int radius = strength(c);
        if (cached != null && cachedRadius == radius) {
            return cached;
        }
        try {
            Drawable d = WallpaperManager.getInstance(c).getDrawable();
            if (!(d instanceof BitmapDrawable) || ((BitmapDrawable) d).getBitmap() == null) {
                return null;
            }
            Bitmap wp = ((BitmapDrawable) d).getBitmap();
            Point s = Insets.screen(c);
            int tw = Math.max(24, s.x / 8);
            int th = Math.max(40, s.y / 8);
            // centre-crop the wallpaper to the screen's aspect ratio
            float ar = (float) s.x / s.y;
            int cw = wp.getWidth();
            int ch = Math.round(cw / ar);
            if (ch > wp.getHeight()) {
                ch = wp.getHeight();
                cw = Math.round(ch * ar);
            }
            Bitmap small = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(small);
            android.graphics.Rect srcR = new android.graphics.Rect((wp.getWidth() - cw) / 2, (wp.getHeight() - ch) / 2,
                    (wp.getWidth() + cw) / 2, (wp.getHeight() + ch) / 2);
            cv.drawBitmap(wp, srcR, new android.graphics.Rect(0, 0, tw, th), new Paint(Paint.FILTER_BITMAP_FLAG));
            // wallpaper dim (user setting) is baked in so glass stays readable on bright photos
            int dim = Cfg.sp(c).getInt(Cfg.WALLPAPER_DIM, 25);
            cv.drawColor(Color.argb(dim * 255 / 100, 0, 0, 0));
            cached = stack(small, radius);
            cachedRadius = radius;
            return cached;
        } catch (Throwable t) {
            return null;
        }
    }

    static synchronized void invalidate() {
        cached = null;
        cachedRadius = -1;
    }

    /** Blur radius at 1/8 scale; the Settings slider is 0..100 and maps to 2..14. */
    static int strength(Context c) {
        int v = PowerModes.saverActive(c) ? 0 : Cfg.sp(c).getInt(Cfg.BLUR, 55);
        return 6 + Math.round(v * 14f / 100f);
    }
}
