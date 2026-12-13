package com.lumen.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** iOS-style slider: thick rounded track filled up to the value, plain white knob. Range 0..max. */
final class IosSlider extends View {
    interface Listener {
        void onChange(int value, boolean fromUser);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int max = 100;
    private int value;
    private int fill = 0;
    private Listener listener;

    IosSlider(Context c) {
        super(c);
    }

    IosSlider setMax(int m) {
        max = Math.max(1, m);
        return this;
    }

    IosSlider setFill(int color) {
        fill = color;
        return this;
    }

    IosSlider setListener(Listener l) {
        listener = l;
        return this;
    }

    void setValue(int v) {
        value = Math.max(0, Math.min(max, v));
        invalidate();
    }

    int getValue() {
        return value;
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(Cfg.dp(getContext(), 200), w), Cfg.dp(getContext(), Cfg.a17(getContext()) ? 48 : 34));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        if (Cfg.a17(getContext())) {
            drawM3(cv, w, h);
            return;
        }
        float th = Cfg.dp(getContext(), 6);
        float knob = Cfg.dp(getContext(), 14);
        float left = knob;
        float right = w - knob;
        float cy = h / 2;
        float x = left + (right - left) * value / max;
        p.setColor(Ui.light ? 0x33000000 : 0x40FFFFFF);
        r.set(left, cy - th / 2, right, cy + th / 2);
        cv.drawRoundRect(r, th / 2, th / 2, p);
        p.setColor(fill != 0 ? fill : (Ui.light ? Ui.BLUE : 0xFFFFFFFF));
        r.set(left, cy - th / 2, x, cy + th / 2);
        cv.drawRoundRect(r, th / 2, th / 2, p);
        p.setColor(0x44000000);
        cv.drawCircle(x, cy + Cfg.dp(getContext(), 1), knob, p);
        p.setColor(0xFFFFFFFF);
        cv.drawCircle(x, cy, knob - Cfg.dp(getContext(), 1), p);
    }

    private void drawM3(Canvas cv, float w, float h) {
        float th = Cfg.dp(getContext(), 16);
        float pad = Cfg.dp(getContext(), 8);
        float left = pad;
        float right = w - pad;
        float cy = h / 2;
        float x = left + (right - left) * value / max;
        float gap = Cfg.dp(getContext(), 6);
        float handle = Cfg.dp(getContext(), 4);
        p.setColor(A17Theme.secondaryContainer);
        r.set(Math.min(x + gap, right), cy - th / 2, right, cy + th / 2);
        if (r.width() > 0) cv.drawRoundRect(r, th / 2, th / 2, p);
        p.setColor(fill != 0 ? fill : A17Theme.primary);
        r.set(left, cy - th / 2, Math.max(left, x - gap), cy + th / 2);
        if (r.width() > 0) cv.drawRoundRect(r, th / 2, th / 2, p);
        p.setColor(A17Theme.primary);
        r.set(x - handle / 2, cy - Cfg.dp(getContext(), 22), x + handle / 2, cy + Cfg.dp(getContext(), 22));
        cv.drawRoundRect(r, handle / 2, handle / 2, p);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                update(e.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                update(e.getX());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void update(float x) {
        float knob = Cfg.dp(getContext(), 14);
        float t = (x - knob) / Math.max(1f, getWidth() - 2 * knob);
        int v = Math.round(Math.max(0f, Math.min(1f, t)) * max);
        if (v != value) {
            value = v;
            invalidate();
            if (listener != null) {
                listener.onChange(v, true);
            }
        }
    }
}
