package com.lumen.launcher;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** iOS 26 style floating tab bar: a glass pill inset from the screen edges with a highlighted capsule on the active tab. */
final class FloatingTabBar extends LinearLayout {
    interface OnSelect {
        void on(int index);
    }

    private final String[] labels;
    private final String[] syms;
    private final OnSelect cb;
    private int selected;

    FloatingTabBar(Context c, String[] labels, String[] syms, int selected, OnSelect cb) {
        super(c);
        this.labels = labels;
        this.syms = syms;
        this.cb = cb;
        this.selected = selected;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        int p = Cfg.dp(c, 5);
        setPadding(p, p, p, p);
        setBackground(new GlassDrawable(c, this, Cfg.dp(c, 32), Ui.light ? 0x99FFFFFF : 0x66222226));
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            setElevation(Cfg.dp(c, 6));
        }
        build();
    }

    void select(int i) {
        selected = i;
        build();
    }

    private void build() {
        removeAllViews();
        Context c = getContext();
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean on = i == selected;
            LinearLayout item = new LinearLayout(c);
            item.setOrientation(VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, Cfg.dp(c, 6), 0, Cfg.dp(c, 5));
            if (on) {
                item.setBackground(Ui.rounded(Ui.light ? 0x1F000000 : 0x33FFFFFF, Cfg.dp(c, 27)));
            }
            int col = on ? Ui.BLUE : Ui.SUB;
            Sf.SymView sv = new Sf.SymView(c, syms[i], col);
            item.addView(sv, new LinearLayout.LayoutParams(Cfg.dp(c, 24), Cfg.dp(c, 24)));
            TextView t = Ui.text(c, labels[i], 10, col);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            item.addView(t);
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selected = idx;
                    build();
                    cb.on(idx);
                }
            });
            addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
    }

    /** Wraps page content with the bar floating at the bottom. */
    static FrameLayout host(Context c, View content, FloatingTabBar bar) {
        FrameLayout f = new FrameLayout(c);
        f.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        int m = Cfg.dp(c, 18);
        lp.setMargins(m, 0, m, Insets.navBar(c) + Cfg.dp(c, 12));
        f.addView(bar, lp);
        return f;
    }
}
