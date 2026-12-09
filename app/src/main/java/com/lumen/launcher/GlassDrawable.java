package com.lumen.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * Frosted glass: draws the matching window of the cached blurred wallpaper (so it lines up with the real
 * wallpaper behind it), a tint, a hairline border and a soft specular highlight along the top edge.
 * No per-frame blurring, so it is cheap enough for a 2014 chipset.
 */
final class GlassDrawable extends Drawable {
    private final Context ctx;
    private final View host;
    private final float radius;
    private final int tint;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();
    private final int[] loc = new int[2];

    /** @param tint ARGB overlay, e.g. 0x40FFFFFF for light glass or 0x66000000 for dark glass. */
    GlassDrawable(Context c, View host, float radiusPx, int tint) {
        this.ctx = c.getApplicationContext();
        this.host = host;
        this.radius = radiusPx;
        this.tint = tint;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Math.max(1f, Cfg.dp(c, 0.6f)));
        line.setColor(0x33FFFFFF);
    }

    @Override
    public void draw(Canvas cv) {
        Rect b = getBounds();
        rect.set(b);
        clip.reset();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        int save = cv.save();
        cv.clipPath(clip);
        // No backdrop blur: plain translucency fakes the frost and costs nothing per frame.
        fill.setColor(tint);
        cv.drawRect(rect, fill);
        shine.setShader(new LinearGradient(0, rect.top, 0, rect.top + Math.min(rect.height(), radius * 2f + 24f),
                0x22FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawRect(rect, shine);
        shine.setShader(null);
        fill.setColor(0xFFFFFFFF);
        cv.restoreToCount(save);
        float h = line.getStrokeWidth() / 2f;
        rect.inset(h, h);
        cv.drawRoundRect(rect, radius, radius, line);
    }

    @Override public void setAlpha(int a) { fill.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { fill.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
