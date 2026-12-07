package com.lumen.launcher;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.ColorDrawable;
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

    static final int BG = 0xFF000000;
    static final int SURFACE = 0xFF111111;
    static final int FG = 0xFFFFFFFF;
    static final int SUB = 0xFF9E9E9E;
    static final int DIV = 0x1FFFFFFF;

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

    /** Horizontal row: child 0 is a vertical column (title, optional sub). Extra views can be appended. */
    static LinearLayout row(Context c, CharSequence title, CharSequence sub, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int p = Cfg.dp(c, 16);
        r.setPadding(p, Cfg.dp(c, 12), p, Cfg.dp(c, 12));
        r.setBackground(pressed(0x00000000, 0x2233B5E5));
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
        }
        return r;
    }

    static LinearLayout switchRow(Context c, CharSequence title, CharSequence sub, boolean on,
                                  CompoundButton.OnCheckedChangeListener l) {
        LinearLayout r = row(c, title, sub, null);
        final Switch sw = new Switch(c);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener(l);
        r.addView(sw);
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sw.toggle();
            }
        });
        return r;
    }

    static TextView header(Context c, String s) {
        TextView t = text(c, s.toUpperCase(), 12, Cfg.accent(c));
        t.setPadding(Cfg.dp(c, 16), Cfg.dp(c, 22), Cfg.dp(c, 16), Cfg.dp(c, 6));
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(DIV);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    static void input(Context c, String title, String hint, String initial, final StringCallback cb) {
        final EditText e = new EditText(c);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setText(initial == null ? "" : initial);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(c).setTitle(title).setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        cb.on(e.getText().toString().trim());
                    }
                }).setNegativeButton("Cancel", null).show();
    }
}
