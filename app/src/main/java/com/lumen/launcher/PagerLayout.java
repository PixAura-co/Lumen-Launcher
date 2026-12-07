package com.lumen.launcher;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.Scroller;

import java.util.List;

/**
 * Minimal horizontal pager (no support library). Each child is one full-size page.
 * A decelerate interpolator gives the iOS-style settle; the default viscous scroller is the stock feel.
 */
public class PagerLayout extends ViewGroup {
    public interface Listener {
        void onPageChanged(int page, int count);
    }

    private final Scroller scroller;
    private final int slop;
    private final int minFling;
    private final int maxFling;
    private VelocityTracker tracker;
    private float downX;
    private float downY;
    private float lastX;
    private boolean dragging;
    private int current;
    private Listener listener;

    public PagerLayout(Context c, boolean decelerate) {
        super(c);
        scroller = decelerate ? new Scroller(c, new DecelerateInterpolator(1.7f)) : new Scroller(c);
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity() * 4;
        maxFling = vc.getScaledMaximumFlingVelocity();
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public int getPage() {
        return current;
    }

    public void setPages(List<? extends View> pages, int startPage) {
        removeAllViews();
        for (View v : pages) {
            addView(v);
        }
        current = Math.max(0, Math.min(startPage, Math.max(0, pages.size() - 1)));
        scroller.forceFinished(true);
        scrollTo(current * getWidth(), 0);
        notifyPage();
    }

    public void goTo(int page, boolean animate) {
        page = Math.max(0, Math.min(page, Math.max(0, getChildCount() - 1)));
        int dx = page * getWidth() - getScrollX();
        if (animate && getWidth() > 0) {
            scroller.startScroll(getScrollX(), 0, dx, 0, 320);
            invalidate();
        } else {
            scroller.forceFinished(true);
            scrollTo(page * getWidth(), 0);
        }
        if (page != current) {
            current = page;
            notifyPage();
        }
    }

    private void notifyPage() {
        if (listener != null) {
            listener.onPageChanged(current, getChildCount());
        }
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).layout(i * w, 0, (i + 1) * w, b - t);
        }
        if (scroller.isFinished() && !dragging) {
            scrollTo(current * w, 0);
        }
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        int w = getWidth();
        if (w > 0) {
            int p = Math.max(0, Math.min(Math.round(l / (float) w), getChildCount() - 1));
            if (p != current) {
                current = p;
                notifyPage();
            }
        }
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.getCurrX(), 0);
            postInvalidate();
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (getChildCount() <= 1) {
            return false;
        }
        int a = ev.getAction() & MotionEvent.ACTION_MASK;
        if (a == MotionEvent.ACTION_MOVE && dragging) {
            return true;
        }
        switch (a) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = ev.getX();
                downY = ev.getY();
                dragging = !scroller.isFinished();
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = Math.abs(ev.getX() - downX);
                float dy = Math.abs(ev.getY() - downY);
                if (dx > slop && dx > dy) {
                    dragging = true;
                    lastX = ev.getX();
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                break;
            default:
                break;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (getChildCount() <= 1) {
            return false;
        }
        if (tracker == null) {
            tracker = VelocityTracker.obtain();
        }
        tracker.addMovement(ev);
        switch (ev.getAction() & MotionEvent.ACTION_MASK) {
            case MotionEvent.ACTION_DOWN:
                scroller.abortAnimation();
                downX = lastX = ev.getX();
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = lastX - ev.getX();
                lastX = ev.getX();
                int w = getWidth();
                int min = -w / 6;
                int max = (getChildCount() - 1) * w + w / 6;
                int target = Math.max(min, Math.min(max, getScrollX() + Math.round(dx)));
                scrollTo(target, 0);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                tracker.computeCurrentVelocity(1000, maxFling);
                float vx = tracker.getXVelocity();
                float pos = getScrollX() / (float) Math.max(1, getWidth());
                int base = (int) Math.floor(pos);
                int page;
                if (vx < -minFling) {
                    page = base + 1;
                } else if (vx > minFling) {
                    page = base;
                } else {
                    page = Math.round(pos);
                }
                dragging = false;
                tracker.recycle();
                tracker = null;
                goTo(page, true);
                break;
            default:
                break;
        }
        return true;
    }
}
