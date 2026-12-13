package com.lumen.launcher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Random;

public class TicTacToeActivity extends Activity {
    private static final int[][] LINES = {{0,1,2},{3,4,5},{6,7,8},{0,3,6},{1,4,7},{2,5,8},{0,4,8},{2,4,6}};
    private final int[] cell = new int[9]; // 0 empty, 1 X, 2 O
    private final float[] pop = new float[9];
    private int turn = 1;
    private int winLine = -1;
    private boolean over;
    private int mode = 1; // 0 two players, 1 easy, 2 unbeatable
    private int xWins, oWins, draws;
    private TextView status, score, modeBtn;
    private Board board;
    private final Random rnd = new Random();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = GameUi.screen(this, "Tic Tac Toe");
        status = Ui.text(this, "", 18, Ui.FG);
        status.setGravity(android.view.Gravity.CENTER);
        root.addView(status, GameUi.lp(this, -1, -2, 16, 12, 16, 4));
        score = Ui.text(this, "", 14, Ui.SUB);
        score.setGravity(android.view.Gravity.CENTER);
        root.addView(score, GameUi.lp(this, -1, -2, 16, 0, 16, 12));
        board = new Board(this);
        root.addView(board, GameUi.lp(this, -1, 0, 20, 8, 20, 8));
        ((LinearLayout.LayoutParams) board.getLayoutParams()).weight = 1;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER);
        modeBtn = GameUi.button(this, "", false, new View.OnClickListener() {
            @Override public void onClick(View v) { mode = (mode + 1) % 3; xWins = oWins = draws = 0; reset(); }
        });
        row.addView(modeBtn, GameUi.lp(this, -2, -2, 6, 0, 6, 0));
        row.addView(GameUi.button(this, "New game", true, new View.OnClickListener() {
            @Override public void onClick(View v) { reset(); }
        }), GameUi.lp(this, -2, -2, 6, 0, 6, 0));
        root.addView(row, GameUi.lp(this, -1, -2, 0, 4, 0, 24));
        reset();
    }

    private void reset() {
        for (int i = 0; i < 9; i++) { cell[i] = 0; pop[i] = 0; }
        turn = 1; winLine = -1; over = false;
        modeBtn.setText(mode == 0 ? "Two players" : mode == 1 ? "Vs phone: easy" : "Vs phone: hard");
        refresh();
        board.invalidate();
    }

    private void refresh() {
        String you = mode == 0 ? "X" : "You";
        score.setText(you + " " + xWins + "   Draws " + draws + "   " + (mode == 0 ? "O" : "Phone") + " " + oWins);
        if (!over) status.setText(mode == 0 ? (turn == 1 ? "X to play" : "O to play") : (turn == 1 ? "Your move" : "Thinking..."));
    }

    private int winner(int[] c) {
        for (int i = 0; i < 8; i++) {
            int[] l = LINES[i];
            if (c[l[0]] != 0 && c[l[0]] == c[l[1]] && c[l[1]] == c[l[2]]) return c[l[0]];
        }
        return 0;
    }

    private boolean full(int[] c) {
        for (int v : c) if (v == 0) return false;
        return true;
    }

    private void play(int i, int who) {
        cell[i] = who;
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setDuration(220);
        final int idx = i;
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) { pop[idx] = (Float) va.getAnimatedValue(); board.invalidate(); }
        });
        a.start();
        int w = winner(cell);
        if (w != 0) {
            over = true;
            for (int k = 0; k < 8; k++) {
                int[] l = LINES[k];
                if (cell[l[0]] == w && cell[l[1]] == w && cell[l[2]] == w) winLine = k;
            }
            if (w == 1) { xWins++; GameUi.saveBest(this, "ttt_wins", xWins); }
            else oWins++;
            status.setText(mode == 0 ? (w == 1 ? "X wins" : "O wins") : (w == 1 ? "You win" : "Phone wins"));
        } else if (full(cell)) {
            over = true; draws++; status.setText("Draw");
        } else {
            turn = who == 1 ? 2 : 1;
        }
        refresh();
        board.invalidate();
        if (!over && mode != 0 && turn == 2) {
            board.postDelayed(new Runnable() {
                @Override public void run() { if (!over && turn == 2) play(cpu(), 2); }
            }, 380);
        }
    }

    private int cpu() {
        if (mode == 1) {
            // Easy: take a win, otherwise sometimes block, otherwise random.
            int m = findWin(2);
            if (m >= 0) return m;
            m = findWin(1);
            if (m >= 0 && rnd.nextInt(3) > 0) return m;
            int n;
            do { n = rnd.nextInt(9); } while (cell[n] != 0);
            return n;
        }
        int best = -100, move = -1;
        for (int i = 0; i < 9; i++) {
            if (cell[i] != 0) continue;
            cell[i] = 2;
            int s = minimax(false, 0);
            cell[i] = 0;
            if (s > best) { best = s; move = i; }
        }
        return move;
    }

    private int findWin(int who) {
        for (int i = 0; i < 9; i++) {
            if (cell[i] != 0) continue;
            cell[i] = who;
            boolean w = winner(cell) == who;
            cell[i] = 0;
            if (w) return i;
        }
        return -1;
    }

    private int minimax(boolean cpuTurn, int depth) {
        int w = winner(cell);
        if (w == 2) return 10 - depth;
        if (w == 1) return depth - 10;
        if (full(cell)) return 0;
        int best = cpuTurn ? -100 : 100;
        for (int i = 0; i < 9; i++) {
            if (cell[i] != 0) continue;
            cell[i] = cpuTurn ? 2 : 1;
            int s = minimax(!cpuTurn, depth + 1);
            cell[i] = 0;
            best = cpuTurn ? Math.max(best, s) : Math.min(best, s);
        }
        return best;
    }

    private final class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        Board(Context c) { super(c); p.setStrokeCap(Paint.Cap.ROUND); }

        private float side() { return Math.min(getWidth(), getHeight()); }

        @Override protected void onDraw(Canvas cv) {
            float s = side();
            float ox = (getWidth() - s) / 2f, oy = (getHeight() - s) / 2f;
            float cs = s / 3f;
            float gap = Cfg.dp(getContext(), 6);
            boolean m3 = Cfg.a17(getContext());
            for (int i = 0; i < 9; i++) {
                float x = ox + (i % 3) * cs, y = oy + (i / 3) * cs;
                r.set(x + gap, y + gap, x + cs - gap, y + cs - gap);
                p.setStyle(Paint.Style.FILL);
                p.setColor(GameUi.card(getContext()));
                float rad = m3 ? cs * 0.28f : cs * 0.16f;
                cv.drawRoundRect(r, rad, rad, p);
                if (cell[i] == 0) continue;
                float k = pop[i];
                float cx = r.centerX(), cy = r.centerY();
                float u = cs * 0.22f * (0.6f + 0.4f * k);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(cs * 0.09f);
                if (cell[i] == 1) {
                    p.setColor(GameUi.accent(getContext()));
                    cv.drawLine(cx - u, cy - u, cx - u + 2 * u * k, cy - u + 2 * u * k, p);
                    cv.drawLine(cx + u, cy - u, cx + u - 2 * u * k, cy - u + 2 * u * k, p);
                } else {
                    p.setColor(m3 ? A17Theme.onTertiaryContainer : 0xFFFF9F0A);
                    RectF o = new RectF(cx - u, cy - u, cx + u, cy + u);
                    cv.drawArc(o, -90, 360 * k, false, p);
                }
            }
            if (winLine >= 0) {
                int[] l = LINES[winLine];
                float x1 = ox + (l[0] % 3) * cs + cs / 2, y1 = oy + (l[0] / 3) * cs + cs / 2;
                float x2 = ox + (l[2] % 3) * cs + cs / 2, y2 = oy + (l[2] / 3) * cs + cs / 2;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(cs * 0.07f);
                p.setColor(0xFF34C759);
                cv.drawLine(x1, y1, x2, y2, p);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() != MotionEvent.ACTION_UP) return true;
            if (over || (mode != 0 && turn != 1)) return true;
            float s = side();
            float ox = (getWidth() - s) / 2f, oy = (getHeight() - s) / 2f;
            int cx = (int) ((e.getX() - ox) / (s / 3f)), cy = (int) ((e.getY() - oy) / (s / 3f));
            if (cx < 0 || cy < 0 || cx > 2 || cy > 2) return true;
            int i = cy * 3 + cx;
            if (cell[i] == 0) play(i, turn);
            return true;
        }
    }
}
