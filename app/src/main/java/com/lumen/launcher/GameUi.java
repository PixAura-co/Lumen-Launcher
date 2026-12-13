package com.lumen.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared look for Lumen Games: follows the active mode (Classic, iOS, Android 17) through Ui and A17Theme. */
final class GameUi {
    private GameUi() {}

    static int accent(Context c) {
        return Cfg.a17(c) ? A17Theme.primary : Ui.BLUE;
    }

    static int onAccent(Context c) {
        return Cfg.a17(c) ? A17Theme.onPrimary : 0xFFFFFFFF;
    }

    static int card(Context c) {
        return Cfg.a17(c) ? A17Theme.surfaceContainerHigh : Ui.SURFACE;
    }

    static int radius(Context c) {
        return Cfg.dp(c, Cfg.a17(c) ? 28 : 16);
    }

    static int best(Context c, String key) {
        return Cfg.sp(c).getInt("game_" + key, 0);
    }

    static void saveBest(Context c, String key, int v) {
        if (v > best(c, key)) Cfg.sp(c).edit().putInt("game_" + key, v).apply();
    }

    /** Root with a back button and title. Returns the content column below the bar. */
    static LinearLayout screen(final Activity a, String title) {
        Ui.refresh(a);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(0, Insets.statusBar(a), 0, Insets.navBar(a));
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Cfg.dp(a, 12), Cfg.dp(a, 8), Cfg.dp(a, 16), Cfg.dp(a, 8));
        Glyph back = new Glyph(a, Glyph.BACK, Ui.FG, 0);
        back.setPadding(Cfg.dp(a, 8), Cfg.dp(a, 8), Cfg.dp(a, 8), Cfg.dp(a, 8));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { a.finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(Cfg.dp(a, 40), Cfg.dp(a, 40)));
        TextView t = Ui.text(a, title, 22, Ui.FG);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setPadding(Cfg.dp(a, 6), 0, 0, 0);
        bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);
        a.setContentView(root);
        return root;
    }

    /** Pill button, filled when primary. */
    static TextView button(Context c, String label, boolean primary, View.OnClickListener l) {
        TextView b = Ui.text(c, label, 15, primary ? onAccent(c) : Ui.FG);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(null, android.graphics.Typeface.BOLD);
        b.setPadding(Cfg.dp(c, 22), Cfg.dp(c, 12), Cfg.dp(c, 22), Cfg.dp(c, 12));
        GradientDrawable g = Ui.rounded(primary ? accent(c) : card(c), Cfg.dp(c, 40));
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    static LinearLayout.LayoutParams lp(Context c, int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(Cfg.dp(c, l), Cfg.dp(c, t), Cfg.dp(c, r), Cfg.dp(c, b));
        return p;
    }
}
