package com.lumen.launcher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Random;

public class Game2048Activity extends Activity {
    private int[][] g = new int[4][4];
    private int[][] prev;
    private int prevScore;
    private float[][] pop = new float[4][4];
    private int score;
    private boolean won, dead;
    private TextView scoreT, bestT;
    private Board board;
    private final Random rnd = new Random();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = GameUi.screen(this, "2048");
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER);
        scoreT = Ui.text(this, "", 16, Ui.FG);
        bestT = Ui.text(this, "", 16, Ui.FG);
        scoreT.setGravity(Gravity.CENTER);
        bestT.setGravity(Gravity.CENTER);
        top.addView(scoreT, new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(bestT, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(top, GameUi.lp(this, -1, -2, 16, 12, 16, 12));
        board = new Board(this);
        LinearLayout.LayoutParams bp = GameUi.lp(this, -1, 0, 16, 8, 16, 8);
        bp.weight = 1;
        root.addView(board, bp);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.addView(GameUi.button(this, "Undo", false, new View.OnClickListener() {
            @Override public void onClick(View v) { undo(); }
        }), GameUi.lp(this, -2, -2, 6, 0, 6, 0));
        row.addView(GameUi.button(this, "New game", true, new View.OnClickListener() {
            @Override public void onClick(View v) { reset(); }
        }), GameUi.lp(this, -2, -2, 6, 0, 6, 0));
        root.addView(row, GameUi.lp(this, -1, -2, 0, 4, 0, 24));
        reset();
    }

    private void reset() {
        g = new int[4][4];
        score = 0; won = false; dead = false; prev = null;
        spawn(); spawn();
        refresh();
    }

    private void refresh() {
        scoreT.setText("Score\n" + score);
        bestT.setText("Best\n" + Math.max(score, GameUi.best(this, "g2048")));
        board.invalidate();
    }

    private void spawn() {
        int n = 0;
        for (int[] r : g) for (int v : r) if (v == 0) n++;
        if (n == 0) return;
        int k = rnd.nextInt(n);
        for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) {
            if (g[y][x] == 0 && k-- == 0) {
                g[y][x] = rnd.nextInt(10) == 0 ? 4 : 2;
                animatePop(y, x);
            }
        }
    }

    private void animatePop(final int y, final int x) {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(200);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) { pop[y][x] = (Float) va.getAnimatedValue(); board.invalidate(); }
        });
        a.start();
    }

    private void undo() {
        if (prev == null) return;
        g = prev; score = prevScore; prev = null; dead = false;
        refresh();
    }

    /** dir: 0 left, 1 up, 2 right, 3 down. */
    private void move(int dir) {
        if (dead) return;
        int[][] before = new int[4][4];
        for (int y = 0; y < 4; y++) before[y] = g[y].clone();
        int before_s = score;
        boolean moved = false;
        for (int i = 0; i < 4; i++) {
            int[] line = new int[4];
            for (int j = 0; j < 4; j++) line[j] = get(dir, i, j);
            int[] out = new int[4];
            int w = 0; int last = 0;
            for (int j = 0; j < 4; j++) {
                int v = line[j];
                if (v == 0) continue;
                if (last == v) { out[w - 1] = v * 2; score += v * 2; last = 0; mergePop(dir, i, w - 1); }
                else { out[w++] = v; last = v; }
            }
            for (int j = 0; j < 4; j++) {
                if (line[j] != out[j]) moved = true;
                put(dir, i, j, out[j]);
            }
        }
        if (!moved) return;
        prev = before; prevScore = before_s;
        spawn();
        GameUi.saveBest(this, "g2048", score);
        if (!won) {
            for (int[] r : g) for (int v : r) if (v >= 2048) { won = true; Ui.toast(this, "2048! Keep going"); }
        }
        if (!canMove()) { dead = true; Ui.toast(this, "No moves left"); }
        refresh();
    }

    private void mergePop(int dir, int i, int j) {
        int y, x;
        if (dir == 0) { y = i; x = j; } else if (dir == 2) { y = i; x = 3 - j; }
        else if (dir == 1) { y = j; x = i; } else { y = 3 - j; x = i; }
        animatePop(y, x);
    }

    private int get(int dir, int i, int j) {
        switch (dir) {
            case 0: return g[i][j];
            case 2: return g[i][3 - j];
            case 1: return g[j][i];
            default: return g[3 - j][i];
        }
    }

    private void put(int dir, int i, int j, int v) {
        switch (dir) {
            case 0: g[i][j] = v; break;
            case 2: g[i][3 - j] = v; break;
            case 1: g[j][i] = v; break;
            default: g[3 - j][i] = v;
        }
    }

    private boolean canMove() {
        for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) {
            if (g[y][x] == 0) return true;
            if (x < 3 && g[y][x] == g[y][x + 1]) return true;
            if (y < 3 && g[y][x] == g[y + 1][x]) return true;
        }
        return false;
    }

    private final class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float dx, dy;
        Board(Context c) { super(c); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); }

        private int tileColor(int v) {
            boolean m3 = Cfg.a17(getContext());
            if (v == 0) return m3 ? A17Theme.surfaceVariant : Ui.TILE;
            int k = Integer.numberOfTrailingZeros(v);
            if (m3) return A17Theme.hsl(A17Theme.hue + k * 14f, 0.55f, Ui.light ? Math.max(0.35f, 0.88f - k * 0.045f) : Math.min(0.62f, 0.22f + k * 0.04f));
            int[] c = {0, 0xFFEEE4DA, 0xFFEDE0C8, 0xFFF2B179, 0xFFF59563, 0xFFF67C5F, 0xFFF65E3B, 0xFFEDCF72, 0xFFEDCC61, 0xFFEDC850, 0xFFEDC53F, 0xFFEDC22E};
            return k < c.length ? c[k] : 0xFF3C3A32;
        }

        @Override protected void onDraw(Canvas cv) {
            float s = Math.min(getWidth(), getHeight());
            float ox = (getWidth() - s) / 2f, oy = (getHeight() - s) / 2f;
            float gap = Cfg.dp(getContext(), 8);
            float cs = (s - gap * 5) / 4f;
            p.setColor(GameUi.card(getContext()));
            r.set(ox, oy, ox + s, oy + s);
            float br = GameUi.radius(getContext());
            cv.drawRoundRect(r, br, br, p);
            for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) {
                float left = ox + gap + x * (cs + gap), top = oy + gap + y * (cs + gap);
                int v = g[y][x];
                float k = v == 0 ? 1f : 0.8f + 0.2f * pop[y][x];
                float inset = cs * (1f - k) / 2f;
                r.set(left + inset, top + inset, left + cs - inset, top + cs - inset);
                p.setColor(tileColor(v));
                float rad = cs * (Cfg.a17(getContext()) ? 0.3f : 0.12f);
                cv.drawRoundRect(r, rad, rad, p);
                if (v != 0) {
                    boolean dark = v <= 4 && !(Cfg.a17(getContext()) && !Ui.light);
                    p.setColor(Cfg.a17(getContext()) ? A17Theme.onSurface : (dark ? 0xFF776E65 : 0xFFFFFFFF));
                    p.setTextSize(cs * (v < 100 ? 0.42f : v < 1000 ? 0.34f : 0.28f));
                    cv.drawText(String.valueOf(v), r.centerX(), r.centerY() + p.getTextSize() * 0.35f, p);
                }
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN: dx = e.getX(); dy = e.getY(); getParent().requestDisallowInterceptTouchEvent(true); return true;
                case MotionEvent.ACTION_UP:
                    float ax = e.getX() - dx, ay = e.getY() - dy;
                    if (Math.max(Math.abs(ax), Math.abs(ay)) < Cfg.dp(getContext(), 24)) return true;
                    if (Math.abs(ax) > Math.abs(ay)) move(ax < 0 ? 0 : 2); else move(ay < 0 ? 1 : 3);
                    return true;
                default: return true;
            }
        }
    }
}
