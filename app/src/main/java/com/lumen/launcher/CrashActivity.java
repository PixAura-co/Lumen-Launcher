package com.lumen.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Runs in its own process so it survives the crash it reports. */
public class CrashActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        int p = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(p, p * 2, p, p);
        TextView h = new TextView(this);
        h.setText("Lumen hit an error. Screenshot this page and send it so it can be fixed.");
        h.setTextColor(0xFFFF9F0A);
        h.setTextSize(16);
        root.addView(h);
        ScrollView sv = new ScrollView(this);
        TextView t = new TextView(this);
        t.setText(getIntent().getStringExtra("trace"));
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(10);
        t.setTextIsSelectable(true);
        sv.addView(t);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }
}
