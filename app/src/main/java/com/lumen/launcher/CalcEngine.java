package com.lumen.launcher;

/** Expression evaluator for Lumen Calculator: + - x / ^ % ! brackets, constants, scientific functions. */
final class CalcEngine {
    private final String s;
    private int p;
    private final boolean deg;
    private final double ans;

    private CalcEngine(String src, boolean deg, double ans) {
        this.s = src;
        this.deg = deg;
        this.ans = ans;
    }

    static double eval(String src, boolean deg, double ans) {
        String t = src.replace('×', '*').replace('÷', '/').replace('−', '-').replace("π", "pi")
                .replace("√", "sqrt").replace(" ", "");
        CalcEngine e = new CalcEngine(t, deg, ans);
        double v = e.expr();
        if (e.p < e.s.length()) {
            throw new IllegalArgumentException("Bad expression");
        }
        return v;
    }

    private boolean eat(char c) {
        if (p < s.length() && s.charAt(p) == c) {
            p++;
            return true;
        }
        return false;
    }

    private double expr() {
        double v = term();
        while (true) {
            if (eat('+')) {
                v += term();
            } else if (eat('-')) {
                v -= term();
            } else {
                return v;
            }
        }
    }

    private double term() {
        double v = power();
        while (true) {
            if (eat('*')) {
                v *= power();
            } else if (eat('/')) {
                double d = power();
                if (d == 0) {
                    throw new ArithmeticException("Cannot divide by zero");
                }
                v /= d;
            } else {
                return v;
            }
        }
    }

    private double power() {
        double v = unary();
        if (eat('^')) {
            return Math.pow(v, power());
        }
        return v;
    }

    private double unary() {
        if (eat('-')) {
            return -unary();
        }
        if (eat('+')) {
            return unary();
        }
        return postfix();
    }

    private double postfix() {
        double v = atom();
        while (true) {
            if (eat('!')) {
                v = fact(v);
            } else if (eat('%')) {
                v = v / 100.0;
            } else {
                return v;
            }
        }
    }

    private static double fact(double v) {
        if (v < 0 || v != Math.floor(v) || v > 170) {
            throw new ArithmeticException("Invalid input");
        }
        double r = 1;
        for (int i = 2; i <= (int) v; i++) {
            r *= i;
        }
        return r;
    }

    private double atom() {
        if (eat('(')) {
            double v = expr();
            eat(')');
            return v;
        }
        int st = p;
        if (p < s.length() && (Character.isDigit(s.charAt(p)) || s.charAt(p) == '.')) {
            while (p < s.length() && (Character.isDigit(s.charAt(p)) || s.charAt(p) == '.')) {
                p++;
            }
            if (p < s.length() && s.charAt(p) == 'E' && p + 1 < s.length()) {
                int q = p + 1;
                if (s.charAt(q) == '-' || s.charAt(q) == '+') {
                    q++;
                }
                if (q < s.length() && Character.isDigit(s.charAt(q))) {
                    p = q;
                    while (p < s.length() && Character.isDigit(s.charAt(p))) {
                        p++;
                    }
                }
            }
            return Double.parseDouble(s.substring(st, p));
        }
        while (p < s.length() && Character.isLetter(s.charAt(p))) {
            p++;
        }
        String n = s.substring(st, p);
        if (n.length() == 0) {
            throw new IllegalArgumentException("Bad expression");
        }
        if (n.equals("pi")) {
            return Math.PI;
        }
        if (n.equals("e")) {
            return Math.E;
        }
        if (n.equals("Ans")) {
            return ans;
        }
        double a;
        if (eat('(')) {
            a = expr();
            eat(')');
        } else {
            a = unary();
        }
        double r = deg ? Math.PI / 180.0 : 1.0;
        if (n.equals("sin")) {
            return Math.sin(a * r);
        } else if (n.equals("cos")) {
            return Math.cos(a * r);
        } else if (n.equals("tan")) {
            return Math.tan(a * r);
        } else if (n.equals("asin")) {
            return Math.asin(a) / r;
        } else if (n.equals("acos")) {
            return Math.acos(a) / r;
        } else if (n.equals("atan")) {
            return Math.atan(a) / r;
        } else if (n.equals("sinh")) {
            return Math.sinh(a);
        } else if (n.equals("cosh")) {
            return Math.cosh(a);
        } else if (n.equals("tanh")) {
            return Math.tanh(a);
        } else if (n.equals("ln")) {
            return Math.log(a);
        } else if (n.equals("log")) {
            return Math.log10(a);
        } else if (n.equals("sqrt")) {
            if (a < 0) {
                throw new ArithmeticException("Invalid input");
            }
            return Math.sqrt(a);
        } else if (n.equals("cbrt")) {
            return Math.cbrt(a);
        } else if (n.equals("abs")) {
            return Math.abs(a);
        } else if (n.equals("exp")) {
            return Math.exp(a);
        }
        throw new IllegalArgumentException("Unknown " + n);
    }

    /** Pretty number: trims zeros, switches to E notation when huge or tiny. */
    static String fmt(double v, int digits) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            throw new ArithmeticException("Invalid input");
        }
        if (v == Math.rint(v) && Math.abs(v) < 1e15) {
            return String.valueOf((long) v);
        }
        java.math.BigDecimal b = new java.math.BigDecimal(v).round(new java.math.MathContext(digits));
        if (Math.abs(v) >= 1e15 || Math.abs(v) < 1e-9) {
            String t = String.format(java.util.Locale.US, "%." + Math.max(1, digits - 1) + "E", v);
            int e = t.indexOf('E');
            String m = t.substring(0, e);
            if (m.contains(".")) {
                m = m.replaceAll("0+$", "").replaceAll("\\.$", "");
            }
            return m + "E" + Integer.parseInt(t.substring(e + 1));
        }
        String t = b.toPlainString();
        if (t.contains(".")) {
            t = t.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return t;
    }
}
