package com.lumen.launcher;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.app.Activity;
import android.widget.ScrollView;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Small programmatic UI helpers shared by the settings-style screens. */
final class Ui {
    private Ui() {}

    // Theme colours. Updated by refresh(); read at view-creation time, so every screen opened afterwards matches.
    static int BG = 0xFF000000;
    static int SURFACE = 0xFF1C1C1E;
    static int FG = 0xFFFFFFFF;
    static int SUB = 0xFF8E8E93;
    static int DIV = 0x38FFFFFF;
    static int PRESS = 0x22FFFFFF;
    static int TILE = 0x33FFFFFF;
    static int BLUE = 0xFF0A84FF;
    static boolean light;

    /** Reads Light / Dark / Auto (light by day) from settings and updates the palette. */
    static void refresh(Context c) {
        int m = Cfg.sp(c).getInt(Cfg.THEME, 0);
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        light = m == 1 || (m == 2 && h >= 7 && h < 19);
        if (light) {
            BG = 0xFFF2F2F7;
            SURFACE = 0xFFFFFFFF;
            FG = 0xFF000000;
            SUB = 0xFF8A8A8E;
            DIV = 0x4A3C3C43;
            PRESS = 0x14000000;
            TILE = 0x1F000000;
            BLUE = 0xFF007AFF;
        } else {
            BG = 0xFF000000;
            SURFACE = 0xFF1C1C1E;
            FG = 0xFFFFFFFF;
            SUB = 0xFF8E8E93;
            DIV = 0x38FFFFFF;
            PRESS = 0x22FFFFFF;
            TILE = 0x33FFFFFF;
            BLUE = 0xFF0A84FF;
        }
        if (Cfg.a17(c) && !inA17) {
            inA17 = true;
            try { A17Theme.apply(c); } finally { inA17 = false; }
        }
    }

    private static boolean inA17;

    /** True when the Android 17 (Material 3 Expressive) skin is active. */
    static boolean m3(Context c) {
        return Cfg.a17(c);
    }

    /** Tint laid over the blurred wallpaper for sheets and panels. */
    static int glassTint() {
        return light ? 0xB3F2F2F7 : 0x99000000;
    }

    interface StringCallback {
        void on(String value);
    }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    static Drawable pressed(int normal, int pressedColor) {
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(pressedColor));
        sl.addState(new int[]{}, new ColorDrawable(normal));
        return sl;
    }

    static void toast(Context c, String s) {
        Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_SHORT).show();
    }

    static void toastLong(Context c, String s) {
        Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_LONG).show();
    }

    /** Card surface colour for the current theme. */
    static int surface(Context c) {
        refresh(c);
        return SURFACE;
    }

    static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    /** Rounded grouped card that holds rows separated by inset hairlines. */
    static LinearLayout group(Context c) {
        LinearLayout g = new LinearLayout(c);
        g.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = rounded(surface(c), Cfg.dp(c, m3(c) ? 28 : 14));
        g.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Cfg.dp(c, 16), 0, Cfg.dp(c, 16), 0);
        g.setLayoutParams(lp);
        return g;
    }

    static void addTo(LinearLayout group, View row) {
        if (group.getChildCount() > 0) {
            group.addView(divider(group.getContext()));
        }
        if (m3(group.getContext())) {
            group.setPadding(0, Cfg.dp(group.getContext(), 6), 0, Cfg.dp(group.getContext(), 6));
        }
        group.addView(row);
    }

    /** Horizontal row: child 0 is a vertical column (title, optional sub). Extra views can be appended. */
    static LinearLayout row(Context c, CharSequence title, CharSequence sub, View.OnClickListener l) {
        return row(c, -1, 0, title, sub, l);
    }

    /** Row with an optional line-icon badge (glyph &lt; 0 for none) and a chevron when it is tappable. */
    static LinearLayout row(Context c, int glyph, int badgeColor, CharSequence title, CharSequence sub,
                            View.OnClickListener l) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int p = Cfg.dp(c, 16);
        r.setPadding(p, Cfg.dp(c, 11), p, Cfg.dp(c, 11));
        r.setBackground(pressed(0x00000000, PRESS));
        if (glyph >= 0) {
            int sz = Cfg.dp(c, 30);
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(sz, sz);
            gp.rightMargin = Cfg.dp(c, 12);
            r.addView(m3(c) ? new Glyph(c, glyph, A17Theme.onPrimaryContainer, A17Theme.primaryContainer).circle()
                    : new Glyph(c, glyph, 0xFFFFFFFF, badgeColor), gp);
        }
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(c, title, 16, FG));
        if (sub != null && sub.length() > 0) {
            TextView s = text(c, sub, 12, SUB);
            s.setPadding(0, Cfg.dp(c, 2), 0, 0);
            col.addView(s);
        }
        r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (l != null) {
            r.setOnClickListener(l);
            int cs = Cfg.dp(c, 16);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(cs, cs);
            cp.leftMargin = Cfg.dp(c, 8);
            r.addView(new Glyph(c, Glyph.CHEVRON, light ? 0x55000000 : 0x66FFFFFF, 0), cp);
        }
        return r;
    }

    static LinearLayout switchRow(Context c, CharSequence title, CharSequence sub, boolean on,
                                  CompoundButton.OnCheckedChangeListener l) {
        return switchRow(c, -1, 0, title, sub, on, l);
    }

    static LinearLayout switchRow(Context c, int glyph, int badgeColor, CharSequence title, CharSequence sub,
                                  boolean on, CompoundButton.OnCheckedChangeListener l) {
        LinearLayout r = row(c, glyph, badgeColor, title, sub, null);
        final IosSwitch sw = new IosSwitch(c);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener(l);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = Cfg.dp(c, 8);
        r.addView(sw, sp);
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sw.toggle();
            }
        });
        return r;
    }

    /** Title with the live value on the right and an iOS slider underneath. */
    static LinearLayout sliderRow(Context c, int glyph, int badgeColor, CharSequence title, int value, int max,
                                  final IosSlider.Listener l) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Cfg.dp(c, 16), Cfg.dp(c, 11), Cfg.dp(c, 16), Cfg.dp(c, 6));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        if (glyph >= 0) {
            int sz = Cfg.dp(c, 30);
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(sz, sz);
            gp.rightMargin = Cfg.dp(c, 12);
            top.addView(m3(c) ? new Glyph(c, glyph, A17Theme.onPrimaryContainer, A17Theme.primaryContainer).circle()
                    : new Glyph(c, glyph, 0xFFFFFFFF, badgeColor), gp);
        }
        top.addView(text(c, title, 16, FG), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView val = text(c, String.valueOf(value), 14, SUB);
        top.addView(val);
        box.addView(top);
        IosSlider sl = new IosSlider(c).setMax(max).setListener(new IosSlider.Listener() {
            @Override public void onChange(int v, boolean user) {
                val.setText(String.valueOf(v));
                l.onChange(v, user);
            }
        });
        sl.setValue(value);
        box.addView(sl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    /** Small grey section label above a group (iOS style, not shouting capitals). */
    static TextView header(Context c, String s) {
        TextView t = text(c, s, m3(c) ? 14 : 13, m3(c) ? A17Theme.primary : SUB);
        if (m3(c)) t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setPadding(Cfg.dp(c, 32), Cfg.dp(c, 24), Cfg.dp(c, 16), Cfg.dp(c, 7));
        return t;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(DIV);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, m3(c) ? 0 : 1);
        lp.leftMargin = Cfg.dp(c, 16);
        v.setLayoutParams(lp);
        return v;
    }

    /**
     * Standard full page: black background, big bold title, scrolling body that clears the status bar and the
     * navigation bar and leaves room at the bottom. Returns the body container to add views to.
     */
    static LinearLayout page(Activity a, String title) {
        refresh(a);
        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(BG);
        ScrollView sv = new ScrollView(a);
        sv.setFillViewport(false);
        sv.setClipToPadding(false);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(a, title, 32, FG);
        if (m3(a)) {
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
            t.setPadding(Cfg.dp(a, 28), Cfg.dp(a, 56), Cfg.dp(a, 20), Cfg.dp(a, 14));
        } else {
            t.setTypeface(null, android.graphics.Typeface.BOLD);
            t.setPadding(Cfg.dp(a, 20), Cfg.dp(a, 16), Cfg.dp(a, 20), Cfg.dp(a, 6));
        }
        body.addView(t);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sv.addView(body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sv.setPadding(0, 0, 0, Insets.navBar(a) + Cfg.dp(a, 72));
        ProgressiveBlurView pbv = new ProgressiveBlurView(a);
        pbv.setTarget(sv);
        pbv.setBase(BG);
        pbv.setTint(light ? 0x55FFFFFF : 0x55000000);
        pbv.setStrips(Insets.statusBar(a) + Cfg.dp(a, 6), 0);
        outer.addView(pbv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        a.setContentView(outer);
        return list;
    }

    static void input(Context c, String title, String hint, String initial, final StringCallback cb) {
        final EditText e = new EditText(c);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setText(initial == null ? "" : initial);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new IosDialog.Builder(c).setTitle(title).setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        cb.on(e.getText().toString().trim());
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    /** Notification card background: opaque by default, glass when the user turned transparency on. */
    static android.graphics.drawable.Drawable notifBg(Context c, View v, int radius, int glassColor, boolean onDark, int shade) {
        if (Cfg.bool(c, Cfg.NOTIF_SOLID, true)) {
            int base = onDark ? 0xFF2C2C2E : 0xFFF2F2F7;
            int step = shade * 0x040404;
            return rounded(base - step, radius);
        }
        return new GlassDrawable(c, v, radius, glassColor);
    }
}
