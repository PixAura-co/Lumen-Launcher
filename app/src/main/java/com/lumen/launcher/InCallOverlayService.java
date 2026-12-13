package com.lumen.launcher;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;

/**
 * Lumen's own call screen. Android 4.4 has no API for replacing the system call screen, so this draws a full-screen
 * Lumen call window over it (incoming popup, in-call controls with timer, and a small pill when minimised).
 * Answering uses the headset-button trick and ending uses the telephony service; both can be refused by some phones.
 */
public class InCallOverlayService extends Service {
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private View full;
    private View pill;
    private TextView timerView;
    private TextView pillTimer;
    private String number = "";
    private String name = "";
    private boolean connected;
    private long connectedAt;
    private boolean muted;
    private boolean speaker;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            String t = clock();
            if (timerView != null) {
                timerView.setText(t);
            }
            if (pillTimer != null) {
                pillTimer.setText("In call  " + t);
            }
            main.postDelayed(this, 1000);
        }
    };

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i == null) {
            return START_NOT_STICKY;
        }
        String st = i.getStringExtra("state");
        String n = i.getStringExtra("number");
        if (n != null && n.length() > 0) {
            number = n;
            String found = MsgContacts.lookup(this, n);
            name = found == null ? "" : found;
        }
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(st)) {
            if (number.length() > 0 && Cfg.bool(this, "phone_block", true) && MsgStore.isBlocked(this, number)) {
                endCall();
                return START_NOT_STICKY;
            }
            connected = false;
            show(false);
        } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(st)) {
            if (number.length() == 0) {
                number = Cfg.str(this, "phone_last_dialed", "");
                String found = number.length() == 0 ? null : MsgContacts.lookup(this, number);
                name = found == null ? "" : found;
            }
            if (!connected) {
                connected = true;
                connectedAt = System.currentTimeMillis();
            }
            show(true);
        } else if (TelephonyManager.EXTRA_STATE_IDLE.equals(st)) {
            finishCall();
        }
        return START_NOT_STICKY;
    }

    private boolean allowed() {
        if (!Cfg.bool(this, "phone_overlay", true)) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                return Settings.canDrawOverlays(this);
            } catch (Throwable t) {
                return false;
            }
        }
        return true;
    }

    private String clock() {
        long s = connected ? (System.currentTimeMillis() - connectedAt) / 1000 : 0;
        return String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    private void addWindow(View v, WindowManager.LayoutParams p) {
        try {
            wm.addView(v, p);
        } catch (Throwable first) {
            try {
                p.type = 2002;
                wm.addView(v, p);
            } catch (Throwable second) {
                // overlay not permitted
            }
        }
    }

    private void remove(View v) {
        if (v != null) {
            try {
                wm.removeView(v);
            } catch (Throwable ignored) {
                // already gone
            }
        }
    }

    private void show(boolean inCall) {
        if (!allowed()) {
            return;
        }
        remove(full);
        remove(pill);
        pill = null;
        final int d = Cfg.dp(this, 1);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xFF101014);
        root.setPadding(24 * d, Insets.statusBar(this) + 70 * d, 24 * d, 48 * d + Insets.navBar(this));
        TextView state = Ui.text(this, inCall ? "Lumen Phone" : "Incoming call", 15, 0xFF9A9AA0);
        state.setGravity(Gravity.CENTER);
        root.addView(state);
        AvatarView av = new AvatarView(this);
        av.setName(name.length() > 0 ? name : number);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(110 * d, 110 * d);
        al.topMargin = 30 * d;
        root.addView(av, al);
        TextView nm = Ui.text(this, name.length() > 0 ? name : (number.length() > 0 ? number : "Unknown"), 30, 0xFFFFFFFF);
        nm.setGravity(Gravity.CENTER);
        nm.setPadding(0, 20 * d, 0, 4 * d);
        root.addView(nm);
        if (name.length() > 0) {
            TextView num = Ui.text(this, number, 16, 0xFF9A9AA0);
            num.setGravity(Gravity.CENTER);
            root.addView(num);
        }
        timerView = null;
        if (inCall) {
            timerView = Ui.text(this, clock(), 20, 0xFFFFFFFF);
            timerView.setGravity(Gravity.CENTER);
            timerView.setPadding(0, 12 * d, 0, 0);
            root.addView(timerView);
        }
        root.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        if (inCall) {
            LinearLayout ctl = new LinearLayout(this);
            ctl.setGravity(Gravity.CENTER);
            ctl.addView(circle(muted ? "Muted" : "Mute", muted ? 0xFFFFFFFF : 0xFF2C2C2E, muted ? 0xFF000000 : 0xFFFFFFFF, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    muted = !muted;
                    try {
                        ((AudioManager) getSystemService(AUDIO_SERVICE)).setMicrophoneMute(muted);
                    } catch (Throwable ignored) {
                        // no access
                    }
                    show(true);
                }
            }));
            ctl.addView(circle(speaker ? "Speaker on" : "Speaker", speaker ? 0xFFFFFFFF : 0xFF2C2C2E, speaker ? 0xFF000000 : 0xFFFFFFFF, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    speaker = !speaker;
                    try {
                        ((AudioManager) getSystemService(AUDIO_SERVICE)).setSpeakerphoneOn(speaker);
                    } catch (Throwable ignored) {
                        // no access
                    }
                    show(true);
                }
            }));
            ctl.addView(circle("Hide", 0xFF2C2C2E, 0xFFFFFFFF, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    minimise();
                }
            }));
            root.addView(ctl);
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(76 * d, 76 * d);
            ep.topMargin = 28 * d;
            TextView end = circle("End", 0xFFFF3B30, 0xFFFFFFFF, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    endCall();
                }
            });
            root.addView(end, ep);
        } else {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER);
            row.addView(circle("Decline", 0xFFFF3B30, 0xFFFFFFFF, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    endCall();
                }
            }));
            row.addView(circle("Answer", 0xFF34C759, 0xFFFFFFFF, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    answer();
                }
            }));
            root.addView(row);
        }
        full = root;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                2010, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON, PixelFormat.OPAQUE);
        addWindow(root, p);
        main.removeCallbacks(tick);
        if (inCall) {
            main.post(tick);
        }
    }

    private TextView circle(String label, int bg, int fg, View.OnClickListener l) {
        int d = Cfg.dp(this, 1);
        TextView t = Ui.text(this, label, 13, fg);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.rounded(bg, 40 * d));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(76 * d, 76 * d);
        lp.setMargins(14 * d, 0, 14 * d, 0);
        t.setLayoutParams(lp);
        t.setOnClickListener(l);
        return t;
    }

    private void minimise() {
        remove(full);
        full = null;
        int d = Cfg.dp(this, 1);
        pillTimer = Ui.text(this, "In call  " + clock(), 14, 0xFFFFFFFF);
        pillTimer.setBackground(Ui.rounded(0xFF34C759, 20 * d));
        pillTimer.setPadding(16 * d, 8 * d, 16 * d, 8 * d);
        pillTimer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                remove(pill);
                pill = null;
                pillTimer = null;
                show(true);
            }
        });
        pill = pillTimer;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                2010, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        p.y = Insets.statusBar(this) + 6 * d;
        addWindow(pill, p);
    }

    private void finishCall() {
        main.removeCallbacks(tick);
        remove(full);
        remove(pill);
        full = null;
        pill = null;
        timerView = null;
        pillTimer = null;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.setMicrophoneMute(false);
            am.setSpeakerphoneOn(false);
        } catch (Throwable ignored) {
            // nothing to restore
        }
        muted = false;
        speaker = false;
        connected = false;
        number = "";
        name = "";
        stopSelf();
    }

    private void answer() {
        try {
            Intent down = new Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HEADSETHOOK));
            Intent up = new Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HEADSETHOOK));
            sendOrderedBroadcast(down, "android.permission.CALL_PRIVILEGED");
            sendOrderedBroadcast(up, "android.permission.CALL_PRIVILEGED");
        } catch (Throwable t) {
            Ui.toast(this, "This phone won't let Lumen answer. Use the volume or power key");
            remove(full);
            full = null;
        }
    }

    private void endCall() {
        try {
            TelephonyManager tm = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
            Method gi = Class.forName(tm.getClass().getName()).getDeclaredMethod("getITelephony");
            gi.setAccessible(true);
            Object tel = gi.invoke(tm);
            tel.getClass().getMethod("endCall").invoke(tel);
        } catch (Throwable t) {
            Ui.toast(this, "This phone won't let Lumen end the call. Use the system screen");
            remove(full);
            full = null;
        }
    }

    @Override
    public void onDestroy() {
        main.removeCallbacks(tick);
        remove(full);
        remove(pill);
        super.onDestroy();
    }
}
