package com.lumen.launcher;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Floating iOS-style alerts and action sheets with the same builder calls as AlertDialog, so every dialog in the
 * app looks the same. Lists become an action sheet (inset from the screen edges, fully rounded, separate Cancel
 * card); messages and buttons become a centred alert.
 */
final class IosDialog {
    private IosDialog() {}

    static final class Builder {
        private final Context c;
        private CharSequence title;
        private CharSequence message;
        private View view;
        private CharSequence[] items;
        private int checked = -1;
        private DialogInterface.OnClickListener itemL;
        private CharSequence pos;
        private CharSequence neg;
        private DialogInterface.OnClickListener posL;
        private DialogInterface.OnClickListener negL;
        private boolean cancelable = true;

        Builder(Context c) {
            this.c = c;
        }

        Builder setTitle(CharSequence t) { title = t; return this; }
        Builder setMessage(CharSequence m) { message = m; return this; }
        Builder setView(View v) { view = v; return this; }
        Builder setCancelable(boolean b) { cancelable = b; return this; }

        Builder setItems(CharSequence[] i, DialogInterface.OnClickListener l) {
            items = i;
            itemL = l;
            return this;
        }

        Builder setSingleChoiceItems(CharSequence[] i, int checkedItem, DialogInterface.OnClickListener l) {
            items = i;
            checked = checkedItem;
            itemL = l;
            return this;
        }

        private boolean[] multiChecked;
        private DialogInterface.OnMultiChoiceClickListener multiL;

        Builder setMultiChoiceItems(CharSequence[] i, boolean[] checkedItems, DialogInterface.OnMultiChoiceClickListener l) {
            items = null;
            multiItems = i;
            multiChecked = checkedItems;
            multiL = l;
            return this;
        }

        private CharSequence[] multiItems;

        Builder setPositiveButton(CharSequence t, DialogInterface.OnClickListener l) { pos = t; posL = l; return this; }
        Builder setNegativeButton(CharSequence t, DialogInterface.OnClickListener l) { neg = t; negL = l; return this; }

        Dialog show() {
            Dialog d = items != null ? sheet() : alert();
            d.show();
            return d;
        }

        private int dp(float v) {
            return Cfg.dp(c, v);
        }

        private int sheetColor() {
            return Cfg.a17(c) ? A17Theme.surfaceContainerHigh : (Ui.light ? 0xF5FFFFFF : 0xF22C2C2E);
        }

        private View hair() {
            View v = new View(c);
            v.setBackgroundColor(Ui.light ? 0x33000000 : 0x40FFFFFF);
            v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            return v;
        }

        private TextView head(CharSequence t, boolean bold, int sp, int color) {
            TextView v = Ui.text(c, t, sp, color);
            v.setGravity(Gravity.CENTER);
            if (bold) {
                v.setTypeface(null, Typeface.BOLD);
            }
            v.setPadding(dp(20), dp(14), dp(20), dp(4));
            return v;
        }

        private Dialog base(boolean sheet) {
            Ui.refresh(c);
            Dialog d = new Dialog(c, R.style.IosDialogTheme);
            d.setCancelable(cancelable);
            d.setCanceledOnTouchOutside(cancelable);
            Window w = d.getWindow();
            w.setWindowAnimations(sheet ? R.style.IosSheetAnim : R.style.IosAlertAnim);
            w.setDimAmount(0.38f);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(sheet ? Gravity.BOTTOM : Gravity.CENTER);
            return d;
        }

        private Dialog sheet() {
            final Dialog d = base(true);
            LinearLayout outer = new LinearLayout(c);
            outer.setOrientation(LinearLayout.VERTICAL);
            outer.setPadding(dp(8), 0, dp(8), Insets.navBar(c) + dp(8));

            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.rounded(sheetColor(), dp(Cfg.a17(c) ? 28 : 16)));
            if (title != null) {
                TextView t = head(title, true, 13, Ui.SUB);
                t.setPadding(dp(20), dp(14), dp(20), dp(message == null ? 12 : 2));
                card.addView(t);
            }
            if (message != null) {
                TextView m = head(message, false, 13, Ui.SUB);
                m.setPadding(dp(20), dp(2), dp(20), dp(12));
                card.addView(m);
            }
            LinearLayout list = new LinearLayout(c);
            list.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < items.length; i++) {
                final int idx = i;
                if (i > 0 || title != null || message != null) {
                    list.addView(hair());
                }
                FrameLayout row = new FrameLayout(c);
                TextView t = Ui.text(c, items[i], 18, Ui.BLUE);
                t.setGravity(Gravity.CENTER);
                if (i == checked) {
                    t.setTypeface(null, Typeface.BOLD);
                }
                row.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
                if (i == checked) {
                    FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER_VERTICAL | Gravity.RIGHT);
                    gp.rightMargin = dp(20);
                    row.addView(new Glyph(c, Glyph.CHECK, Ui.BLUE, 0), gp);
                }
                row.setBackground(Ui.pressed(0, Ui.PRESS));
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        d.dismiss();
                        if (itemL != null) {
                            itemL.onClick(d, idx);
                        }
                    }
                });
                list.addView(row);
            }
            ScrollView sv = new ScrollView(c);
            sv.addView(list);
            int max = Insets.screen(c).y * 6 / 10;
            card.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            outer.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView cancel = Ui.text(c, neg != null ? neg : "Cancel", 18, Ui.BLUE);
            cancel.setTypeface(null, Typeface.BOLD);
            cancel.setGravity(Gravity.CENTER);
            cancel.setBackground(Ui.rounded(sheetColor(), dp(Cfg.a17(c) ? 28 : 16)));
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    if (negL != null) {
                        negL.onClick(d, DialogInterface.BUTTON_NEGATIVE);
                    }
                }
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            cl.topMargin = dp(8);
            outer.addView(cancel, cl);
            d.setContentView(outer);
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            return d;
        }

        private Dialog alert() {
            final Dialog d = base(false);
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.rounded(sheetColor(), dp(Cfg.a17(c) ? 28 : 16)));
            if (title != null) {
                card.addView(head(title, true, 17, Ui.FG));
            }
            if (message != null) {
                TextView m = head(message, false, 13, Ui.FG);
                m.setPadding(dp(20), dp(title == null ? 20 : 4), dp(20), dp(16));
                card.addView(m);
            }
            if (multiItems != null) {
                view = multiList(d);
                if (pos == null) {
                    pos = "Done";
                }
            }
            if (view != null) {
                LinearLayout w = new LinearLayout(c);
                w.setPadding(dp(16), dp(10), dp(16), dp(14));
                w.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                card.addView(w);
                if (view instanceof android.widget.EditText) {
                    ((android.widget.EditText) view).setTextColor(Ui.FG);
                    ((android.widget.EditText) view).setHintTextColor(Ui.SUB);
                }
            }
            if (pos == null && neg == null) {
                pos = "OK";
            }
            card.addView(hair());
            LinearLayout bar = new LinearLayout(c);
            if (neg != null) {
                bar.addView(button(d, neg, false, negL, DialogInterface.BUTTON_NEGATIVE),
                        new LinearLayout.LayoutParams(0, dp(48), 1f));
            }
            if (neg != null && pos != null) {
                View v = hair();
                v.setLayoutParams(new LinearLayout.LayoutParams(1, ViewGroup.LayoutParams.MATCH_PARENT));
                bar.addView(v);
            }
            if (pos != null) {
                bar.addView(button(d, pos, true, posL, DialogInterface.BUTTON_POSITIVE),
                        new LinearLayout.LayoutParams(0, dp(48), 1f));
            }
            card.addView(bar);
            FrameLayout wrap = new FrameLayout(c);
            int w = Math.min(dp(300), Insets.screen(c).x - dp(48));
            wrap.addView(card, new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            d.setContentView(wrap);
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            return d;
        }

        /** Scrolling checklist for setMultiChoiceItems: tap a row to toggle its check mark. */
        private View multiList(final Dialog d) {
            LinearLayout list = new LinearLayout(c);
            list.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < multiItems.length; i++) {
                final int idx = i;
                if (i > 0) {
                    list.addView(hair());
                }
                FrameLayout row = new FrameLayout(c);
                TextView t = Ui.text(c, multiItems[i], 15, Ui.FG);
                t.setPadding(dp(4), dp(12), dp(36), dp(12));
                row.addView(t);
                final Glyph g = new Glyph(c, Glyph.CHECK, Ui.BLUE, 0);
                FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER_VERTICAL | Gravity.RIGHT);
                row.addView(g, gp);
                g.setVisibility(multiChecked[i] ? View.VISIBLE : View.INVISIBLE);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        multiChecked[idx] = !multiChecked[idx];
                        g.setVisibility(multiChecked[idx] ? View.VISIBLE : View.INVISIBLE);
                        if (multiL != null) {
                            multiL.onClick(d, idx, multiChecked[idx]);
                        }
                    }
                });
                list.addView(row);
            }
            ScrollView sv = new ScrollView(c);
            sv.addView(list);
            LinearLayout box = new LinearLayout(c);
            box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(Insets.screen(c).y * 5 / 10,
                    dp(48) * multiItems.length)));
            return box;
        }

        private TextView button(final Dialog d, CharSequence label, boolean bold, final DialogInterface.OnClickListener l,
                                final int which) {
            TextView t = Ui.text(c, label, 17, Ui.BLUE);
            t.setGravity(Gravity.CENTER);
            if (bold) {
                t.setTypeface(null, Typeface.BOLD);
            }
            t.setBackground(Ui.pressed(0, Ui.PRESS));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    if (l != null) {
                        l.onClick(d, which);
                    }
                }
            });
            return t;
        }
    }
}
