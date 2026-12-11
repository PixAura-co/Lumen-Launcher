package com.lumen.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.Vibrator;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Easter egg: a living Lumen orb. Drag it around, tap to send out rings, tap the orb itself to change its colours. */
public class LumenEggActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(new Egg(this));
    }

    private static final class Ring {
        float x, y, age;
        int color;
    }

    private static final class Egg extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Random rnd = new Random();
        private final List<Ring> rings = new ArrayList<Ring>();
        private static final int[][] PALETTES = {
                {0xFF0A84FF, 0xFFBF5AF2, 0xFF30D5C8}, {0xFFFF375F, 0xFFFF9F0A, 0xFFFFD60A},
                {0xFF30D158, 0xFF64D2FF, 0xFF5E5CE6}, {0xFFFFFFFF, 0xFFFFD60A, 0xFFFF6A00}};
        private int pal;
        private float t;
        private float cx = -1, cy;
        private float vx, vy;
        private boolean drag;

        Egg(Context c) {
            super(c);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float w = getWidth();
            float r = w * 0.2f;
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    drag = Math.hypot(e.getX() - cx, e.getY() - cy) < r * 1.3f;
                    if (drag) {
                        pal = (pal + 1) % PALETTES.length;
                        buzz();
                    }
                    addRing(e.getX(), e.getY());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (drag) {
                        vx = (e.getX() - cx) * 0.4f;
                        vy = (e.getY() - cy) * 0.4f;
                        cx = e.getX();
                        cy = e.getY();
                    } else if (rnd.nextInt(4) == 0) {
                        addRing(e.getX(), e.getY());
                    }
                    return true;
                default:
                    drag = false;
                    return true;
            }
        }

        private void buzz() {
            try {
                ((Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE)).vibrate(18);
            } catch (Throwable ignored) {
                // no vibrator
            }
        }

        private void addRing(float x, float y) {
            Ring g = new Ring();
            g.x = x;
            g.y = y;
            g.color = PALETTES[pal][rnd.nextInt(3)];
            rings.add(g);
            if (rings.size() > 24) {
                rings.remove(0);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (cx < 0) {
                cx = w / 2;
                cy = h / 2;
            }
            t += 0.025f;
            if (!drag) {
                cx += vx;
                cy += vy;
                vx *= 0.95f;
                vy *= 0.95f;
                float r = w * 0.2f;
                if (cx < r || cx > w - r) {
                    vx = -vx;
                    cx = Math.max(r, Math.min(w - r, cx));
                }
                if (cy < r || cy > h - r) {
                    vy = -vy;
                    cy = Math.max(r, Math.min(h - r, cy));
                }
            }
            c.drawColor(0xFF000000);
            int[] cols = PALETTES[pal];
            p.setStyle(Paint.Style.STROKE);
            for (int i = rings.size() - 1; i >= 0; i--) {
                Ring g = rings.get(i);
                g.age += 0.02f;
                if (g.age >= 1f) {
                    rings.remove(i);
                    continue;
                }
                p.setShader(null);
                p.setColor((g.color & 0x00FFFFFF) | ((int) ((1f - g.age) * 200) << 24));
                p.setStrokeWidth(3f + (1f - g.age) * 6f);
                c.drawCircle(g.x, g.y, g.age * w * 0.7f, p);
            }
            p.setStyle(Paint.Style.FILL);
            float r = w * 0.2f;
            for (int i = 0; i < 3; i++) {
                float a = t * (1.2f + i * 0.3f) + i * 2.09f;
                float x = cx + (float) Math.cos(a) * r * 0.45f;
                float y = cy + (float) Math.sin(a * 1.2f) * r * 0.45f;
                p.setShader(new RadialGradient(x, y, r * 1.5f, new int[]{(cols[i] & 0x00FFFFFF) | 0xF0000000, cols[i] & 0x00FFFFFF},
                        null, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, r * 1.4f, p);
            }
            p.setShader(null);
            p.setColor(0x33FFFFFF);
            c.drawCircle(cx - r * 0.3f, cy - r * 0.4f, r * 0.35f, p);
            postInvalidateDelayed(16);
        }
    }
}
