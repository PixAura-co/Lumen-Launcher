package com.lumen.launcher;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** One page of an icon grid: children are laid out row-major in equal cells. */
final class GridPage extends ViewGroup {
    private final int cols;
    private final int rows;

    GridPage(Context c, int cols, int rows) {
        super(c);
        this.cols = cols;
        this.rows = rows;
        setLongClickable(true);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        int cw = (w - getPaddingLeft() - getPaddingRight()) / cols;
        int ch = (h - getPaddingTop() - getPaddingBottom()) / rows;
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int cw = (r - l - getPaddingLeft() - getPaddingRight()) / cols;
        int ch = (b - t - getPaddingTop() - getPaddingBottom()) / rows;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int cx = i % cols;
            int cy = i / cols;
            int left = getPaddingLeft() + cx * cw;
            int top = getPaddingTop() + cy * ch;
            v.layout(left, top, left + cw, top + ch);
        }
    }
}
