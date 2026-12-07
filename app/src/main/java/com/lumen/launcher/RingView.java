package com.lumen.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Thin progress ring with a big number and a small caption in the middle (battery widgets, charging display). */
final class RingView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int progress;
    private int color = 0xFF34C759;
    private String center = "";
    private String caption = "";

    RingView(Context c) {
        super(c);
    }

    void set(int progress, int color, String center, String caption) {
        this.progress = Math.max(0, Math.min(100, progress));
        this.color = color;
        this.center = center;
        this.caption = caption;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int s = Math.min(View.MeasureSpec.getSize(w) > 0 ? View.MeasureSpec.getSize(w) : Cfg.dp(getContext(), 220),
                Cfg.dp(getContext(), 260));
        setMeasuredDimension(s, s);
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float stroke = w * 0.075f;
        r.set(stroke, stroke, w - stroke, w - stroke);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(stroke);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0x26FFFFFF);
        cv.drawArc(r, 0, 360, false, p);
        p.setColor(color);
        cv.drawArc(r, -90, 360f * progress / 100f, false, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        p.setTextSize(w * 0.26f);
        cv.drawText(center, w / 2, w / 2 + w * 0.06f, p);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(w * 0.065f);
        p.setColor(0xFF9E9E9E);
        cv.drawText(caption, w / 2, w / 2 + w * 0.2f, p);
    }
}
