package com.lumen.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Thin rounded bar that draws one or more coloured segments (storage analyzer and progress). */
final class FileBar extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float[] fr = new float[0];
    private int[] cols = new int[0];

    FileBar(Context c) {
        super(c);
    }

    void setSegments(float[] fractions, int[] colors) {
        fr = fractions;
        cols = colors;
        invalidate();
    }

    void setProgress(float f, int color) {
        setSegments(new float[]{f}, new int[]{color});
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        float rad = h / 2f;
        p.setColor(Ui.TILE);
        r.set(0, 0, w, h);
        cv.drawRoundRect(r, rad, rad, p);
        int n = Math.min(fr.length, cols.length);
        float[] cum = new float[n];
        float acc = 0;
        for (int i = 0; i < n; i++) {
            acc += Math.max(0f, fr[i]);
            cum[i] = Math.min(1f, acc);
        }
        for (int i = n - 1; i >= 0; i--) {
            if (cum[i] <= 0f) {
                continue;
            }
            p.setColor(cols[i]);
            r.set(0, 0, Math.max(cum[i] * w, h), h);
            cv.drawRoundRect(r, rad, rad, p);
        }
    }
}
