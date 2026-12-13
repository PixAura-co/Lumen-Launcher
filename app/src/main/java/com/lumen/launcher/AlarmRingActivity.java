package com.lumen.launcher;

import android.app.Activity;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Full-screen alarm / timer ring screen that shows over the lock screen. */
public class AlarmRingActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private Vibrator vib;
    private float vol = 1f;
    private String id;
    private String kind;
    private String label;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        Ui.refresh(this);
        id = getIntent().getStringExtra("id");
        kind = getIntent().getStringExtra("kind");
        label = getIntent().getStringExtra("label");
        final boolean timer = "timer".equals(kind);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xFF000000);
        root.setPadding(Cfg.dp(this, 24), Insets.statusBar(this) + Cfg.dp(this, 80), Cfg.dp(this, 24), Cfg.dp(this, 48) + Insets.navBar(this));
        TextView what = Ui.text(this, timer ? "Timer" : "Alarm", 18, 0xFF9A9AA0);
        root.addView(what);
        String fmt = Cfg.bool(this, "clock_24h", true) ? "HH:mm" : "h:mm a";
        TextView time = Ui.text(this, new SimpleDateFormat(fmt, Locale.getDefault()).format(new Date()), 72, 0xFFFFFFFF);
        time.setTypeface(android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL));
        time.setPadding(0, Cfg.dp(this, 20), 0, Cfg.dp(this, 10));
        root.addView(time);
        TextView lab = Ui.text(this, label != null && label.length() > 0 ? label : (timer ? "Time's up" : "Wake up"), 22, 0xFFFF9F0A);
        root.addView(lab);
        root.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        if (!timer) {
            TextView snooze = Ui.text(this, "Snooze " + Cfg.sp(this).getInt("clock_snooze", 9) + " min", 20, 0xFFFFFFFF);
            snooze.setGravity(Gravity.CENTER);
            snooze.setBackground(Ui.rounded(0xFF3A3A3C, Cfg.dp(this, 34)));
            snooze.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    long at = System.currentTimeMillis() + Cfg.sp(AlarmRingActivity.this).getInt("clock_snooze", 9) * 60000L;
                    ClockStore.arm(AlarmRingActivity.this, id == null ? "snooze" : id + "s", "snooze", label, at);
                    finish();
                }
            });
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 68));
            sl.bottomMargin = Cfg.dp(this, 16);
            root.addView(snooze, sl);
        }
        TextView stop = Ui.text(this, "Stop", 22, 0xFF000000);
        stop.setGravity(Gravity.CENTER);
        stop.setBackground(Ui.rounded(0xFFFFFFFF, Cfg.dp(this, 34)));
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finish();
            }
        });
        root.addView(stop, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 68)));
        setContentView(root);

        startSound();
        int silence = Cfg.sp(this).getInt("clock_silence", 10);
        main.postDelayed(new Runnable() {
            @Override public void run() {
                finish();
            }
        }, silence * 60000L);
    }

    private void startSound() {
        try {
            String s = Cfg.str(this, "clock_tone", "");
            Uri u = s.length() > 0 ? Uri.parse(s) : RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (u == null) {
                u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            }
            player = new MediaPlayer();
            player.setDataSource(this, u);
            player.setAudioStreamType(AudioManager.STREAM_ALARM);
            player.setLooping(true);
            player.prepare();
            if (Cfg.bool(this, "clock_ramp", true)) {
                vol = 0.1f;
                player.setVolume(vol, vol);
                main.postDelayed(new Runnable() {
                    @Override public void run() {
                        vol = Math.min(1f, vol + 0.1f);
                        if (player != null) {
                            player.setVolume(vol, vol);
                        }
                        if (vol < 1f) {
                            main.postDelayed(this, 3000);
                        }
                    }
                }, 3000);
            }
            player.start();
        } catch (Throwable t) {
            player = null;
        }
        if (Cfg.bool(this, "clock_vibrate", true)) {
            try {
                vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                vib.vibrate(new long[]{0, 700, 500}, 0);
            } catch (Throwable ignored) {
                // no vibrator
            }
        }
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        try {
            if (player != null) {
                player.stop();
                player.release();
            }
        } catch (Throwable ignored) {
            // already released
        }
        try {
            if (vib != null) {
                vib.cancel();
            }
        } catch (Throwable ignored) {
            // none
        }
        super.onDestroy();
    }
}
