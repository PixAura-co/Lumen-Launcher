package com.lumen.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Lumen Calculator: iOS-style round keys, full expressions with brackets, percent and unary minus. */
public class CalculatorActivity extends Activity {

    private final StringBuilder expr = new StringBuilder();
    private TextView shown;
    private TextView result;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Cfg.dp(this, 12), Insets.statusBar(this), Cfg.dp(this, 12), Insets.navBar(this) + Cfg.dp(this, 12));
        result = Ui.text(this, "", 22, 0xFF9E9E9E);
        result.setGravity(Gravity.RIGHT);
        shown = Ui.text(this, "0", 52, Ui.FG);
        shown.setGravity(Gravity.RIGHT | Gravity.BOTTOM);
        shown.setSingleLine(true);
        shown.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
        root.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        root.addView(result);
        root.addView(shown);
        String[][] keys = {
                {"AC", "(", ")", "÷"},
                {"7", "8", "9", "×"},
                {"4", "5", "6", "−"},
                {"1", "2", "3", "+"},
                {"0", ".", "⌫", "="}};
        for (String[] row : keys) {
            LinearLayout r = new LinearLayout(this);
            for (String k : row) {
                r.addView(key(k), new LinearLayout.LayoutParams(0, Cfg.dp(this, 66), 1f));
            }
            root.addView(r);
        }
        setContentView(root);
    }

    private View key(final String k) {
        boolean op0 = "\u00F7\u00D7\u2212+=".contains(k);
        TextView t = Ui.text(this, k, 26, op0 ? 0xFFFFFFFF : Ui.FG);
        t.setGravity(Gravity.CENTER);
        boolean op = "÷×−+=".contains(k);
        boolean fn = "AC()⌫".contains(k) && !op;
        int bg = op ? 0xFFFF9F0A : fn ? (Ui.light ? 0xFFD1D1D6 : 0xFF3A3A3C) : Ui.SURFACE;
        t.setBackground(Ui.rounded(bg, Cfg.dp(this, 33)));
        LinearLayout.LayoutParams m = new LinearLayout.LayoutParams(0, 0);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                press(k);
            }
        });
        FrameWrap w = new FrameWrap(this, t);
        return w;
    }

    /** Wraps a key so it gets a margin around it. */
    private static final class FrameWrap extends android.widget.FrameLayout {
        FrameWrap(android.content.Context c, View inner) {
            super(c);
            int m = Cfg.dp(c, 4);
            setPadding(m, m, m, m);
            addView(inner, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    private void press(String k) {
        if ("AC".equals(k)) {
            expr.setLength(0);
        } else if ("⌫".equals(k)) {
            if (expr.length() > 0) {
                expr.setLength(expr.length() - 1);
            }
        } else if ("=".equals(k)) {
            String v = evaluate();
            if (v != null) {
                expr.setLength(0);
                expr.append(v);
                result.setText("");
            }
            update(false);
            return;
        } else {
            expr.append(k);
        }
        update(true);
    }

    private void update(boolean preview) {
        shown.setText(expr.length() == 0 ? "0" : expr.toString());
        shown.setTextSize(expr.length() > 12 ? 30 : expr.length() > 8 ? 40 : 52);
        if (preview) {
            String v = evaluate();
            result.setText(v == null || v.equals(expr.toString()) ? "" : v);
        }
    }

    private String evaluate() {
        if (expr.length() == 0) {
            return null;
        }
        try {
            double v = new Parser(expr.toString().replace('×', '*').replace('÷', '/').replace('−', '-')).parse();
            if (Double.isNaN(v) || Double.isInfinite(v)) {
                return null;
            }
            if (v == Math.rint(v) && Math.abs(v) < 1e15) {
                return String.valueOf((long) v);
            }
            String s = String.format(java.util.Locale.US, "%.10f", v);
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
            return s;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Recursive-descent parser: + - * / with precedence, brackets, unary minus. */
    private static final class Parser {
        private final String s;
        private int i;

        Parser(String s) {
            this.s = s;
        }

        double parse() {
            double v = expr();
            if (i < s.length()) {
                throw new IllegalArgumentException();
            }
            return v;
        }

        private double expr() {
            double v = term();
            while (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
                char o = s.charAt(i++);
                double t = term();
                v = o == '+' ? v + t : v - t;
            }
            return v;
        }

        private double term() {
            double v = factor();
            while (i < s.length() && (s.charAt(i) == '*' || s.charAt(i) == '/')) {
                char o = s.charAt(i++);
                double t = factor();
                v = o == '*' ? v * t : v / t;
            }
            return v;
        }

        private double factor() {
            if (i < s.length() && s.charAt(i) == '-') {
                i++;
                return -factor();
            }
            if (i < s.length() && s.charAt(i) == '(') {
                i++;
                double v = expr();
                if (i >= s.length() || s.charAt(i) != ')') {
                    throw new IllegalArgumentException();
                }
                i++;
                return v;
            }
            int st = i;
            while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) {
                i++;
            }
            if (st == i) {
                throw new IllegalArgumentException();
            }
            return Double.parseDouble(s.substring(st, i));
        }
    }
}
