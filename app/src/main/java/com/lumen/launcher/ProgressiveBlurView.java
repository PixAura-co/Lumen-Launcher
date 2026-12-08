package com.lumen.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Progressive (variable) blur over the top and/or bottom edge of a scrolling target. After the target has been
 * drawn normally, the edge strip is snapshotted at 1/6 scale, blurred with the shared stack blur, tinted and
 * faded out with a vertical alpha gradient, then drawn back over the strip. Headers and bars added as later
 * children of this layout draw above the blur. Redraws are throttled so a Snapdragon 410 keeps up.
 */
final class ProgressiveBlurView extends FrameLayout {
    private static final int SCALE = 6;
    private static final long THROTTLE_MS = 45;

    private View target;
    private int topPx;
    private int botPx;
    private int tint = 0x66000000;
    private int base = 0xFF000000;
    private Bitmap topBmp;
    private Bitmap botBmp;
    private long topAt;
    private long botAt;
    private boolean stale;
    private final Paint draw = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dst = new Rect();
    private final Runnable again = new Runnable() {
        @Override public void run() {
            invalidate();
        }
    };

    ProgressiveBlurView(Context c) {
        super(c);
    }

    /** The scrolling content; it fills this layout and is the view whose edges get blurred. */
    void setTarget(View v) {
        target = v;
        addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Heights in px of the blurred strips (0 disables an edge). */
    void setStrips(int top, int bottom) {
        topPx = Math.max(0, top);
        botPx = Math.max(0, bottom);
        topBmp = null;
        botBmp = null;
        invalidate();
    }

    void setTint(int argb) {
        tint = argb;
        topBmp = null;
        botBmp = null;
        invalidate();
    }

    /** Colour drawn under the snapshot so a transparent target still blurs against the page colour. */
    void setBase(int argb) {
        base = argb;
    }

    @Override
    protected boolean drawChild(Canvas cv, View child, long drawingTime) {
        boolean r = super.drawChild(cv, child, drawingTime);
        if (child == target && target.getWidth() > 0 && target.getHeight() > 0) {
            if (topPx > 0) {
                strip(cv, true);
            }
            if (botPx > 0) {
                strip(cv, false);
            }
            if (stale) {
                stale = false;
                removeCallbacks(again);
                postDelayed(again, THROTTLE_MS);
            }
        }
        return r;
    }

    private void strip(Canvas cv, boolean top) {
        int h = Math.min(top ? topPx : botPx, target.getHeight());
        int w = target.getWidth();
        long now = SystemClock.uptimeMillis();
        Bitmap b = top ? topBmp : botBmp;
        long at = top ? topAt : botAt;
        if (b == null || now - at >= THROTTLE_MS) {
            Bitmap fresh = render(top, w, h);
            if (fresh != null) {
                b = fresh;
                if (top) {
                    topBmp = fresh;
                    topAt = now;
                } else {
                    botBmp = fresh;
                    botAt = now;
                }
            }
        } else {
            stale = true;
        }
        if (b == null) {
            return;
        }
        int y0 = top ? target.getTop() : target.getBottom() - h;
        dst.set(target.getLeft(), y0, target.getRight(), y0 + h);
        cv.drawBitmap(b, null, dst, draw);
    }

    private Bitmap render(boolean top, int w, int h) {
        try {
            int sw = Math.max(1, w / SCALE);
            int sh = Math.max(1, h / SCALE);
            Bitmap src = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(src);
            c.drawColor(base);
            c.scale(sw / (float) w, sh / (float) h);
            if (!top) {
                c.translate(0, -(target.getHeight() - h));
            }
            target.draw(c);
            Bitmap blurred = Blur.stack(src, 3);
            src.recycle();
            Canvas bc = new Canvas(blurred);
            bc.drawColor(tint);
            Paint mask = new Paint();
            mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            int[] cols = {0xFF000000, 0xE0000000, 0x70000000, 0x00000000};
            float[] pos = {0f, 0.4f, 0.75f, 1f};
            mask.setShader(top ? new LinearGradient(0, 0, 0, sh, cols, pos, Shader.TileMode.CLAMP)
                    : new LinearGradient(0, sh, 0, 0, cols, pos, Shader.TileMode.CLAMP));
            bc.drawRect(0, 0, sw, sh, mask);
            return blurred;
        } catch (Throwable t) {
            return null; // out of memory or a view that refuses to draw: keep the previous strip
        }
    }
}
