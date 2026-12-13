package com.lumen.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Word Connect: drag across the circle of letters to spell the hidden words. */
public class WordConnectActivity extends Activity {
    private static List<String> dict;
    private static List<String> seeds;

    private int level;
    private String letters;            // shuffled letters shown on the wheel
    private final List<String> targets = new ArrayList<String>();
    private final Set<String> found = new HashSet<String>();
    private final Set<String> valid = new HashSet<String>();
    private final Set<String> bonusFound = new HashSet<String>();
    private final Set<String> hinted = new HashSet<String>();
    private int coins;
    private TextView levelT, coinsT, preview;
    private Slots slots;
    private Wheel wheel;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        load();
        level = GameUi.best(this, "wc_level");
        coins = GameUi.best(this, "wc_coins");
        LinearLayout root = GameUi.screen(this, "Word Connect");
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        levelT = Ui.text(this, "", 16, Ui.FG);
        coinsT = Ui.text(this, "", 16, Ui.FG);
        coinsT.setGravity(Gravity.RIGHT);
        top.addView(levelT, new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(coinsT, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(top, GameUi.lp(this, -1, -2, 24, 6, 24, 6));
        slots = new Slots(this);
        LinearLayout.LayoutParams sp = GameUi.lp(this, -1, 0, 16, 4, 16, 4);
        sp.weight = 1;
        root.addView(slots, sp);
        preview = Ui.text(this, " ", 22, Ui.FG);
        preview.setGravity(Gravity.CENTER);
        preview.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(preview, GameUi.lp(this, -1, -2, 16, 0, 16, 4));
        wheel = new Wheel(this);
        root.addView(wheel, GameUi.lp(this, -1, 250, 16, 0, 16, 4));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.addView(GameUi.button(this, "Shuffle", false, new View.OnClickListener() {
            @Override public void onClick(View v) { shuffle(); }
        }), GameUi.lp(this, -2, -2, 6, 0, 6, 0));
        row.addView(GameUi.button(this, "Hint (10)", true, new View.OnClickListener() {
            @Override public void onClick(View v) { hint(); }
        }), GameUi.lp(this, -2, -2, 6, 0, 6, 0));
        root.addView(row, GameUi.lp(this, -1, -2, 0, 4, 0, 16));
        start();
    }

    private void load() {
        if (dict != null) return;
        dict = new ArrayList<String>();
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("words.txt")));
            String s;
            while ((s = r.readLine()) != null) { s = s.trim(); if (s.length() >= 3) dict.add(s); }
            r.close();
        } catch (Exception ignored) {
        }
        seeds = new ArrayList<String>();
        for (String w : dict) if (w.length() >= 5 && w.length() <= 7 && !w.endsWith("s") ) seeds.add(w);
        // Keep seeds that give enough words; order is fixed so levels are stable.
        List<String> ok = new ArrayList<String>();
        for (String w : seeds) if (subWords(w).size() >= 6) ok.add(w);
        Collections.shuffle(ok, new Random(2027));
        // Easier first: shorter seeds early.
        Collections.sort(ok, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b2) { return a.length() - b2.length(); }
        });
        seeds = ok;
    }

    private static boolean fits(String w, String seed) {
        int[] c = new int[26];
        for (int i = 0; i < seed.length(); i++) c[seed.charAt(i) - 'a']++;
        for (int i = 0; i < w.length(); i++) if (--c[w.charAt(i) - 'a'] < 0) return false;
        return true;
    }

    private static List<String> subWords(String seed) {
        List<String> out = new ArrayList<String>();
        for (String w : dict) if (w.length() <= seed.length() && fits(w, seed)) out.add(w);
        return out;
    }

    private void start() {
        found.clear(); bonusFound.clear(); hinted.clear(); targets.clear(); valid.clear();
        if (seeds.isEmpty()) { Ui.toast(this, "Word list missing"); finish(); return; }
        // Cycle through the seed list so there is always another level.
        int idx = (level * 7) % seeds.size();
        // Longer words as levels climb: step into the later (longer) seeds.
        idx = Math.min(seeds.size() - 1, (level * 37) % seeds.size());
        String seed = seeds.get(idx);
        List<String> all = subWords(seed);
        valid.addAll(all);
        Collections.shuffle(all, new Random(level * 31L + 5));
        int want = Math.min(all.size(), Math.min(9, 4 + level / 3));
        if (!all.isEmpty() && !all.contains(seed)) all.add(0, seed);
        // Always include the full-length word, then fill with a spread of lengths.
        targets.add(seed);
        for (String w : all) { if (targets.size() >= want) break; if (!targets.contains(w)) targets.add(w); }
        Collections.sort(targets, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b2) { return a.length() != b2.length() ? a.length() - b2.length() : a.compareTo(b2); }
        });
        List<Character> cs = new ArrayList<Character>();
        for (char ch : seed.toCharArray()) cs.add(ch);
        Collections.shuffle(cs, new Random(level + 11));
        StringBuilder sb = new StringBuilder();
        for (char ch : cs) sb.append(ch);
        letters = sb.toString();
        head();
        slots.invalidate();
        wheel.invalidate();
    }

    private void head() {
        levelT.setText("Level " + (level + 1));
        coinsT.setText("Coins " + coins + "   Bonus " + bonusFound.size());
    }

    private void shuffle() {
        List<Character> cs = new ArrayList<Character>();
        for (char ch : letters.toCharArray()) cs.add(ch);
        Collections.shuffle(cs);
        StringBuilder sb = new StringBuilder();
        for (char ch : cs) sb.append(ch);
        letters = sb.toString();
        wheel.invalidate();
    }

    private void hint() {
        if (coins < 10) { Ui.toast(this, "You need 10 coins. Find bonus words to earn more."); return; }
        for (String t : targets) {
            if (!found.contains(t)) {
                coins -= 10;
                hinted.add(t);
                saveCoins();
                head();
                slots.invalidate();
                return;
            }
        }
    }

    private void saveCoins() {
        Cfg.sp(this).edit().putInt("game_wc_coins", coins).apply();
    }

    private void submit(String w) {
        if (w.length() < 3) return;
        if (targets.contains(w)) {
            if (found.add(w)) {
                coins += 1;
                preview.setText(w.toUpperCase());
                if (found.size() == targets.size()) {
                    coins += 5;
                    level++;
                    Cfg.sp(this).edit().putInt("game_wc_level", level).apply();
                    saveCoins();
                    Ui.toast(this, "Level complete! +5 coins");
                    wheel.postDelayed(new Runnable() { @Override public void run() { start(); preview.setText(" "); } }, 900);
                }
            } else preview.setText("Already found");
        } else if (valid.contains(w)) {
            if (bonusFound.add(w)) { coins += 2; preview.setText("Bonus: " + w); }
            else preview.setText("Already found");
        } else {
            preview.setText("Not a word");
        }
        saveCoins();
        head();
        slots.invalidate();
    }

    private final class Slots extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        Slots(Context c) { super(c); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); }

        @Override protected void onDraw(Canvas cv) {
            int n = targets.size();
            if (n == 0) return;
            // Words flow in columns by length so shorter words sit together.
            int cols = n > 5 ? 2 : 1;
            int perCol = (n + cols - 1) / cols;
            float colW = getWidth() / (float) cols;
            float cell = Math.min(colW / 8f, getHeight() / (perCol + 0.5f));
            cell = Math.min(cell, Cfg.dp(getContext(), 34));
            float gap = cell * 0.12f;
            boolean m3 = Cfg.a17(getContext());
            for (int i = 0; i < n; i++) {
                String w = targets.get(i);
                int col = i / perCol, rowI = i % perCol;
                float totalW = w.length() * cell;
                float x0 = col * colW + (colW - totalW) / 2f;
                float y0 = rowI * (cell + gap * 2) + gap;
                boolean done = found.contains(w);
                for (int k = 0; k < w.length(); k++) {
                    r.set(x0 + k * cell + gap, y0, x0 + (k + 1) * cell - gap, y0 + cell);
                    boolean shown = done || (hinted.contains(w) && k == 0);
                    p.setColor(shown ? GameUi.accent(getContext()) : GameUi.card(getContext()));
                    float rad = m3 ? cell * 0.4f : cell * 0.2f;
                    cv.drawRoundRect(r, rad, rad, p);
                    if (shown) {
                        p.setColor(GameUi.onAccent(getContext()));
                        p.setTextSize(cell * 0.55f);
                        cv.drawText(String.valueOf(Character.toUpperCase(w.charAt(k))), r.centerX(), r.centerY() + cell * 0.19f, p);
                    }
                }
            }
        }
    }

    private final class Wheel extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final List<Integer> sel = new ArrayList<Integer>();
        private float tx, ty;

        Wheel(Context c) { super(c); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); }

        private float cx() { return getWidth() / 2f; }
        private float cy() { return getHeight() / 2f; }
        private float rad() { return Math.min(getWidth(), getHeight()) / 2f; }
        private float lx(int i) { int n = letters.length(); return cx() + (float) Math.cos(-Math.PI / 2 + i * 2 * Math.PI / n) * rad() * 0.62f; }
        private float ly(int i) { int n = letters.length(); return cy() + (float) Math.sin(-Math.PI / 2 + i * 2 * Math.PI / n) * rad() * 0.62f; }

        @Override protected void onDraw(Canvas cv) {
            if (letters == null) return;
            p.setStyle(Paint.Style.FILL);
            p.setColor(GameUi.card(getContext()));
            cv.drawCircle(cx(), cy(), rad() * 0.98f, p);
            float lr = rad() * 0.2f;
            if (sel.size() > 0) {
                path.reset();
                for (int k = 0; k < sel.size(); k++) {
                    int i = sel.get(k);
                    if (k == 0) path.moveTo(lx(i), ly(i)); else path.lineTo(lx(i), ly(i));
                }
                path.lineTo(tx, ty);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(lr * 0.45f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(GameUi.accent(getContext()));
                p.setAlpha(150);
                cv.drawPath(path, p);
                p.setAlpha(255);
            }
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < letters.length(); i++) {
                boolean on = sel.contains(i);
                p.setColor(on ? GameUi.accent(getContext()) : 0x00000000);
                cv.drawCircle(lx(i), ly(i), lr, p);
                p.setColor(on ? GameUi.onAccent(getContext()) : Ui.FG);
                p.setTextSize(lr * 1.15f);
                cv.drawText(String.valueOf(Character.toUpperCase(letters.charAt(i))), lx(i), ly(i) + lr * 0.4f, p);
            }
        }

        private int hit(float x, float y) {
            float lr = rad() * 0.24f;
            for (int i = 0; i < letters.length(); i++) {
                float dx = x - lx(i), dy = y - ly(i);
                if (dx * dx + dy * dy < lr * lr) return i;
            }
            return -1;
        }

        private String current() {
            StringBuilder sb = new StringBuilder();
            for (int i : sel) sb.append(letters.charAt(i));
            return sb.toString();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            tx = e.getX(); ty = e.getY();
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    sel.clear();
                case MotionEvent.ACTION_MOVE:
                    int h = hit(tx, ty);
                    if (h >= 0) {
                        int at = sel.indexOf(h);
                        if (at < 0) sel.add(h);
                        else if (sel.size() >= 2 && at == sel.size() - 2) sel.remove(sel.size() - 1);
                    }
                    preview.setText(sel.isEmpty() ? " " : current().toUpperCase());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    String w = current();
                    sel.clear();
                    invalidate();
                    submit(w);
                    return true;
                default:
                    return true;
            }
        }
    }
}
