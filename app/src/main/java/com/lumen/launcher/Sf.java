package com.lumen.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/** SF Symbols, loaded from assets/sf.txt as flattened path data (M/L/Q/C/Z, y already flipped) and drawn filled. */
final class Sf {
    private Sf() {}

    private static final class Sym {
        float w, h;
        Path path;
    }

    private static Map<String, String[]> raw;
    private static final Map<String, Sym> built = new HashMap<String, Sym>();

    private static synchronized void load(Context c) {
        if (raw != null) {
            return;
        }
        raw = new HashMap<String, String[]>();
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getApplicationContext().getAssets().open("sf.txt"), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length == 4) {
                    raw.put(p[0], p);
                }
            }
            r.close();
        } catch (Throwable ignored) {
            // no symbols: callers fall back
        }
    }

    static synchronized boolean has(Context c, String name) {
        load(c);
        return raw.containsKey(name);
    }

    private static synchronized Sym get(Context c, String name) {
        Sym s = built.get(name);
        if (s != null) {
            return s;
        }
        load(c);
        String[] p = raw.get(name);
        if (p == null) {
            return null;
        }
        s = new Sym();
        s.w = Float.parseFloat(p[1]);
        s.h = Float.parseFloat(p[2]);
        s.path = parse(p[3]);
        built.put(name, s);
        return s;
    }

    private static Path parse(String d) {
        Path path = new Path();
        int i = 0;
        int n = d.length();
        while (i < n) {
            char cmd = d.charAt(i++);
            if (cmd == 'Z') {
                path.close();
                continue;
            }
            int cnt = cmd == 'M' || cmd == 'L' ? 2 : cmd == 'Q' ? 4 : 6;
            float[] v = new float[cnt];
            for (int k = 0; k < cnt; k++) {
                int j = i;
                while (j < n && ",ZMLQC ".indexOf(d.charAt(j)) < 0 && (j == i || d.charAt(j) != '-')) {
                    j++;
                }
                v[k] = Float.parseFloat(d.substring(i, j));
                i = j;
                if (i < n && (d.charAt(i) == ',' || d.charAt(i) == ' ')) {
                    i++;
                }
            }
            switch (cmd) {
                case 'M': path.moveTo(v[0], v[1]); break;
                case 'L': path.lineTo(v[0], v[1]); break;
                case 'Q': path.quadTo(v[0], v[1], v[2], v[3]); break;
                default: path.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]); break;
            }
        }
        return path;
    }

    /** Width and height the symbol takes when drawn with the given size (same scaling as draw), or null. */
    static float[] box(Context c, String name, float size) {
        Sym s = get(c, name);
        if (s == null) {
            return null;
        }
        float k = Math.min(size / s.w, size / s.h);
        return new float[]{s.w * k, s.h * k};
    }

    /** Draws the symbol centred in the box, scaled so its taller side fits `size` times 0.82 (SF symbols have padding). */
    static boolean draw(Context c, Canvas cv, String name, float cx, float cy, float size, int color) {
        Sym s = get(c, name);
        if (s == null) {
            return false;
        }
        float k = Math.min(size / s.w, size / s.h);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        cv.save();
        cv.translate(cx - s.w * k / 2f, cy - s.h * k / 2f);
        cv.scale(k, k);
        cv.drawPath(s.path, p);
        cv.restore();
        return true;
    }

    /** A view showing one symbol, centred and tinted. */
    static final class SymView extends View {
        private String name;
        private int color;
        private float fill = 0.62f;

        SymView(Context c, String name, int color) {
            super(c);
            this.name = name;
            this.color = color;
        }

        SymView fill(float f) {
            fill = f;
            return this;
        }

        void set(String n, int col) {
            name = n;
            color = col;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float s = Math.min(getWidth(), getHeight()) * fill;
            Sf.draw(getContext(), cv, name, getWidth() / 2f, getHeight() / 2f, s, color);
        }
    }
}
