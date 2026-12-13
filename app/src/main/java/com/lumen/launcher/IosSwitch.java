package com.lumen.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.CompoundButton;

/** iOS-style switch: 51x31dp pill with a white knob that slides and a green/grey track that cross-fades. */
final class IosSwitch extends CompoundButton {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float pos; // 0 = off, 1 = on
    private ValueAnimator anim;
    private boolean built;

    IosSwitch(Context c) {
        super(c);
        setButtonDrawable(null);
        setBackgroundColor(0);
        setClickable(true);
    }

    @Override
    public void setChecked(boolean checked) {
        boolean changed = checked != isChecked();
        super.setChecked(checked);
        float to = checked ? 1f : 0f;
        if (!built) {
            built = true;
            pos = to;
            invalidate();
            return;
        }
        if (changed) {
            if (anim != null) {
                anim.cancel();
            }
            anim = ValueAnimator.ofFloat(pos, to);
            anim.setDuration(180);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    pos = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(Cfg.dp(getContext(), 51), Cfg.dp(getContext(), 31));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        if (Cfg.a17(getContext())) {
            drawM3(cv, w, h);
            return;
        }
        int off = Ui.light ? 0xFFE0E0E3 : 0xFF39393D;
        int on = 0xFF34C759;
        p.setColor(blend(off, on, pos));
        r.set(0, 0, w, h);
        cv.drawRoundRect(r, h / 2, h / 2, p);
        float pad = Cfg.dp(getContext(), 2);
        float d = h - pad * 2;
        float x = pad + (w - h) * pos;
        p.setColor(0x33000000);
        cv.drawCircle(x + d / 2, pad + d / 2 + Cfg.dp(getContext(), 1), d / 2, p);
        p.setColor(0xFFFFFFFF);
        cv.drawCircle(x + d / 2, pad + d / 2, d / 2, p);
    }

    private void drawM3(Canvas cv, float w, float h) {
        float d1 = Cfg.dp(getContext(), 1);
        p.setStyle(Paint.Style.FILL);
        p.setColor(blend(A17Theme.surfaceVariant, A17Theme.primary, pos));
        r.set(0, 0, w, h);
        cv.drawRoundRect(r, h / 2, h / 2, p);
        if (pos < 0.98f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d1 * 2);
            p.setColor(blend(A17Theme.outline, A17Theme.primary, pos));
            r.set(d1, d1, w - d1, h - d1);
            cv.drawRoundRect(r, h / 2, h / 2, p);
            p.setStyle(Paint.Style.FILL);
        }
        float dOff = Cfg.dp(getContext(), 16);
        float dOn = Cfg.dp(getContext(), 24);
        float d = dOff + (dOn - dOff) * pos;
        float cxOff = h / 2f;
        float cxOn = w - h / 2f;
        float cx = cxOff + (cxOn - cxOff) * pos;
        p.setColor(blend(A17Theme.outline, A17Theme.onPrimary, pos));
        cv.drawCircle(cx, h / 2, d / 2, p);
    }

    private static int blend(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8)
                | (int) (ab + (bb - ab) * t);
    }
}
