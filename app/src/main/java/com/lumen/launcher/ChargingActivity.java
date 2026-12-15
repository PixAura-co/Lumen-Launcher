package com.lumen.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Full-screen charging display: big clock, charge ring, voltage, temperature, estimated watts and time to full. */
public class ChargingActivity extends Activity {

    private static final int CAPACITY_MAH = 2000; // Vivo Y621 class battery; shown as an estimate only

    private final Handler h = new Handler(Looper.getMainLooper());
    private RingView ring;
    private TextView clock;
    private TextView line1;
    private TextView line2;
    private TextView alert;
    private Intent last;
    private boolean alerted;
    private int tickN;
    private BroadcastReceiver rx;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            clock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
            // slow drift so a static clock never burns into the screen
            tickN++;
            int step = (tickN / 30) % 4;
            clock.setPadding(Cfg.dp(ChargingActivity.this, step * 10), Cfg.dp(ChargingActivity.this, (step % 2) * 8), 0, 0);
            refresh();
            h.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 0.06f; // window-level dim, needs no permission
        getWindow().setAttributes(lp);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xFF000000);
        root.setPadding(Cfg.dp(this, 20), Insets.statusBar(this) + Cfg.dp(this, 24), Cfg.dp(this, 20),
                Insets.navBar(this) + Cfg.dp(this, 24));
        clock = Ui.text(this, "", 64, 0xFFFFFFFF);
        clock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        root.addView(clock);
        ring = new RingView(this);
        root.addView(ring, new LinearLayout.LayoutParams(Cfg.dp(this, 200), Cfg.dp(this, 200)));
        line1 = Ui.text(this, "", 18, 0xFFFFFFFF);
        line1.setGravity(Gravity.CENTER);
        line1.setPadding(0, Cfg.dp(this, 18), 0, 0);
        root.addView(line1);
        line2 = Ui.text(this, "", 14, 0xFF9E9E9E);
        line2.setGravity(Gravity.CENTER);
        line2.setPadding(0, Cfg.dp(this, 6), 0, 0);
        root.addView(line2);
        alert = Ui.text(this, "", 14, 0xFFFF453A);
        alert.setGravity(Gravity.CENTER);
        alert.setPadding(0, Cfg.dp(this, 14), 0, 0);
        root.addView(alert);
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finish();
            }
        });
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        rx = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                last = i;
            }
        };
        last = registerReceiver(rx, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
        if (rx != null) {
            unregisterReceiver(rx);
            rx = null;
        }
    }

    private void refresh() {
        if (last == null) {
            return;
        }
        int pct = PowerModes.percent(last);
        boolean plugged = PowerModes.plugged(last);
        int mv = last.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
        float temp = last.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        int ma = PowerModes.currentMa();
        boolean estimated = false;
        if (ma < 0) {
            estimated = true;
            ma = last.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == BatteryManager.BATTERY_PLUGGED_AC ? 900 : 450;
        }
        ring.set(pct, plugged ? 0xFF34C759 : 0xFFFFFFFF, pct + "%", plugged ? "Charging" : "On battery");
        if (plugged) {
            float watts = mv / 1000f * ma / 1000f;
            int minutes = pct >= 100 ? 0 : Math.round((100 - pct) / 100f * CAPACITY_MAH / Math.max(100, ma) * 60f * 1.15f);
            line1.setText(String.format(Locale.US, "%.1f W  •  %d mA%s", watts, ma, estimated ? " (est.)" : ""));
            line2.setText(String.format(Locale.US, "%d mV  •  %.1f °C  •  about %dh %02dm to full",
                    mv, temp, minutes / 60, minutes % 60));
        } else {
            line1.setText("Not charging");
            line2.setText(String.format(Locale.US, "%d mV  •  %.1f °C", mv, temp));
        }
        int lim = Integer.parseInt(Cfg.str(this, "charge_alert", "0"));
        if (!plugged) {
            alerted = false;
        } else if (lim > 0 && pct >= lim && !alerted) {
            alerted = true;
            try {
                ((android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE)).vibrate(new long[]{0, 300, 150, 300}, -1);
            } catch (Throwable ignored) {
                // no vibrator
            }
            Ui.toast(this, "Charged to " + pct + "%. You can unplug");
        }
        alert.setText(temp >= 42f ? "Battery is hot. Charging may slow down to protect it." : "");
    }
}
