package com.lumen.launcher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Recent apps as overlapping, depth-scaled glass cards in perspective. Drag sideways to flick through, tap to open,
 * swipe a card up to kill that app (with a haptic tick), or tap Clear All for a Deep Purge. KitKat cannot
 * screenshot other apps, so each card shows the app icon and name.
 */
public class StackedRecentsActivity extends Activity {

    private static final class Task {
        String label;
        String pkg;
        Drawable icon;
        Intent intent;
        int id;
    }

    private final List<Task> tasks = new ArrayList<Task>();
    private Stack stack;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        load();
        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GlassDrawable(this, root, 0, Ui.glassTint()));
        stack = new Stack(this);
        root.addView(stack, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        TextView empty = Ui.text(this, "No recent apps", 18, Ui.SUB);
        empty.setGravity(Gravity.CENTER);
        root.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        empty.setVisibility(tasks.isEmpty() ? View.VISIBLE : View.GONE);

        TextView clear = Ui.text(this, "Clear All", 16, Ui.FG);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(Cfg.dp(this, 28), Cfg.dp(this, 12), Cfg.dp(this, 28), Cfg.dp(this, 12));
        clear.setBackground(new GlassDrawable(this, clear, Cfg.dp(this, 24), (Ui.light ? 0x99FFFFFF : 0x33FFFFFF)));
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cl.bottomMargin = Insets.navBar(this) + Cfg.dp(this, 36);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                Ui.toast(StackedRecentsActivity.this, "Deep Purge running...");
                DeepPurgeEngine.purgeAsync(StackedRecentsActivity.this, null);
                finish();
            }
        });
        root.addView(clear, cl);
        setContentView(root);
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // taps on empty space close the switcher
                if (stack.hitCard == null) {
                    finish();
                }
            }
        });
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }

    @SuppressWarnings("deprecation")
    private void load() {
        PackageManager pm = getPackageManager();
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RecentTaskInfo> rec;
        try {
            rec = am.getRecentTasks(20, ActivityManager.RECENT_IGNORE_UNAVAILABLE);
        } catch (Throwable t) {
            return;
        }
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        android.content.pm.ResolveInfo hri = pm.resolveActivity(home, 0);
        String homePkg = hri == null ? "" : hri.activityInfo.packageName;
        for (ActivityManager.RecentTaskInfo r : rec) {
            if (r.baseIntent == null || r.baseIntent.getComponent() == null) {
                continue;
            }
            String pkg = r.baseIntent.getComponent().getPackageName();
            if (pkg.equals(getPackageName()) || pkg.equals(homePkg) || pkg.equals("com.android.systemui")) {
                continue;
            }
            Task t = new Task();
            t.pkg = pkg;
            try {
                t.label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
                t.icon = pm.getApplicationIcon(pkg);
            } catch (Throwable e) {
                t.label = pkg;
            }
            Intent i = new Intent(r.baseIntent);
            i.setFlags((i.getFlags() & ~Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED) | Intent.FLAG_ACTIVITY_NEW_TASK);
            t.intent = i;
            t.id = r.persistentId;
            tasks.add(t);
        }
    }

    private void kill(Task t) {
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        try {
            am.killBackgroundProcesses(t.pkg);
        } catch (Throwable ignored) {
            // permission missing
        }
        try {
            ActivityManager.class.getMethod("removeTask", int.class, int.class).invoke(am, t.id, 0);
        } catch (Throwable ignored) {
            // needs REMOVE_TASKS (system apps only)
        }
    }

    /** Lays out the cards by hand: position, scale and rotation all come from the distance to the focused card. */
    private final class Stack extends FrameLayout {
        private final List<View> cards = new ArrayList<View>();
        private float scroll; // in card units
        private float downX;
        private float downY;
        private float startScroll;
        private int mode; // 0 undecided, 1 horizontal, 2 vertical
        private View dragCard;
        View hitCard;
        private long downTime;

        Stack(Context c) {
            super(c);
            setChildrenDrawingOrderEnabled(true);
            for (final Task t : tasks) {
                LinearLayout card = new LinearLayout(c);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(Gravity.CENTER);
                card.setBackground(new GlassDrawable(c, card, Cfg.dp(c, 28), (Ui.light ? 0xB3FFFFFF : 0x30FFFFFF)));
                ImageView iv = new ImageView(c);
                iv.setImageDrawable(t.icon);
                card.addView(iv, new LinearLayout.LayoutParams(Cfg.dp(c, 72), Cfg.dp(c, 72)));
                TextView tv = Ui.text(c, t.label, 16, Ui.FG);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(Cfg.dp(c, 8), Cfg.dp(c, 14), Cfg.dp(c, 8), 0);
                card.addView(tv);
                card.setTag(t);
                cards.add(card);
                addView(card);
            }
        }

        private int cardW() {
            return Math.round(getWidth() * 0.62f);
        }

        private float step() {
            return cardW() * 0.5f;
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            int h = b - t;
            int cw = cardW();
            int ch = Math.round(h * 0.62f);
            for (View v : cards) {
                v.layout((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2);
            }
            apply();
        }

        private void apply() {
            for (int i = 0; i < cards.size(); i++) {
                View v = cards.get(i);
                if (v == dragCard && mode == 2) {
                    continue;
                }
                float d = i - scroll;
                float ad = Math.abs(d);
                v.setPivotX(v.getWidth() / 2f);
                v.setPivotY(v.getHeight() / 2f);
                v.setCameraDistance(8000f * getResources().getDisplayMetrics().density);
                v.setTranslationX(d * step());
                float s = Math.max(0.6f, 1f - 0.1f * ad);
                v.setScaleX(s);
                v.setScaleY(s);
                v.setRotationY(Math.max(-35f, Math.min(35f, -d * 22f)));
                v.setAlpha(Math.max(0f, 1f - 0.25f * Math.max(0f, ad - 1.5f)));
            }
            invalidate();
        }

        @Override
        protected int getChildDrawingOrder(int count, int i) {
            // far cards first, the focused card last (on top)
            Integer[] order = new Integer[count];
            for (int k = 0; k < count; k++) {
                order[k] = k;
            }
            final float sc = scroll;
            java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
                @Override public int compare(Integer a, Integer b) {
                    return Float.compare(Math.abs(b - sc), Math.abs(a - sc));
                }
            });
            return order[i];
        }

        private View focused() {
            if (cards.isEmpty()) {
                return null;
            }
            int i = Math.max(0, Math.min(cards.size() - 1, Math.round(scroll)));
            return cards.get(i);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    startScroll = scroll;
                    mode = 0;
                    downTime = e.getEventTime();
                    dragCard = focused();
                    hitCard = null;
                    if (dragCard != null) {
                        float left = (getWidth() - cardW()) / 2f;
                        if (downX >= left && downX <= left + cardW()) {
                            hitCard = dragCard;
                        }
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getX() - downX;
                    float dy = e.getY() - downY;
                    if (mode == 0) {
                        int slop = Cfg.dp(getContext(), 8);
                        if (Math.abs(dx) > slop || Math.abs(dy) > slop) {
                            mode = Math.abs(dx) > Math.abs(dy) || hitCard == null ? 1 : 2;
                        }
                    }
                    if (mode == 1) {
                        scroll = Math.max(0, Math.min(cards.size() - 1, startScroll - dx / step()));
                        apply();
                    } else if (mode == 2 && dragCard != null) {
                        dragCard.setTranslationY(Math.min(0, dy));
                        dragCard.setAlpha(1f - Math.min(1f, -dy / (getHeight() * 0.4f)));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    float ux = e.getX() - downX;
                    float uy = e.getY() - downY;
                    if (mode == 2 && dragCard != null) {
                        if (uy < -Cfg.dp(getContext(), 110)) {
                            final View gone = dragCard;
                            gone.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            kill((Task) gone.getTag());
                            gone.animate().translationY(-getHeight()).alpha(0f).setDuration(180).withEndAction(new Runnable() {
                                @Override public void run() {
                                    int idx = cards.indexOf(gone);
                                    cards.remove(gone);
                                    removeView(gone);
                                    scroll = Math.max(0, Math.min(cards.size() - 1, idx));
                                    apply();
                                    if (cards.isEmpty()) {
                                        finish();
                                    }
                                }
                            });
                        } else {
                            dragCard.animate().translationY(0).alpha(1f).setDuration(160);
                        }
                    } else if (mode == 1) {
                        snap();
                    } else if (e.getAction() == MotionEvent.ACTION_UP && e.getEventTime() - downTime < 400) {
                        if (hitCard != null) {
                            try {
                                startActivity(((Task) hitCard.getTag()).intent);
                            } catch (Throwable t) {
                                Ui.toast(getContext(), "Cannot open");
                            }
                            finish();
                        } else if (!cards.isEmpty()) {
                            float rel = (downX - getWidth() / 2f) / step();
                            scroll = Math.max(0, Math.min(cards.size() - 1, Math.round(scroll + rel)));
                            snap();
                        }
                    }
                    mode = 0;
                    return true;
                default:
                    return true;
            }
        }

        private void snap() {
            final float from = scroll;
            final float to = Math.max(0, Math.min(cards.size() - 1, Math.round(scroll)));
            ValueAnimator a = ValueAnimator.ofFloat(from, to);
            a.setDuration(180);
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator v) {
                    scroll = (Float) v.getAnimatedValue();
                    apply();
                }
            });
            a.start();
        }
    }
}
