package com.lumen.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Page indicator: a row of dots with the current one highlighted. */
final class DotsView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private final float gap;
    private int count = 1;
    private int index = 0;
    private int accent = 0xFFFFFFFF;

    DotsView(Context c) {
        super(c);
        radius = Cfg.dp(c, 3);
        gap = Cfg.dp(c, 10);
    }

    void setAccent(int color) {
        accent = color;
        invalidate();
    }

    void set(int count, int index) {
        this.count = Math.max(1, count);
        this.index = index;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (count <= 1) {
            return;
        }
        float total = count * radius * 2 + (count - 1) * gap;
        float x = (getWidth() - total) / 2f + radius;
        float y = getHeight() / 2f;
        for (int i = 0; i < count; i++) {
            paint.setColor(i == index ? accent : 0x66FFFFFF);
            canvas.drawCircle(x, y, i == index ? radius * 1.15f : radius, paint);
            x += radius * 2 + gap;
        }
    }
}
