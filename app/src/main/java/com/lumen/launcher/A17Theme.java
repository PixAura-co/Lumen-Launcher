package com.lumen.launcher;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/**
 * Material 3 Expressive palette for the Android 17 look. A seed colour (taken from the wallpaper when it can be
 * read, otherwise Google blue) is turned into tonal roles with plain HSL maths so it works on API 19.
 */
final class A17Theme {
    private A17Theme() {}

    static int primary, onPrimary, primaryContainer, onPrimaryContainer;
    static int secondaryContainer, onSecondaryContainer, tertiaryContainer, onTertiaryContainer;
    static int surface, surfaceContainer, surfaceContainerHigh, surfaceVariant, outline, onSurface, onSurfaceVariant;
    static float hue = 217f;
    static float sat = 0.62f;

    static final int RADIUS_LARGE = 28;

    /** Rebuild the roles. Call after Ui.refresh so Ui.light is current. */
    static void apply(Context c) {
        Ui.refresh(c);
        loadSeed(c);
        boolean d = !Ui.light;
        primary = hsl(hue, sat, d ? 0.80f : 0.40f);
        onPrimary = hsl(hue, sat, d ? 0.20f : 1f);
        primaryContainer = hsl(hue, sat * 0.9f, d ? 0.30f : 0.90f);
        onPrimaryContainer = hsl(hue, sat, d ? 0.90f : 0.12f);
        secondaryContainer = hsl(hue, sat * 0.35f, d ? 0.28f : 0.88f);
        onSecondaryContainer = hsl(hue, sat * 0.4f, d ? 0.90f : 0.12f);
        tertiaryContainer = hsl(hue + 60f, sat * 0.5f, d ? 0.30f : 0.88f);
        onTertiaryContainer = hsl(hue + 60f, sat * 0.6f, d ? 0.90f : 0.12f);
        surface = hsl(hue, 0.10f, d ? 0.08f : 0.98f);
        surfaceContainer = hsl(hue, 0.10f, d ? 0.13f : 0.94f);
        surfaceContainerHigh = hsl(hue, 0.10f, d ? 0.17f : 0.91f);
        surfaceVariant = hsl(hue, 0.12f, d ? 0.26f : 0.88f);
        onSurface = hsl(hue, 0.08f, d ? 0.90f : 0.10f);
        onSurfaceVariant = hsl(hue, 0.08f, d ? 0.75f : 0.30f);
        outline = hsl(hue, 0.06f, d ? 0.58f : 0.46f);
        // Feed the shared palette so every Ui helper picks the skin up.
        Ui.BG = surface;
        Ui.SURFACE = surfaceContainer;
        Ui.FG = onSurface;
        Ui.SUB = onSurfaceVariant;
        Ui.DIV = 0x00000000;
        Ui.PRESS = Ui.light ? 0x14000000 : 0x22FFFFFF;
        Ui.TILE = surfaceVariant;
        Ui.BLUE = primary;
    }

    private static long seedStamp;

    private static void loadSeed(Context c) {
        long now = System.currentTimeMillis();
        if (now - seedStamp < 15000) return;
        seedStamp = now;
        int accent = Cfg.sp(c).getInt("a17_seed", 0);
        if (accent != 0) {
            setSeed(accent);
            return;
        }
        try {
            Drawable w = WallpaperManager.getInstance(c).getDrawable();
            if (w instanceof BitmapDrawable && ((BitmapDrawable) w).getBitmap() != null) {
                Bitmap b = Bitmap.createScaledBitmap(((BitmapDrawable) w).getBitmap(), 24, 24, true);
                // Pick the most colourful pixel cluster rather than a muddy average.
                float bestS = -1;
                float[] hsv = new float[3];
                float bh = 217f;
                for (int y = 0; y < 24; y++) {
                    for (int x = 0; x < 24; x++) {
                        Color.colorToHSV(b.getPixel(x, y), hsv);
                        float score = hsv[1] * hsv[2];
                        if (score > bestS) {
                            bestS = score;
                            bh = hsv[0];
                        }
                    }
                }
                if (bestS > 0.12f) {
                    hue = bh;
                    sat = 0.62f;
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        hue = 217f;
        sat = 0.62f;
    }

    static void setSeed(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hue = hsv[0];
        sat = 0.62f;
    }

    static int hsl(float h, float s, float l) {
        h = ((h % 360f) + 360f) % 360f;
        s = Math.max(0f, Math.min(1f, s));
        l = Math.max(0f, Math.min(1f, l));
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = l - c / 2f;
        float r, g, b;
        if (h < 60) { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        return 0xFF000000 | (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8) | Math.round((b + m) * 255);
    }
}
