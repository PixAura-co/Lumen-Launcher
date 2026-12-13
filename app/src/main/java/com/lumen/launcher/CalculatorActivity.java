package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;

/** Lumen Calculator: standard and scientific keypad, memory, history, unit converter and programmer mode. */
public class CalculatorActivity extends Activity {
    private static final String HIST = "calc_history";
    private final StringBuilder expr = new StringBuilder();
    private TextView shown;
    private TextView result;
    private LinearLayout host;
    private LinearLayout chipRow;
    private int mode;
    private boolean sci;
    private boolean deg = true;
    private double memory;
    private double ans;
    private boolean justEvaluated;
    private int base = 10;
    private long progAcc;
    private String progOp = "";
    private String progIn = "";
    private int unitCat;
    private int unitFrom;
    private int unitTo = 1;
    private String convIn = "1";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        setContentView(shell());
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        deg = Cfg.str(this, "calc_angle", "deg").equals("deg");
        if (host != null) {
            render();
        }
    }

    private View shell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Cfg.dp(this, 12), Insets.statusBar(this) + Cfg.dp(this, 4), Cfg.dp(this, 12), Insets.navBar(this) + Cfg.dp(this, 10));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(pill("History", new View.OnClickListener() {
            @Override public void onClick(View v) {
                history();
            }
        }));
        chipRow = new LinearLayout(this);
        chipRow.setGravity(Gravity.CENTER);
        top.addView(chipRow, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(pill("Settings", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(CalculatorActivity.this, CalcSettingsActivity.class));
            }
        }));
        root.addView(top);
        host = new LinearLayout(this);
        host.setOrientation(LinearLayout.VERTICAL);
        root.addView(host, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private TextView pill(String t, View.OnClickListener l) {
        TextView v = Ui.text(this, t, 14, Ui.BLUE);
        v.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 8), Cfg.dp(this, 10), Cfg.dp(this, 8));
        v.setOnClickListener(l);
        return v;
    }

    private void render() {
        chipRow.removeAllViews();
        String[] names = {"Calculator", "Convert", "Programmer"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView c = Ui.text(this, names[i], 13, i == mode ? 0xFFFFFFFF : Ui.FG);
            c.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 6), Cfg.dp(this, 10), Cfg.dp(this, 6));
            c.setBackground(Ui.rounded(i == mode ? Ui.BLUE : Ui.SURFACE, Cfg.dp(this, 14)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Cfg.dp(this, 3), 0, Cfg.dp(this, 3), 0);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mode = idx;
                    render();
                }
            });
            chipRow.addView(c, lp);
        }
        host.removeAllViews();
        if (mode == 0) {
            calcBody();
        } else if (mode == 1) {
            convBody();
        } else {
            progBody();
        }
    }

    // ============================================================ calculator

    private void display() {
        host.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        result = Ui.text(this, "", 22, 0xFF9E9E9E);
        result.setGravity(Gravity.RIGHT);
        result.setSingleLine(true);
        host.addView(result);
        shown = Ui.text(this, "0", 52, Ui.FG);
        shown.setGravity(Gravity.RIGHT | Gravity.BOTTOM);
        shown.setSingleLine(true);
        shown.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
        host.addView(shown);
    }

    private void calcBody() {
        display();
        refreshShown();
        LinearLayout tools = new LinearLayout(this);
        tools.setGravity(Gravity.CENTER);
        String[] ts = {"⌫", "%", "+/−", sci ? "Basic" : "Scientific"};
        for (String t : ts) {
            tools.addView(keyView(t, 40), new LinearLayout.LayoutParams(0, Cfg.dp(this, 40), 1f));
        }
        host.addView(tools);
        if (sci) {
            String[][] extra = {
                    {"2nd", "sin", "cos", "tan", "ln"},
                    {"MC", "asin", "acos", "atan", "log"},
                    {"M+", "√", "x²", "^", "n!"},
                    {"M-", "π", "e", "Ans", "MR"}};
            for (String[] row : extra) {
                addRow(row, 50);
            }
        }
        String[][] keys = {
                {"AC", "(", ")", "÷"},
                {"7", "8", "9", "×"},
                {"4", "5", "6", "−"},
                {"1", "2", "3", "+"},
                {sci ? (deg ? "Deg" : "Rad") : "Sci", "0", ".", "="}};
        for (String[] row : keys) {
            addRow(row, sci ? 54 : 66);
        }
    }

    private void addRow(String[] row, int h) {
        LinearLayout r = new LinearLayout(this);
        for (String k : row) {
            r.addView(keyView(k, h), new LinearLayout.LayoutParams(0, Cfg.dp(this, h), 1f));
        }
        host.addView(r);
    }

    private View keyView(final String k, int h) {
        boolean op = "÷×−+=".contains(k) && k.length() == 1;
        boolean fn = !op && (k.equals("AC") || k.equals("(") || k.equals(")") || k.length() > 1 && !Character.isDigit(k.charAt(0)) || k.equals("π") || k.equals("e") || k.equals("^") || k.equals("%") || k.equals("⌫") || k.equals("√"));
        TextView t = Ui.text(this, k, k.length() > 3 ? 15 : (h < 60 ? 20 : 26), op ? 0xFFFFFFFF : Ui.FG);
        t.setGravity(Gravity.CENTER);
        int bg = op ? 0xFFFF9F0A : fn ? (Ui.light ? 0xFFD1D1D6 : 0xFF3A3A3C) : Ui.SURFACE;
        t.setBackground(Ui.rounded(bg, Cfg.dp(this, h / 2)));
        LinearLayout.LayoutParams m = new LinearLayout.LayoutParams(0, Cfg.dp(this, h), 1f);
        m.setMargins(Cfg.dp(this, 3), Cfg.dp(this, 3), Cfg.dp(this, 3), Cfg.dp(this, 3));
        t.setLayoutParams(m);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Cfg.bool(CalculatorActivity.this, "calc_haptic", true)) {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                }
                press(k);
            }
        });
        return t;
    }

    private void press(String k) {
        if (k.equals("AC")) {
            expr.setLength(0);
            result.setText("");
            justEvaluated = false;
        } else if (k.equals("⌫")) {
            if (expr.length() > 0) {
                expr.setLength(expr.length() - 1);
            }
        } else if (k.equals("=")) {
            equals();
            return;
        } else if (k.equals("Sci") || k.equals("Scientific")) {
            sci = true;
            render();
            return;
        } else if (k.equals("Basic")) {
            sci = false;
            render();
            return;
        } else if (k.equals("Deg") || k.equals("Rad")) {
            deg = !deg;
            Cfg.putStr(this, "calc_angle", deg ? "deg" : "rad");
            render();
            return;
        } else if (k.equals("2nd")) {
            Ui.toast(this, "Inverse functions are the second row");
            return;
        } else if (k.equals("MC")) {
            memory = 0;
            Ui.toast(this, "Memory cleared");
            return;
        } else if (k.equals("MR")) {
            put(CalcEngine.fmt(memory, 12));
        } else if (k.equals("M+") || k.equals("M-")) {
            try {
                double cur = expr.length() == 0 ? ans : CalcEngine.eval(expr.toString(), deg, ans);
                memory += k.equals("M+") ? cur : -cur;
                Ui.toast(this, "Memory " + CalcEngine.fmt(memory, 10));
            } catch (Throwable t) {
                Ui.toast(this, "Nothing to store");
            }
            return;
        } else if (k.equals("+/−")) {
            if (expr.length() > 0) {
                expr.insert(0, "−(").append(")");
            }
        } else if (k.equals("x²")) {
            expr.append("^2");
        } else if (k.equals("n!")) {
            expr.append("!");
        } else if (k.length() > 1 && Character.isLetter(k.charAt(0)) && !k.equals("Ans")) {
            put(k + "(");
        } else if (k.equals("√")) {
            put("√(");
        } else {
            put(k);
        }
        refreshShown();
    }

    private void put(String s) {
        boolean opKey = s.equals("÷") || s.equals("×") || s.equals("−") || s.equals("+") || s.equals("^") || s.equals("%");
        if (justEvaluated) {
            if (!opKey) {
                expr.setLength(0);
            }
            justEvaluated = false;
        }
        if (opKey && expr.length() == 0 && !s.equals("−")) {
            expr.append("Ans");
        }
        if (opKey && expr.length() > 0 && !s.equals("%") && "÷×−+^".indexOf(expr.charAt(expr.length() - 1)) >= 0 && !s.equals("−")) {
            expr.setLength(expr.length() - 1);
        }
        expr.append(s);
    }

    private String close(String e) {
        int open = 0;
        for (int i = 0; i < e.length(); i++) {
            if (e.charAt(i) == '(') {
                open++;
            } else if (e.charAt(i) == ')') {
                open--;
            }
        }
        StringBuilder sb = new StringBuilder(e);
        while (open-- > 0) {
            sb.append(')');
        }
        return sb.toString();
    }

    private void refreshShown() {
        shown.setText(expr.length() == 0 ? "0" : expr.toString());
        float sp = expr.length() > 14 ? 28 : expr.length() > 9 ? 38 : 52;
        shown.setTextSize(sp);
        if (expr.length() == 0) {
            return;
        }
        try {
            result.setText("= " + CalcEngine.fmt(CalcEngine.eval(close(expr.toString()), deg, ans), digits()));
        } catch (Throwable t) {
            result.setText("");
        }
    }

    private int digits() {
        try {
            return Integer.parseInt(Cfg.str(this, "calc_digits", "10"));
        } catch (Throwable t) {
            return 10;
        }
    }

    private void equals() {
        if (expr.length() == 0) {
            return;
        }
        String e = close(expr.toString());
        try {
            double v = CalcEngine.eval(e, deg, ans);
            String r = CalcEngine.fmt(v, digits());
            addHistory(e + " = " + r);
            ans = v;
            expr.setLength(0);
            expr.append(r.replace('-', '−'));
            justEvaluated = true;
            shown.setText(expr.toString());
            result.setText(e);
        } catch (ArithmeticException x) {
            result.setText(x.getMessage());
        } catch (Throwable x) {
            result.setText("Bad expression");
        }
    }

    private void addHistory(String line) {
        try {
            JSONArray a = new JSONArray(Cfg.str(this, HIST, "[]"));
            JSONArray n = new JSONArray();
            n.put(line);
            int max = 100;
            for (int i = 0; i < a.length() && i < max - 1; i++) {
                n.put(a.getString(i));
            }
            Cfg.putStr(this, HIST, n.toString());
        } catch (Throwable ignored) {
            // history is best effort
        }
    }

    private void history() {
        final java.util.List<String> lines = new java.util.ArrayList<String>();
        try {
            JSONArray a = new JSONArray(Cfg.str(this, HIST, "[]"));
            for (int i = 0; i < a.length(); i++) {
                lines.add(a.getString(i));
            }
        } catch (Throwable ignored) {
            // empty
        }
        if (lines.isEmpty()) {
            Ui.toast(this, "No history yet");
            return;
        }
        CharSequence[] items = lines.toArray(new CharSequence[0]);
        new IosDialog.Builder(this).setTitle("History").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                String l = lines.get(w);
                int eq = l.lastIndexOf(" = ");
                mode = 0;
                render();
                expr.setLength(0);
                expr.append(l.substring(eq + 3).replace('-', '−'));
                justEvaluated = true;
                refreshShown();
            }
        }).setNegativeButton("Clear", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                Cfg.putStr(CalculatorActivity.this, HIST, "[]");
            }
        }).show();
    }

    // ============================================================ converter

    private static final String[] CATS = {"Length", "Mass", "Temperature", "Speed", "Area", "Volume", "Data", "Time"};
    private static final String[][] UNITS = {
            {"Meter", "Kilometer", "Centimeter", "Millimeter", "Mile", "Yard", "Foot", "Inch"},
            {"Kilogram", "Gram", "Milligram", "Pound", "Ounce", "Tonne"},
            {"Celsius", "Fahrenheit", "Kelvin"},
            {"Metre per second", "Kilometre per hour", "Mile per hour", "Knot"},
            {"Square metre", "Square kilometre", "Hectare", "Acre", "Square foot", "Square mile"},
            {"Litre", "Millilitre", "Gallon (US)", "Quart (US)", "Cup (US)", "Cubic metre"},
            {"Byte", "Kilobyte", "Megabyte", "Gigabyte", "Terabyte", "Bit"},
            {"Second", "Minute", "Hour", "Day", "Week", "Millisecond"}};
    private static final double[][] FACTORS = {
            {1, 1000, 0.01, 0.001, 1609.344, 0.9144, 0.3048, 0.0254},
            {1, 0.001, 0.000001, 0.45359237, 0.0283495231, 1000},
            {1, 1, 1},
            {1, 0.277777778, 0.44704, 0.514444444},
            {1, 1e6, 10000, 4046.8564224, 0.09290304, 2589988.110336},
            {1, 0.001, 3.785411784, 0.946352946, 0.2365882365, 1000},
            {1, 1024, 1048576, 1073741824, 1099511627776.0, 0.125},
            {1, 60, 3600, 86400, 604800, 0.001}};

    private double convert(double v) {
        String f = UNITS[unitCat][unitFrom];
        String t = UNITS[unitCat][unitTo];
        if (unitCat == 2) {
            double c = f.equals("Celsius") ? v : f.equals("Fahrenheit") ? (v - 32) * 5 / 9 : v - 273.15;
            return t.equals("Celsius") ? c : t.equals("Fahrenheit") ? c * 9 / 5 + 32 : c + 273.15;
        }
        double base1;
        if (unitCat == 5 && (UNITS[5][unitFrom].equals("Gallon (US)") || UNITS[5][unitFrom].equals("Quart (US)") || UNITS[5][unitFrom].equals("Cup (US)"))) {
            base1 = v * FACTORS[5][unitFrom];
        } else {
            base1 = v * FACTORS[unitCat][unitFrom];
        }
        return base1 / FACTORS[unitCat][unitTo];
    }

    private void convBody() {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        LinearLayout cats = new LinearLayout(this);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        for (int i = 0; i < CATS.length; i++) {
            final int idx = i;
            TextView c = Ui.text(this, CATS[i], 14, i == unitCat ? 0xFFFFFFFF : Ui.FG);
            c.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 8), Cfg.dp(this, 14), Cfg.dp(this, 8));
            c.setBackground(Ui.rounded(i == unitCat ? Ui.BLUE : Ui.SURFACE, Cfg.dp(this, 16)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Cfg.dp(this, 4), Cfg.dp(this, 10), Cfg.dp(this, 4), Cfg.dp(this, 10));
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    unitCat = idx;
                    unitFrom = 0;
                    unitTo = 1;
                    render();
                }
            });
            cats.addView(c, lp);
        }
        hs.addView(cats);
        g.addView(hs);
        final EditText in = new EditText(this);
        in.setText(convIn);
        in.setTextSize(36);
        in.setTextColor(Ui.FG);
        in.setGravity(Gravity.RIGHT);
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        in.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 14)));
        in.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 12), Cfg.dp(this, 16), Cfg.dp(this, 12));
        final TextView out = Ui.text(this, "", 36, Ui.FG);
        out.setGravity(Gravity.RIGHT);
        out.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 14)));
        out.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 12), Cfg.dp(this, 16), Cfg.dp(this, 12));
        final Runnable upd = new Runnable() {
            @Override public void run() {
                try {
                    double v = Double.parseDouble(in.getText().toString());
                    convIn = in.getText().toString();
                    out.setText(CalcEngine.fmt(convert(v), digits()));
                } catch (Throwable t) {
                    out.setText("");
                }
            }
        };
        in.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override public void afterTextChanged(Editable e) {
                upd.run();
            }
        });
        TextView from = unitPicker(true, upd);
        TextView to = unitPicker(false, upd);
        g.addView(from);
        g.addView(in);
        TextView swap = Ui.text(this, "⇅  Swap", 15, Ui.BLUE);
        swap.setGravity(Gravity.CENTER);
        swap.setPadding(0, Cfg.dp(this, 12), 0, Cfg.dp(this, 12));
        swap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int t = unitFrom;
                unitFrom = unitTo;
                unitTo = t;
                render();
            }
        });
        g.addView(swap);
        g.addView(to);
        g.addView(out);
        host.addView(g);
        upd.run();
    }

    private TextView unitPicker(final boolean isFrom, final Runnable upd) {
        TextView t = Ui.text(this, UNITS[unitCat][isFrom ? unitFrom : unitTo] + "  ▾", 17, Ui.BLUE);
        t.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 10), Cfg.dp(this, 6), Cfg.dp(this, 6));
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                CharSequence[] items = new CharSequence[UNITS[unitCat].length];
                for (int i = 0; i < items.length; i++) {
                    items[i] = UNITS[unitCat][i];
                }
                new IosDialog.Builder(CalculatorActivity.this).setTitle(isFrom ? "From" : "To").setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (isFrom) {
                            unitFrom = w;
                        } else {
                            unitTo = w;
                        }
                        render();
                    }
                }).show();
            }
        });
        return t;
    }

    // ============================================================ programmer

    private TextView progShown;
    private TextView progBases;

    private void progBody() {
        host.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        progBases = Ui.text(this, "", 13, Ui.SUB);
        progBases.setGravity(Gravity.RIGHT);
        host.addView(progBases);
        progShown = Ui.text(this, "0", 44, Ui.FG);
        progShown.setGravity(Gravity.RIGHT);
        progShown.setSingleLine(true);
        host.addView(progShown);
        LinearLayout bs = new LinearLayout(this);
        int[] bases = {16, 10, 8, 2};
        String[] bn = {"HEX", "DEC", "OCT", "BIN"};
        for (int i = 0; i < 4; i++) {
            final int bv = bases[i];
            TextView c = Ui.text(this, bn[i], 14, bv == base ? 0xFFFFFFFF : Ui.FG);
            c.setGravity(Gravity.CENTER);
            c.setBackground(Ui.rounded(bv == base ? Ui.BLUE : Ui.SURFACE, Cfg.dp(this, 14)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Cfg.dp(this, 36), 1f);
            lp.setMargins(Cfg.dp(this, 3), Cfg.dp(this, 6), Cfg.dp(this, 3), Cfg.dp(this, 6));
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        long cur = progIn.length() == 0 ? 0 : Long.parseLong(progIn, base);
                        base = bv;
                        progIn = progIn.length() == 0 ? "" : Long.toString(cur, base).toUpperCase(java.util.Locale.US);
                    } catch (Throwable t) {
                        base = bv;
                        progIn = "";
                    }
                    render();
                }
            });
            bs.addView(c, lp);
        }
        host.addView(bs);
        String[][] keys = {
                {"AC", "⌫", "AND", "OR"},
                {"D", "E", "F", "XOR"},
                {"A", "B", "C", "<<"},
                {"7", "8", "9", ">>"},
                {"4", "5", "6", "÷"},
                {"1", "2", "3", "×"},
                {"0", "+", "−", "="}};
        for (String[] row : keys) {
            LinearLayout r = new LinearLayout(this);
            for (final String k : row) {
                boolean ok = k.length() > 1 || !Character.isLetterOrDigit(k.charAt(0)) || Character.digit(k.charAt(0), 16) < base;
                View kv = keyView(k, 48);
                kv.setAlpha(ok ? 1f : 0.3f);
                kv.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        progPress(k);
                    }
                });
                r.addView(kv, new LinearLayout.LayoutParams(0, Cfg.dp(this, 48), 1f));
            }
            host.addView(r);
        }
        progRefresh();
    }

    private void progPress(String k) {
        try {
            if (k.equals("AC")) {
                progIn = "";
                progAcc = 0;
                progOp = "";
            } else if (k.equals("⌫")) {
                if (progIn.length() > 0) {
                    progIn = progIn.substring(0, progIn.length() - 1);
                }
            } else if (k.length() == 1 && Character.digit(k.charAt(0), 16) >= 0) {
                if (Character.digit(k.charAt(0), 16) < base && progIn.length() < 16) {
                    progIn += k;
                }
            } else {
                long cur = progIn.length() == 0 ? (progOp.length() == 0 ? progAcc : 0) : Long.parseLong(progIn, base);
                if (progOp.length() > 0 && (progIn.length() > 0 || k.equals("="))) {
                    cur = apply(progAcc, progOp, cur);
                }
                if (k.equals("=")) {
                    progAcc = cur;
                    progOp = "";
                    progIn = Long.toString(cur, base).toUpperCase(java.util.Locale.US);
                } else {
                    progAcc = cur;
                    progOp = k;
                    progIn = "";
                }
            }
        } catch (ArithmeticException x) {
            progIn = "";
            progOp = "";
            Ui.toast(this, "Cannot divide by zero");
        } catch (Throwable t) {
            progIn = "";
        }
        progRefresh();
    }

    private long apply(long a, String op, long b) {
        if (op.equals("+")) {
            return a + b;
        } else if (op.equals("−")) {
            return a - b;
        } else if (op.equals("×")) {
            return a * b;
        } else if (op.equals("÷")) {
            if (b == 0) {
                throw new ArithmeticException();
            }
            return a / b;
        } else if (op.equals("AND")) {
            return a & b;
        } else if (op.equals("OR")) {
            return a | b;
        } else if (op.equals("XOR")) {
            return a ^ b;
        } else if (op.equals("<<")) {
            return a << b;
        } else if (op.equals(">>")) {
            return a >> b;
        }
        return b;
    }

    private void progRefresh() {
        long v = 0;
        try {
            v = progIn.length() == 0 ? progAcc : Long.parseLong(progIn, base);
        } catch (Throwable ignored) {
            v = 0;
        }
        progShown.setText((progOp.length() > 0 && progIn.length() == 0 ? Long.toString(progAcc, base).toUpperCase(java.util.Locale.US) + " " + progOp : (progIn.length() == 0 ? "0" : progIn)));
        progBases.setText("HEX " + Long.toHexString(v).toUpperCase(java.util.Locale.US) + "\nDEC " + v + "\nOCT " + Long.toOctalString(v) + "\nBIN " + Long.toBinaryString(v));
    }
}
