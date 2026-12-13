package com.lumen.launcher;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

/** Lumen Games: built-in offline games, available in every look. */
public class GamesActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    private void game(LinearLayout list, int glyph, int color, String title, String sub, final Class<?> cls) {
        Ui.addTo((LinearLayout) list.getTag(), Ui.row(this, glyph, color, title, sub, new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(GamesActivity.this, cls)); }
        }));
    }

    private void build() {
        LinearLayout list = Ui.page(this, "Games");
        list.addView(Ui.header(this, "Play offline"));
        LinearLayout g = Ui.group(this);
        list.addView(g);
        list.setTag(g);
        game(list, Glyph.GRID, 0xFF5E5CE6, "Tic Tac Toe", "Best: " + GameUi.best(this, "ttt_wins") + " wins", TicTacToeActivity.class);
        game(list, Glyph.SPARK, 0xFFFF9F0A, "2048", "Best score " + GameUi.best(this, "g2048"), Game2048Activity.class);
        game(list, Glyph.COMPASS, 0xFF34C759, "Word Connect", "Level " + (GameUi.best(this, "wc_level") + 1), WordConnectActivity.class);
    }
}
