package com.lumen.launcher;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.telephony.PhoneStateListener;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Three optional overlays in one service, each switchable in Settings:
 *  - iOS status bar with a Dynamic Island (charging, Deep Purge, hotspot, music, new message),
 *  - iOS gesture navigation: home pill, edge-swipe Back, swipe-and-hold for stacked recents,
 *  - the Quick Ball (AssistiveTouch style floating orb).
 * KitKat only allows overlays of type phone/system-error for normal apps, so these need the overlay permission.
 */
public class SystemUiOverlayService extends Service {

    static final String ACTION_APPLY = "com.lumen.launcher.UI_APPLY";
    static final String ACTION_STOP = "com.lumen.launcher.UI_STOP";

    private static volatile boolean running;
    private static SystemUiOverlayService inst;

    static boolean isRunning() {
        return running;
    }

    /** Shows a short message in the Dynamic Island (e.g. "Deep Purge", a new message). Safe from any thread. */
    static void flash(final String text, final int ms) {
        flash(null, text, ms);
    }

    /** Island message with an SF symbol that animates in (plane flies in, others pop). Safe from any thread. */
    static void flash(final String icon, final String text, final int ms) {
        final SystemUiOverlayService s = inst;
        if (s == null) {
            return;
        }
        s.h.post(new Runnable() {
            @Override public void run() {
                s.setFlash(icon, text, ms);
            }
        });
    }

    static final String ISL_NOTIF = "isl_notif";
    static final String ISL_CHARGE = "isl_charge";
    static final String ISL_MUSIC = "isl_music";
    static final String ISL_TORCH = "isl_torch";
    static final String ISL_HOTSPOT = "isl_hotspot";

    private static volatile boolean onHome;
    private static volatile boolean onLock;
    private static volatile boolean onOwn;
    private float gapVis = 1f;

    /** Any other Lumen screen is in front: it hides the system bar too, so ours is transparent over its blur. */
    static void own(boolean b) {
        onOwn = b;
        final SystemUiOverlayService s = inst;
        if (s != null && s.bar != null) {
            s.h.post(new Runnable() {
                @Override public void run() {
                    if (s.bar != null) {
                        s.bar.invalidate();
                    }
                }
            });
        }
    }
    static final String ISL_ALWAYS = "isl_always";
    static final String ISL_LIVE = "isl_live";
    private final java.util.HashMap<String, Long> lastBanner = new java.util.HashMap<String, Long>();

    /** The lock screen is a full-screen window of ours with the system bar hidden, so the bar stays transparent there. */
    static void lock(boolean b) {
        onLock = b;
        final SystemUiOverlayService s = inst;
        if (s != null && s.bar != null) {
            s.h.post(new Runnable() {
                @Override public void run() {
                    if (s.bar != null) {
                        s.bar.invalidate();
                    }
                }
            });
        }
    }

    /** The launcher tells the bar when the home screen is showing, so the bar can show the wallpaper instead of black. */
    static void home(boolean b) {
        onHome = b;
        final SystemUiOverlayService s = inst;
        if (s != null && s.bar != null) {
            s.h.post(new Runnable() {
                @Override public void run() {
                    if (s.bar != null) {
                        s.bar.invalidate();
                    }
                }
            });
        }
    }

    private View banner;

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private StatusBarView bar;
    private WindowManager.LayoutParams barLp;
    private View pill;
    private View edgeL;
    private View edgeR;
    private BallView ball;
    private FrameLayout menu;
    private boolean receivers;
    private String flashText = "";
    private String flashIcon = "";
    private boolean airplane;
    private boolean btOn;
    private int ringer = AudioManager.RINGER_MODE_NORMAL;
    private String alarmText = "";
    private int signal;
    private int pct = 100;
    private boolean charging;
    private boolean wifi;
    private boolean hotspot;
    private String netLabel = "";
    private boolean dataOn = true;
    private final java.util.Map<String, android.graphics.drawable.Drawable> noteIcons = new java.util.HashMap<String, android.graphics.drawable.Drawable>();

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_BATTERY_CHANGED.equals(a)) {
                pct = PowerModes.percent(i);
                int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
                        || PowerModes.plugged(i);
            } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                startTicker();
            } else if (Intent.ACTION_AIRPLANE_MODE_CHANGED.equals(a)) {
                airplane = i.getBooleanExtra("state", false);
                setFlash("airplane", airplane ? "Flight Mode on" : "Flight Mode off", 2200);
            } else if (AudioManager.RINGER_MODE_CHANGED_ACTION.equals(a)) {
                ringer = i.getIntExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_NORMAL);
                setFlash(ringer == AudioManager.RINGER_MODE_NORMAL ? "bell.fill" : ringer == AudioManager.RINGER_MODE_VIBRATE ? "vibrate" : "bell.slash.fill",
                        ringer == AudioManager.RINGER_MODE_NORMAL ? "Ring" : ringer == AudioManager.RINGER_MODE_VIBRATE ? "Vibrate" : "Silent", 2000);
            } else if (android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED.equals(a)) {
                int st = i.getIntExtra(android.bluetooth.BluetoothAdapter.EXTRA_STATE, -1);
                if (st == android.bluetooth.BluetoothAdapter.STATE_ON) {
                    btOn = true;
                    setFlash("bluetooth", "Bluetooth on", 1800);
                } else if (st == android.bluetooth.BluetoothAdapter.STATE_OFF) {
                    btOn = false;
                    setFlash("bluetooth", "Bluetooth off", 1800);
                }
            } else if (android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED.equals(a)
                    || android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(a)) {
                boolean on = android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED.equals(a);
                String nm = "Device";
                try {
                    android.bluetooth.BluetoothDevice dv = i.getParcelableExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE);
                    if (dv != null && dv.getName() != null) {
                        nm = dv.getName();
                    }
                } catch (Throwable ignored) {
                    // no name
                }
                setFlash("bluetooth", (on ? "Connected  " : "Disconnected  ") + nm, 2600);
            }
            poll();
        }
    };

    private final PhoneStateListener psl = new PhoneStateListener() {
        @Override public void onDataConnectionStateChanged(int state, int type) {
            netLabel = labelFor(type);
            if (bar != null) {
                bar.invalidate();
            }
        }

        @Override public void onSignalStrengthsChanged(SignalStrength s) {
            int asu = s.getGsmSignalStrength();
            signal = asu == 99 || asu <= 0 ? 0 : asu < 6 ? 1 : asu < 11 ? 2 : asu < 17 ? 3 : 4;
            if (bar != null) {
                bar.invalidate();
            }
        }
    };

    private boolean wifiOnly() {
        return wifi && !dataOn;
    }

    private static String labelFor(int t) {
        switch (t) {
            case TelephonyManager.NETWORK_TYPE_GPRS:
            case TelephonyManager.NETWORK_TYPE_EDGE:
            case TelephonyManager.NETWORK_TYPE_CDMA:
            case TelephonyManager.NETWORK_TYPE_1xRTT:
                return "E";
            case TelephonyManager.NETWORK_TYPE_UMTS:
            case TelephonyManager.NETWORK_TYPE_EVDO_0:
            case TelephonyManager.NETWORK_TYPE_EVDO_A:
            case TelephonyManager.NETWORK_TYPE_EVDO_B:
                return "3G";
            case TelephonyManager.NETWORK_TYPE_HSDPA:
            case TelephonyManager.NETWORK_TYPE_HSUPA:
            case TelephonyManager.NETWORK_TYPE_HSPA:
                return "H";
            case TelephonyManager.NETWORK_TYPE_HSPAP:
                return "H+";
            case TelephonyManager.NETWORK_TYPE_LTE:
                return "4G";
            default:
                return "";
        }
    }

    private boolean ticking;

    /** Keeps the island live: hotspot, torch, music and timers are re-read every second and a half while the screen is on. */
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            boolean on = true;
            try {
                on = ((android.os.PowerManager) getSystemService(POWER_SERVICE)).isScreenOn();
            } catch (Throwable ignored) {
                // assume on
            }
            if (bar != null && on) {
                poll();
                h.postDelayed(this, 1500);
            } else {
                ticking = false;
            }
        }
    };

    private void startTicker() {
        if (!ticking && bar != null) {
            ticking = true;
            h.postDelayed(ticker, 1500);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        running = true;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? ACTION_APPLY : intent.getAction();
        if (ACTION_STOP.equals(a)) {
            removeAll();
            stopSelf();
            return START_NOT_STICKY;
        }
        apply();
        return START_STICKY;
    }

    // ------------------------------------------------------------------ window plumbing

    private WindowManager.LayoutParams lp(int w, int hgt, int gravity, int x, int y, boolean aboveStatus, int extra) {
        int type = Build.VERSION.SDK_INT >= 26 ? 2038 : (aboveStatus ? 2010 : 2002);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, hgt, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | extra, PixelFormat.TRANSLUCENT);
        p.gravity = gravity;
        p.x = x;
        p.y = y;
        return p;
    }

    private boolean add(View v, WindowManager.LayoutParams p) {
        try {
            wm.addView(v, p);
            return true;
        } catch (Throwable t) {
            if (p.type == 2010) {
                p.type = 2002; // some ROMs refuse system-error windows: sit below the status bar instead
                try {
                    wm.addView(v, p);
                    return true;
                } catch (Throwable ignored) {
                    // give up on this view
                }
            }
            return false;
        }
    }

    private void drop(View v) {
        if (v != null) {
            try {
                wm.removeView(v);
            } catch (Throwable ignored) {
                // not attached
            }
        }
    }

    private void apply() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (!receivers) {
            receivers = true;
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(Intent.ACTION_TIME_TICK);
            f.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction("android.net.wifi.WIFI_AP_STATE_CHANGED");
            f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
            f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
            f.addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED);
            f.addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED);
            f.addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED);
            registerReceiver(rx, f);
            try {
                airplane = android.provider.Settings.System.getInt(getContentResolver(), "airplane_mode_on", 0) == 1;
                android.bluetooth.BluetoothAdapter ba = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
                btOn = ba != null && ba.isEnabled();
                ringer = ((AudioManager) getSystemService(AUDIO_SERVICE)).getRingerMode();
            } catch (Throwable ignored) {
                // keep defaults
            }
            try {
                ((TelephonyManager) getSystemService(TELEPHONY_SERVICE)).listen(psl, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS | PhoneStateListener.LISTEN_DATA_CONNECTION_STATE);
            } catch (Throwable ignored) {
                // no telephony permission or hardware
            }
            LumenNotificationListener.setPostedListener(new LumenNotificationListener.PostedListener() {
                @Override public void onPosted(LumenNotificationListener.Item it) {
                    if (bar != null) {
                        bar.postInvalidate();
                    }
                    if (Cfg.bool(SystemUiOverlayService.this, ISL_NOTIF, true)) {
                        String key = it.pkg + "/" + it.id + "/" + it.tag;
                        long now = android.os.SystemClock.elapsedRealtime();
                        Long last = lastBanner.get(key);
                        if (last != null && now - last < 15000) {
                            return; // progress updates (file transfers) re-post constantly: show once
                        }
                        if ((it.title == null || it.title.length() == 0) && (it.text == null || it.text.length() == 0)) {
                            return;
                        }
                        lastBanner.put(key, now);
                        showBanner(it);
                    }
                }
            });
        }
        boolean wantBar = Cfg.bool(this, Cfg.STATUS_BAR, false);
        boolean wantGest = Cfg.bool(this, Overlays.GESTURES, false);
        boolean wantBall = Cfg.bool(this, Cfg.QUICK_BALL, false);
        if (wantBar && bar == null) {
            bar = new StatusBarView(this);
            LumenNotificationListener.setLiveHook(new Runnable() {
                @Override public void run() {
                    if (bar != null) {
                        bar.refresh();
                    }
                }
            });
            barLp = lp(ViewGroup.LayoutParams.MATCH_PARENT, Insets.statusBar(this) + Cfg.dp(this, 3), Gravity.TOP, 0, 0, true, 0);
            if (!add(bar, barLp)) {
                bar = null;
            }
        } else if (!wantBar && bar != null) {
            drop(bar);
            bar = null;
        }
        startTicker();
        if (wantGest && pill == null) {
            buildGestures();
        } else if (!wantGest && pill != null) {
            drop(pill);
            drop(edgeL);
            drop(edgeR);
            pill = edgeL = edgeR = null;
        }
        if (wantBall && ball == null) {
            ball = new BallView(this);
            WindowManager.LayoutParams p = lp(Cfg.dp(this, 46), Cfg.dp(this, 46), Gravity.TOP | Gravity.LEFT,
                    0, Insets.screen(this).y / 3, false, 0);
            if (!add(ball, p)) {
                ball = null;
            }
        } else if (!wantBall && ball != null) {
            drop(ball);
            ball = null;
        }
        poll();
    }

    private void removeAll() {
        h.removeCallbacks(ticker);
        ticking = false;
        h.removeCallbacks(bannerGone);
        drop(banner);
        drop(bar);
        drop(pill);
        drop(edgeL);
        drop(edgeR);
        drop(ball);
        closeMenu();
        bar = null;
        pill = edgeL = edgeR = null;
        ball = null;
        if (receivers) {
            receivers = false;
            try {
                unregisterReceiver(rx);
                ((TelephonyManager) getSystemService(TELEPHONY_SERVICE)).listen(psl, PhoneStateListener.LISTEN_NONE);
            } catch (Throwable ignored) {
                // already unregistered
            }
            LumenNotificationListener.setPostedListener(null);
        }
    }

    @Override
    public void onDestroy() {
        removeAll();
        running = false;
        inst = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    // ------------------------------------------------------------------ state for the island and bar

    private void poll() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm.getActiveNetworkInfo();
            wifi = ni != null && ni.isConnected() && ni.getType() == ConnectivityManager.TYPE_WIFI;
            hotspot = ClarityController.isHotspotEnabled(this);
            try {
                String na = android.provider.Settings.System.getString(getContentResolver(), "next_alarm_formatted");
                alarmText = na == null ? "" : na;
            } catch (Throwable ignored) {
                alarmText = "";
            }
            try {
                java.lang.reflect.Method gm = ConnectivityManager.class.getDeclaredMethod("getMobileDataEnabled");
                gm.setAccessible(true);
                dataOn = (Boolean) gm.invoke(cm);
            } catch (Throwable ignored) {
                dataOn = true;
            }
            if (netLabel.length() == 0) {
                netLabel = labelFor(((TelephonyManager) getSystemService(TELEPHONY_SERVICE)).getNetworkType());
            }
            musicPlaying = am.isMusicActive();
            if (bar != null) {
                bar.refresh();
            }
        } catch (Throwable ignored) {
            // best effort
        }
    }

    private void setFlash(String icon, String text, int ms) {
        flashStart = android.os.SystemClock.uptimeMillis();
        flashText = text;
        flashIcon = icon == null ? "" : icon;
        if (bar != null) {
            bar.refresh();
        }
        h.removeCallbacks(clearFlash);
        h.postDelayed(clearFlash, ms);
    }

    private final Runnable clearFlash = new Runnable() {
        @Override public void run() {
            flashText = "";
            flashIcon = "";
            if (bar != null) {
                bar.refresh();
            }
        }
    };

    // ------------------------------------------------------------------ what the island can show

    /** One thing the island can show: Face ID, flashlight, hotspot, music, a live activity, charging, a short flash... */
    private static final class Act {
        String kind = "";
        String icon = "";
        String text = "";   // short text inside the pill
        String title = "";  // banner title
        String sub = "";    // banner line under the title
        int color = 0xFFFFFFFF;
        int prio;
        int progress = -1;
        boolean playing;
        String pkg = "";
        android.graphics.Bitmap art;
        java.util.List<String> labels = new java.util.ArrayList<String>();
        java.util.List<Runnable> runs = new java.util.ArrayList<Runnable>();
        Runnable open;
    }

    private final java.util.List<Act> acts = new java.util.ArrayList<Act>();
    private boolean musicPlaying;
    private long flashStart;
    private String bannerKind = "";
    private TextView bannerT1;
    private TextView bannerT2;
    private Sf.SymView bannerPP;
    private android.widget.ImageView bannerArt;

    private android.graphics.drawable.Drawable appIcon(String pkg) {
        android.graphics.drawable.Drawable ic = noteIcons.get(pkg);
        if (ic == null) {
            try {
                ic = getPackageManager().getApplicationIcon(pkg);
                noteIcons.put(pkg, ic);
            } catch (Throwable t) {
                return null;
            }
        }
        return ic;
    }

    private void openIntentSafe(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            // no such screen on this ROM
        }
    }

    private void openPackage(String pkg) {
        try {
            Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
            if (li != null) {
                startActivity(li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        } catch (Throwable ignored) {
            // cannot launch
        }
    }

    private void sendPending(android.app.PendingIntent pi) {
        try {
            if (pi != null) {
                pi.send();
            }
        } catch (Throwable ignored) {
            // expired
        }
    }

    private void mediaKey(int code) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code));
        } catch (Throwable ignored) {
            // no player
        }
    }

    /** Collects everything that is happening right now, most important first. The island shows the first two. */
    private void buildActs() {
        final Context c = this;
        java.util.List<Act> l = new java.util.ArrayList<Act>();

        if (flashText.length() > 0) {
            Act a = new Act();
            boolean face = flashIcon.startsWith("lock");
            boolean ok = flashIcon.equals("lock.open.fill");
            boolean bad = flashText.equals("Try again");
            a.kind = face ? "face" : "flash";
            a.prio = face ? 100 : 90;
            a.icon = flashIcon;
            a.text = flashText;
            a.title = face ? "Face ID" : flashText;
            a.sub = face ? (ok ? "Unlocked" : bad ? "Face not recognised" : "Looking for your face") : "";
            a.color = face ? (ok ? 0xFF34C759 : bad ? 0xFFFF453A : 0xFFFFFFFF)
                    : flashIcon.equals("bluetooth") ? 0xFF0A84FF : flashIcon.equals("airplane") ? 0xFFFF9F0A : 0xFFFFFFFF;
            l.add(a);
        }

        if (LockScreenActivity.Torch.on && Cfg.bool(c, ISL_TORCH, true)) {
            Act a = new Act();
            a.kind = "torch";
            a.prio = 60;
            a.icon = "flashlight.on.fill";
            a.text = "Flashlight";
            a.title = "Flashlight";
            a.sub = "The torch is on";
            a.color = 0xFFFFD60A;
            a.labels.add("Turn off");
            a.runs.add(new Runnable() {
                @Override public void run() {
                    LockScreenActivity.Torch.toggle();
                    if (bar != null) {
                        bar.refresh();
                    }
                }
            });
            a.open = new Runnable() {
                @Override public void run() {
                    openIntentSafe(new Intent(c, NotificationCenterActivity.class).putExtra(NotificationCenterActivity.EXTRA_PANEL, "control"));
                }
            };
            l.add(a);
        }

        if (hotspot && Cfg.bool(c, ISL_HOTSPOT, true)) {
            Act a = new Act();
            a.kind = "hotspot";
            a.prio = 55;
            a.icon = "personalhotspot";
            a.text = "Hotspot";
            a.title = "Personal Hotspot";
            a.sub = "Sharing your connection";
            a.color = 0xFF34C759;
            a.labels.add("Turn off");
            a.runs.add(new Runnable() {
                @Override public void run() {
                    if (!ClarityController.setHotspot(c, false)) {
                        openIntentSafe(ClarityController.tetherSettingsIntent());
                    }
                    poll();
                }
            });
            a.open = new Runnable() {
                @Override public void run() {
                    openIntentSafe(ClarityController.tetherSettingsIntent());
                }
            };
            l.add(a);
        }

        if (Cfg.bool(c, ISL_LIVE, true)) {
            java.util.List<LumenNotificationListener.Item> lv = LumenNotificationListener.live();
            if (!lv.isEmpty()) {
                final LumenNotificationListener.Item it = lv.get(0);
                Act a = new Act();
                a.kind = "live";
                a.prio = 50;
                a.progress = it.progress;
                a.icon = it.progress >= 0 ? "arrow.down.circle.fill" : "timer";
                String ttl = it.title.length() > 18 ? it.title.substring(0, 17) + "." : it.title;
                a.text = it.progress >= 0 ? ttl + " " + it.progress + "%"
                        : (it.text != null && it.text.length() > 0 && it.text.length() < 14 ? it.text : ttl);
                a.title = it.title.length() > 0 ? it.title : it.label;
                a.sub = it.text == null ? "" : it.text;
                a.pkg = it.pkg;
                a.color = 0xFF34C759;
                for (int i = 0; i < it.actionTitles.size(); i++) {
                    final android.app.PendingIntent pi = it.actionIntents.get(i);
                    a.labels.add(it.actionTitles.get(i));
                    a.runs.add(new Runnable() {
                        @Override public void run() {
                            sendPending(pi);
                        }
                    });
                }
                a.open = new Runnable() {
                    @Override public void run() {
                        if (it.intent != null) {
                            sendPending(it.intent);
                        } else {
                            openPackage(it.pkg);
                        }
                    }
                };
                l.add(a);
            }
        }

        if (musicPlaying && Cfg.bool(c, ISL_MUSIC, true)) {
            final LumenNotificationListener.Item mi = LumenNotificationListener.media();
            Act a = new Act();
            a.kind = "music";
            a.prio = 45;
            a.icon = "music.note";
            a.playing = true;
            a.color = 0xFFFF375F;
            a.text = mi != null ? mi.title : "Now Playing";
            a.title = mi != null ? mi.title : "Now Playing";
            a.sub = mi != null && mi.text != null && mi.text.length() > 0 ? mi.text : (mi != null ? mi.label : "Music");
            a.art = mi == null ? null : mi.art;
            a.pkg = mi == null ? "" : mi.pkg;
            a.open = new Runnable() {
                @Override public void run() {
                    if (mi != null && mi.intent != null) {
                        sendPending(mi.intent);
                    } else if (mi != null) {
                        openPackage(mi.pkg);
                    }
                }
            };
            l.add(a);
        }

        if (charging && pct < 100 && Cfg.bool(c, ISL_CHARGE, true)) {
            Act a = new Act();
            a.kind = "charge";
            a.prio = 40;
            a.icon = "bolt.fill";
            a.text = pct + "%";
            a.title = "Charging";
            a.sub = pct + "% charged";
            a.progress = pct;
            a.color = 0xFF34C759;
            a.open = new Runnable() {
                @Override public void run() {
                    openIntentSafe(new Intent(c, BatteryActivity.class));
                }
            };
            l.add(a);
        } else if (pct <= 15 && !charging) {
            Act a = new Act();
            a.kind = "battery";
            a.prio = 35;
            a.icon = "bolt.fill";
            a.text = pct + "%";
            a.title = "Low battery";
            a.sub = pct + "% left";
            a.progress = pct;
            a.color = 0xFFFF453A;
            a.open = new Runnable() {
                @Override public void run() {
                    openIntentSafe(new Intent(c, BatteryActivity.class));
                }
            };
            l.add(a);
        }

        java.util.Collections.sort(l, new java.util.Comparator<Act>() {
            @Override public int compare(Act x, Act y) {
                return y.prio - x.prio;
            }
        });
        acts.clear();
        acts.addAll(l);
    }

    /** True when the percentage is drawn inside the battery: the user's choice, or the phone's own switch. */
    private boolean battPct() {
        int mode = Cfg.sp(this).getInt(Cfg.BATT_PCT, 0);
        if (mode == 1) {
            return true;
        }
        if (mode == 2) {
            return false;
        }
        Boolean v = BatteryPct.read(this);
        return v == null || v.booleanValue();
    }

    // ------------------------------------------------------------------ pull-down curtain

    private final Runnable curtainTimeout = new Runnable() {
        @Override public void run() {
            if (bar != null) {
                bar.releaseCurtain();
            }
        }
    };

    /** The control / notification panel is on screen: fade the curtain away. */
    static void curtainDone() {
        final SystemUiOverlayService s = inst;
        if (s == null) {
            return;
        }
        s.h.postDelayed(new Runnable() {
            @Override public void run() {
                if (s.bar != null) {
                    s.bar.releaseCurtain();
                }
            }
        }, 80);
    }

    // ------------------------------------------------------------------ status bar + island

    private final class StatusBarView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final RectF r2 = new RectF();
        private final android.graphics.Path path = new android.graphics.Path();
        private final android.graphics.Matrix mx = new android.graphics.Matrix();
        private final RectF pillR = new RectF();
        private final RectF subR = new RectF();
        private float downY;
        private float downX;

        // what the island shows, and the animated geometry it is drawn with
        Act pa;
        Act sa;
        private Act lastSa;
        private String paKey = "";
        private float pl;
        private float pr;
        private float sl;
        private float subVis;
        private float contentFade = 1f;
        private boolean geoInit;

        // pull-down curtain
        private boolean pulling;
        private boolean holding;
        private float pullY;
        private float holdY;
        private float holdAlpha = 1f;
        private boolean pullRight;

        private android.graphics.Bitmap shaderBmp;
        private android.graphics.BitmapShader shader;

        StatusBarView(Context c) {
            super(c);
        }

        private boolean showPctNow = true;

        void refresh() {
            showPctNow = battPct();
            buildActs();
            Act n1 = acts.size() > 0 ? acts.get(0) : null;
            Act n2 = acts.size() > 1 ? acts.get(1) : null;
            String key = n1 == null ? "" : n1.kind + "|" + n1.icon + "|" + n1.text;
            if (!key.equals(paKey)) {
                paKey = key;
                contentFade = 0f;
            }
            pa = n1;
            sa = n2;
            if (n2 != null) {
                lastSa = n2;
            }
            updateBanner();
            invalidate();
        }

        private void setDark(boolean dark) {
            if (dark) {
                p.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFF000000, android.graphics.PorterDuff.Mode.SRC_IN));
            } else {
                p.setColorFilter(null);
            }
        }

        private String fit(String s, float max) {
            if (max <= 0) {
                return "";
            }
            if (p.measureText(s) <= max) {
                return s;
            }
            while (s.length() > 1 && p.measureText(s + "…") > max) {
                s = s.substring(0, s.length() - 1);
            }
            return s.length() <= 1 ? "" : s + "…";
        }

        private float easeOutBack(float t) {
            float c1 = 1.4f;
            float x = t - 1f;
            return 1f + (c1 + 1f) * x * x * x + c1 * x * x;
        }

        private void drawIconAt(Canvas cv, String name, float cx, float cy, float size, int color) {
            if (size <= 0.5f) {
                return;
            }
            if (name.equals("bluetooth")) {
                android.graphics.Path bt = new android.graphics.Path();
                float k = size * 0.5f;
                bt.moveTo(cx - 0.55f * k, cy - 0.45f * k);
                bt.lineTo(cx + 0.5f * k, cy + 0.5f * k);
                bt.lineTo(cx, cy + k);
                bt.lineTo(cx, cy - k);
                bt.lineTo(cx + 0.5f * k, cy - 0.5f * k);
                bt.lineTo(cx - 0.55f * k, cy + 0.45f * k);
                Paint.Style st = p.getStyle();
                float sw = p.getStrokeWidth();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(size * 0.1f + 0.6f);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(color);
                cv.drawPath(bt, p);
                p.setStyle(st);
                p.setStrokeWidth(sw);
            } else if (name.equals("vibrate")) {
                Sf.draw(getContext(), cv, "iphone.gen3", cx, cy, size, color);
                Paint.Style st = p.getStyle();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(size * 0.08f + 0.5f);
                p.setColor(color);
                cv.drawLine(cx - size * 0.62f, cy - size * 0.22f, cx - size * 0.62f, cy + size * 0.22f, p);
                cv.drawLine(cx + size * 0.62f, cy - size * 0.22f, cx + size * 0.62f, cy + size * 0.22f, p);
                p.setStyle(st);
            } else {
                Sf.draw(getContext(), cv, name, cx, cy, size, color);
            }
        }

        /** Album art as a rounded square, cropped to fill. */
        private void drawArt(Canvas cv, android.graphics.Bitmap b, float cx, float cy, float half, int al) {
            if (b == null || b.isRecycled() || b.getWidth() == 0 || b.getHeight() == 0) {
                return;
            }
            if (b != shaderBmp) {
                shaderBmp = b;
                shader = new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
            }
            float sc = (half * 2f) / Math.min(b.getWidth(), b.getHeight());
            mx.reset();
            mx.postScale(sc, sc);
            mx.postTranslate(cx - b.getWidth() * sc / 2f, cy - b.getHeight() * sc / 2f);
            shader.setLocalMatrix(mx);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setAlpha(al);
            p.setShader(shader);
            r2.set(cx - half, cy - half, cx + half, cy + half);
            cv.drawRoundRect(r2, half * 0.42f, half * 0.42f, p);
            p.setShader(null);
        }

        /** Face ID glyph: scanning frame with a sweep, a green check on success, a red shake on failure. */
        private void drawFace(Canvas cv, float cx, float cy, float s, Act a, long now, int al) {
            boolean ok = a.icon.equals("lock.open.fill");
            boolean bad = a.text.equals("Try again");
            float el = Math.max(0, now - flashStart);
            int rgb = ok ? 0x34C759 : bad ? 0xFF453A : 0xFFFFFF;
            int col = (al << 24) | rgb;
            Paint.Style st = p.getStyle();
            float sw = p.getStrokeWidth();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(Math.max(1.2f, s * 0.085f));
            p.setColor(col);
            cv.save();
            float t = Math.min(1f, el / 330f);
            if (bad) {
                float dx = (float) Math.sin(el / 24.0) * s * 0.12f * (1f - Math.min(1f, el / 650f));
                cv.translate(dx, 0);
            } else if (ok) {
                float k = 1f + 0.14f * (float) Math.sin(t * Math.PI);
                cv.scale(k, k, cx, cy);
            } else {
                float k = 1f + 0.05f * (float) Math.sin(now / 120.0);
                cv.scale(k, k, cx, cy);
            }
            float half = s * 0.5f;
            float len = s * 0.21f;
            float cr = s * 0.14f;
            path.reset();
            for (int ix = -1; ix <= 1; ix += 2) {
                for (int iy = -1; iy <= 1; iy += 2) {
                    path.moveTo(cx + ix * half, cy + iy * (half - len));
                    path.lineTo(cx + ix * half, cy + iy * (half - cr));
                    path.quadTo(cx + ix * half, cy + iy * half, cx + ix * (half - cr), cy + iy * half);
                    path.lineTo(cx + ix * (half - len), cy + iy * half);
                }
            }
            cv.drawPath(path, p);
            float faceA = ok ? (1f - t) : 1f;
            if (faceA > 0.02f) {
                p.setColor(((int) (al * faceA) << 24) | rgb);
                cv.drawLine(cx - s * 0.2f, cy - s * 0.2f, cx - s * 0.2f, cy - s * 0.07f, p);
                cv.drawLine(cx + s * 0.2f, cy - s * 0.2f, cx + s * 0.2f, cy - s * 0.07f, p);
                path.reset();
                path.moveTo(cx, cy - s * 0.1f);
                path.lineTo(cx, cy + s * 0.1f);
                path.lineTo(cx - s * 0.07f, cy + s * 0.1f);
                cv.drawPath(path, p);
                path.reset();
                path.moveTo(cx - s * 0.2f, cy + s * 0.2f);
                path.quadTo(cx, cy + s * 0.37f, cx + s * 0.2f, cy + s * 0.2f);
                cv.drawPath(path, p);
            }
            if (!ok && !bad) {
                float sy = cy + (float) Math.sin(now / 260.0) * s * 0.36f;
                p.setColor(((int) (al * 0.55f) << 24) | 0xFFFFFF);
                cv.drawLine(cx - s * 0.34f, sy, cx + s * 0.34f, sy, p);
            }
            if (ok) {
                float x0 = cx - s * 0.26f;
                float y0 = cy + s * 0.02f;
                float x1 = cx - s * 0.06f;
                float y1 = cy + s * 0.22f;
                float x2 = cx + s * 0.28f;
                float y2 = cy - s * 0.2f;
                float l1 = (float) Math.hypot(x1 - x0, y1 - y0);
                float l2 = (float) Math.hypot(x2 - x1, y2 - y1);
                float run = t * (l1 + l2);
                p.setColor(col);
                path.reset();
                path.moveTo(x0, y0);
                if (run <= l1) {
                    float f = run / l1;
                    path.lineTo(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f);
                } else {
                    float f = (run - l1) / l2;
                    path.lineTo(x1, y1);
                    path.lineTo(x1 + (x2 - x1) * f, y1 + (y2 - y1) * f);
                }
                cv.drawPath(path, p);
            }
            cv.restore();
            p.setStyle(st);
            p.setStrokeWidth(sw);
        }

        /** The icon at the left of a pill, or the whole content of the small circle. */
        private void drawActIcon(Canvas cv, Act a, float cx, float cy, float size, int al, long now, float d) {
            if (size <= 0.5f || al <= 2) {
                return;
            }
            if (a.kind.equals("face")) {
                drawFace(cv, cx, cy, size * 1.05f, a, now, al);
            } else if (a.kind.equals("music") && a.art != null) {
                drawArt(cv, a.art, cx, cy, size * 0.58f, al);
            } else if (a.kind.equals("music") && a.pkg.length() > 0 && appIcon(a.pkg) != null) {
                android.graphics.drawable.Drawable ic = appIcon(a.pkg);
                ic.setBounds((int) (cx - size * 0.55f), (int) (cy - size * 0.55f), (int) (cx + size * 0.55f), (int) (cy + size * 0.55f));
                ic.setAlpha(al);
                ic.draw(cv);
                ic.setAlpha(255);
            } else {
                float ox = a.icon.equals("airplane") ? (1f - Math.min(1f, contentFade)) * -26 * d : 0f;
                drawIconAt(cv, a.icon, cx + ox, cy, a.icon.equals("airplane") ? size : size * 0.95f, (al << 24) | (a.color & 0xFFFFFF));
            }
        }

        private float wantWidth(Act a, float d) {
            p.setTypeface(Typeface.DEFAULT);
            p.setTextSize(11 * d);
            float tw = p.measureText(a.text);
            return 10 * d + 21 * d + tw + 10 * d + (a.kind.equals("music") ? 22 * d : 0);
        }

        private void pillContent(Canvas cv, Act a, float l, float rr, float cy, float base, float d, float alpha, long now) {
            float pw = rr - l;
            if (pw < 22 * d || alpha <= 0.02f) {
                return;
            }
            int al = (int) (255 * Math.min(1f, alpha));
            float pad = 10 * d;
            boolean wide = pw >= 60 * d;
            float ix = wide ? l + pad + 8 * d : (l + rr) / 2f;
            float pop = Math.max(0.01f, easeOutBack(Math.min(1f, contentFade)));
            drawActIcon(cv, a, ix, cy, 15 * d * pop, al, now, d);
            if (wide) {
                float tx0 = ix + 8 * d + 5 * d;
                boolean music = a.kind.equals("music");
                float tEnd = rr - pad - (music ? 22 * d : 0);
                if (a.text.length() > 0 && tEnd - tx0 > 10 * d) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor((al << 24) | 0xFFFFFF);
                    p.setTypeface(Typeface.DEFAULT);
                    p.setTextSize(11 * d);
                    p.setTextAlign(Paint.Align.LEFT);
                    cv.drawText(fit(a.text, tEnd - tx0), tx0, base - 1 * d, p);
                }
                if (music) {
                    float ph = now / 110f;
                    p.setStyle(Paint.Style.FILL);
                    p.setColor((al << 24) | 0xFF375F);
                    for (int i = 0; i < 4; i++) {
                        float bh = (2 + 6 * (0.5f + 0.5f * (float) Math.sin(ph + i * 1.3f))) * d;
                        float x = rr - pad - 14 * d + i * 4.5f * d;
                        r2.set(x - 1.4f * d, cy - bh, x + 1.4f * d, cy + bh);
                        cv.drawRoundRect(r2, 1.4f * d, 1.4f * d, p);
                    }
                }
                if (a.progress >= 0 && !a.kind.equals("charge") && !a.kind.equals("battery")) {
                    float bl = l + 14 * d;
                    float br = rr - 14 * d;
                    float by2 = cy + (pillR.height() / 2f) - 4 * d;
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0x44FFFFFF);
                    r2.set(bl, by2 - 1 * d, br, by2 + 1 * d);
                    cv.drawRoundRect(r2, d, d, p);
                    p.setColor(0xFF34C759);
                    r2.set(bl, by2 - 1 * d, bl + (br - bl) * a.progress / 100f, by2 + 1 * d);
                    cv.drawRoundRect(r2, d, d, p);
                }
            }
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            float d = getResources().getDisplayMetrics().density;
            // Everything is laid out inside the real status bar height. While the pull-down curtain is open this window
            // is taller than the bar, and sizing from getHeight() was what stretched the island and moved the clock.
            float h2 = Math.min(getHeight(), Insets.statusBar(getContext()) + 3 * d);
            float cy = h2 / 2f;
            float base = cy + 5 * d;
            long now = android.os.SystemClock.uptimeMillis();
            boolean animating = false;
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            boolean dark = onOwn && !onHome && !onLock && Ui.light;
            setDark(dark);
            if (onOwn && !onHome && !onLock) {
                // transparent: the page underneath draws a progressive blur behind the clock and icons
            } else if (onHome || onLock) {
                // Our own windows hide the system bar, so nothing needs covering: stay transparent with a soft scrim.
                p.setShader(new android.graphics.LinearGradient(0, 0, 0, h2, 0x40000000, 0x00000000, android.graphics.Shader.TileMode.CLAMP));
                cv.drawRect(0, 0, w, h2, p);
                p.setShader(null);
            } else {
                p.setColor(0xFF000000);
                cv.drawRect(0, 0, w, h2, p);
            }

            // time
            p.setColor(0xFFFFFFFF);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            p.setTextSize(14 * d);
            p.setTextAlign(Paint.Align.LEFT);
            String time = new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(getContext()) ? "HH:mm" : "h:mm", Locale.getDefault()).format(new Date());
            float timeW = p.measureText("00:00");
            cv.drawText(time, 14 * d, base, p);
            float leftEnd = 14 * d + timeW;

            // battery: iOS 27 style, a solid body with the percentage cut into it
            boolean showPct = showPctNow;
            float bw = 27 * d;
            float bh = 12.5f * d;
            float nubW = 1.8f * d;
            float bodyR = w - 11 * d - nubW - 0.8f * d;
            float bodyL = bodyR - bw;
            float by = cy - bh / 2f;
            int level = Math.max(0, Math.min(100, pct));
            int fillCol = PowerModes.saverActive(getContext()) && !charging ? 0xFFFF9F0A : charging ? 0xFF34C759 : (pct <= 20 ? 0xFFFF453A : 0xFFFFFFFF);
            float rad = 4.2f * d;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x4DFFFFFF);
            r.set(bodyL, by, bodyR, by + bh);
            cv.drawRoundRect(r, rad, rad, p);
            float fw = bw * level / 100f;
            if (fw > 0.5f) {
                p.setColor(fillCol);
                cv.save();
                path.reset();
                path.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
                cv.clipPath(path);
                cv.drawRect(bodyL, by, bodyL + fw, by + bh, p);
                cv.restore();
            }
            p.setColor(0x80FFFFFF);
            r2.set(bodyR + 0.8f * d, by + 3.6f * d, bodyR + 0.8f * d + nubW, by + bh - 3.6f * d);
            cv.drawRoundRect(r2, 1f * d, 1f * d, p);
            float cursor = bodyL - 6 * d;
            if (showPct) {
                setDark(false);
                p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                p.setTextSize(9.2f * d);
                p.setTextAlign(Paint.Align.CENTER);
                String ps = String.valueOf(pct);
                float tx = (bodyL + bodyR) / 2f;
                float ty = cy + 3.3f * d;
                cv.save();
                cv.clipRect(bodyL, by, bodyL + fw, by + bh);
                p.setColor(dark ? 0xFFFFFFFF : 0xFF000000);
                cv.drawText(ps, tx, ty, p);
                cv.restore();
                cv.save();
                cv.clipRect(bodyL + fw, by, bodyR, by + bh);
                p.setColor(dark ? 0xFF000000 : 0xFFFFFFFF);
                cv.drawText(ps, tx, ty, p);
                cv.restore();
                setDark(dark);
            }
            if (charging) {
                float bxc = showPct ? bodyL - 4.5f * d : (bodyL + bodyR) / 2f;
                float byc = cy;
                float bs = showPct ? 0.62f : 1f;
                android.graphics.Path bolt = new android.graphics.Path();
                bolt.moveTo(bxc + 1.6f * d * bs, byc - 4.6f * d * bs);
                bolt.lineTo(bxc - 2.8f * d * bs, byc + 0.6f * d * bs);
                bolt.lineTo(bxc - 0.2f * d * bs, byc + 0.6f * d * bs);
                bolt.lineTo(bxc - 1.4f * d * bs, byc + 4.6f * d * bs);
                bolt.lineTo(bxc + 2.8f * d * bs, byc - 0.8f * d * bs);
                bolt.lineTo(bxc + 0.2f * d * bs, byc - 0.8f * d * bs);
                bolt.close();
                if (showPct) {
                    p.setColor(0xFF34C759);
                    cursor -= 5 * d;
                } else {
                    setDark(false);
                    p.setColor(dark ? 0xFFFFFFFF : 0xFF000000);
                }
                p.setStyle(Paint.Style.FILL);
                cv.drawPath(bolt, p);
                setDark(dark);
            }

            // signal, network label, wifi: dark ink on light pages, white on dark ones
            final int fg = dark ? 0xFF000000 : 0xFFFFFFFF;
            final int fgDim = dark ? 0x55000000 : 0x55FFFFFF;
            final int fgDim2 = dark ? 0x66000000 : 0x66FFFFFF;
            float sx = cursor;
            if (airplane) {
                Sf.draw(getContext(), cv, "airplane", sx - 8 * d, by + bh / 2f, 17 * d, fg);
                sx -= 22 * d;
            } else {
                if (wifi) {
                    float[] wb = Sf.box(getContext(), "wifi", 15.5f * d);
                    float wh = wb == null ? 11 * d : wb[1];
                    Sf.draw(getContext(), cv, "wifi", sx - 9 * d, by + bh - wh / 2f - 0.3f * d, 15.5f * d, fg);
                    sx -= 20 * d;
                }
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) {
                    p.setColor(i < signal ? fg : fgDim);
                    float bh2 = (3 + i * 2.6f) * d;
                    float x = sx - (3 - i) * 4.4f * d - 3 * d;
                    r.set(x, by + bh - bh2, x + 3 * d, by + bh);
                    cv.drawRoundRect(r, 1f * d, 1f * d, p);
                }
                float nx = sx - 4 * 4.4f * d - 4 * d;
                if (netLabel.length() > 0 && !wifiOnly()) {
                    p.setTextSize(9.5f * d);
                    p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                    p.setTextAlign(Paint.Align.RIGHT);
                    p.setColor(dataOn ? fg : fgDim2);
                    cv.drawText(netLabel, nx, base - 1 * d, p);
                    float tw = p.measureText(netLabel);
                    if (!dataOn) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(1.2f * d);
                        cv.drawLine(nx - tw, by + bh, nx, by + 2 * d, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                }
                sx = nx - (netLabel.length() > 0 && !wifiOnly() ? p.measureText(netLabel) + 6 * d : 2 * d);
            }
            // extras: silent / vibrate, bluetooth, hotspot, alarm
            float ex = sx - 2 * d;
            String[] extras = new String[4];
            int en = 0;
            if (ringer == AudioManager.RINGER_MODE_SILENT) extras[en++] = "bell.slash.fill";
            else if (ringer == AudioManager.RINGER_MODE_VIBRATE) extras[en++] = "vibrate";
            if (btOn) extras[en++] = "bluetooth";
            if (hotspot) extras[en++] = "personalhotspot";
            if (alarmText.length() > 0) extras[en++] = "stopwatch.fill";
            for (int k = 0; k < en; k++) {
                drawIconAt(cv, extras[k], ex - 6 * d, by + bh / 2f, 12 * d, fg);
                ex -= 15 * d;
            }
            float rightMin = ex;

            // missed notifications, left of the island
            float ix = leftEnd + 5 * d;
            float limit = (w - 88 * d) / 2f - 8 * d;
            java.util.List<LumenNotificationListener.Item> ns = LumenNotificationListener.snapshot();
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            int drawn = 0;
            for (LumenNotificationListener.Item it : ns) {
                if (it.ongoing || !seen.add(it.pkg)) {
                    continue;
                }
                if (ix + 14 * d > limit) {
                    break;
                }
                android.graphics.drawable.Drawable ic = appIcon(it.pkg);
                if (ic == null) {
                    continue;
                }
                ic.setBounds((int) ix, (int) (cy - 6 * d), (int) (ix + 12 * d), (int) (cy + 6 * d));
                ic.draw(cv);
                ix += 16 * d;
                drawn++;
            }
            float leftBound = drawn > 0 ? ix - 2 * d : leftEnd + 4 * d;
            setDark(false);

            // ---- dynamic island: sized to its content, splits in two when two things are happening
            float half = Math.min(w / 2f - leftBound, rightMin - w / 2f) - 4 * d;
            half = Math.max(half, 20 * d);
            float maxW = half * 2f;
            float top = 3 * d;
            float ih = Math.max(14 * d, h2 - 6 * d);
            float gap = 6 * d;
            boolean showAlways = Cfg.bool(getContext(), ISL_ALWAYS, true);
            Act A = pa;
            Act B = sa;
            boolean twoUp = A != null && B != null;
            float compactW = Math.min(88 * d, maxW);
            float pillW;
            if (A == null) {
                pillW = showAlways ? compactW : 0f;
            } else {
                float avail = maxW - (twoUp ? gap + ih : 0f);
                float want = Math.max(wantWidth(A, d), 70 * d);
                pillW = Math.min(want, avail);
                pillW = Math.max(pillW, Math.min(34 * d, avail));
            }
            float groupW = pillW + (twoUp ? gap + ih : 0f);
            float tpl = w / 2f - groupW / 2f;
            float tpr = tpl + pillW;
            float tsl = tpr + gap;
            if (!geoInit) {
                pl = tpl;
                pr = tpr;
                sl = tsl;
                subVis = twoUp ? 1f : 0f;
                geoInit = true;
            }
            float k = 0.30f;
            pl += (tpl - pl) * k;
            pr += (tpr - pr) * k;
            sl += ((twoUp ? tsl : pr - ih) - sl) * k;
            subVis += ((twoUp ? 1f : 0f) - subVis) * 0.25f;
            if (Math.abs(tpl - pl) > 0.4f || Math.abs(tpr - pr) > 0.4f || Math.abs((twoUp ? tsl : pr - ih) - sl) > 0.4f
                    || Math.abs((twoUp ? 1f : 0f) - subVis) > 0.02f) {
                animating = true;
            }
            if (contentFade < 1f) {
                contentFade = Math.min(1f, contentFade + 0.075f);
                animating = true;
            }
            pillR.set(pl, top, pr, top + ih);
            subR.set(sl, top, sl + ih, top + ih);

            Act drawB = B != null ? B : lastSa;
            if (subVis > 0.03f && drawB != null) {
                int sa8 = (int) (255 * Math.min(1f, subVis * 1.4f));
                p.setStyle(Paint.Style.FILL);
                p.setColor((sa8 << 24) | 0x1C1C1E);
                cv.drawRoundRect(subR, ih / 2f, ih / 2f, p);
                float cs = (sl + sl + ih) / 2f;
                drawActIcon(cv, drawB, cs, cy, 13 * d * Math.min(1f, subVis), (int) (sa8 * Math.min(1f, subVis)), now, d);
            }
            if (pr - pl > 2 * d) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF1C1C1E);
                cv.drawRoundRect(pillR, ih / 2f, ih / 2f, p);
                if (A != null) {
                    pillContent(cv, A, pl, pr, cy, base, d, Math.min(1f, contentFade * 1.6f), now);
                }
            }
            boolean busy = (A != null && (A.kind.equals("music") || A.kind.equals("face")))
                    || (B != null && (B.kind.equals("music") || B.kind.equals("face")));

            // ---- pull-down curtain: follows the finger, then stays until the panel is on screen
            if (pulling || holding) {
                float py = pulling ? pullY : holdY;
                float fade = pulling ? 1f : holdAlpha;
                float shown = Math.max(h2, py);
                p.setStyle(Paint.Style.FILL);
                float prog = Math.min(1f, py / (160 * d));
                p.setColor(((int) (200 * prog * fade) << 24) | 0x101014);
                cv.drawRect(0, h2, w, shown, p);
                p.setColor(((int) (255 * prog * fade) << 24) | 0xFFFFFF);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(20 * d);
                p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                if (shown > h2 + 40 * d) {
                    cv.drawText(pullRight ? "Control Center" : "Notifications", w / 2f, h2 + 40 * d, p);
                }
                p.setColor(((int) (200 * prog * fade) << 24) | 0xFFFFFF);
                r.set(w / 2f - 18 * d, shown - 8 * d, w / 2f + 18 * d, shown - 4 * d);
                cv.drawRoundRect(r, 2 * d, 2 * d, p);
            }

            if (busy) {
                postInvalidateDelayed(33);
            } else if (animating) {
                postInvalidateOnAnimation();
            }
        }

        // ---------------------------------------------------------------- curtain control

        private void setFull(boolean full) {
            try {
                if (barLp != null && wm != null) {
                    barLp.height = full ? ViewGroup.LayoutParams.MATCH_PARENT : Insets.statusBar(getContext()) + Cfg.dp(getContext(), 3);
                    wm.updateViewLayout(bar, barLp);
                }
            } catch (Throwable ignored) {
                // keep the thin bar
            }
        }

        private void endCurtain() {
            h.removeCallbacks(curtainTimeout);
            holding = false;
            holdAlpha = 1f;
            setFull(false);
            invalidate();
        }

        void releaseCurtain() {
            if (!holding) {
                return;
            }
            h.removeCallbacks(curtainTimeout);
            ValueAnimator va = ValueAnimator.ofFloat(1f, 0f);
            va.setDuration(180);
            va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    holdAlpha = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            va.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    endCurtain();
                }
            });
            va.start();
        }

        // ---------------------------------------------------------------- touch

        private int hit(float x, float y) {
            float pad = 8 * getResources().getDisplayMetrics().density;
            if (sa != null && subVis > 0.5f && x >= subR.left - pad && x <= subR.right + pad && y <= subR.bottom + pad) {
                return 2;
            }
            if (x >= pillR.left - pad && x <= pillR.right + pad && y <= pillR.bottom + pad && pillR.width() > 2) {
                return 1;
            }
            return 0;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                if (holding) {
                    endCurtain();
                }
                downY = e.getY();
                downX = e.getX();
                pulling = false;
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_MOVE) {
                boolean onIsl = hit(downX, downY) != 0;
                float dy = e.getY() - downY;
                if (!pulling && !onIsl && dy > Cfg.dp(getContext(), 10)) {
                    pulling = true;
                    setFull(true);
                }
                if (pulling) {
                    pullY = Math.max(0, Math.min(getHeight(), e.getY()));
                    pullRight = e.getX() > getWidth() / 2f;
                    invalidate();
                }
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_CANCEL && pulling) {
                pulling = false;
                setFull(false);
                invalidate();
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP && pulling) {
                pulling = false;
                final float from = pullY;
                final boolean right = e.getX() > getWidth() / 2f;
                if (from > Cfg.dp(getContext(), 70)) {
                    // keep the full-height curtain up while the panel opens, so the phone's own status bar never shows through
                    holding = true;
                    holdY = from;
                    holdAlpha = 1f;
                    h.removeCallbacks(curtainTimeout);
                    h.postDelayed(curtainTimeout, 1500);
                    invalidate();
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    startActivity(new Intent(getContext(), NotificationCenterActivity.class)
                            .putExtra(NotificationCenterActivity.EXTRA_PANEL, right ? "control" : "notif")
                            .putExtra("from", (int) from)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } else {
                    setFull(false);
                    invalidate();
                }
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP) {
                float dy = e.getY() - downY;
                float dx = e.getX() - downX;
                boolean tap = Math.abs(dy) < Cfg.dp(getContext(), 8) && Math.abs(dx) < Cfg.dp(getContext(), 12);
                int which = hit(downX, downY);
                if (tap && which != 0) {
                    Act a = which == 2 ? sa : pa;
                    if (a != null) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        showActBanner(a);
                        return true;
                    }
                }
                boolean onIsland = Math.abs(downX - getWidth() / 2f) < Cfg.dp(getContext(), 60);
                if (dy > Cfg.dp(getContext(), 24) || (onIsland && tap)) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    boolean right = downX > getWidth() / 2f;
                    startActivity(new Intent(getContext(), NotificationCenterActivity.class)
                            .putExtra(NotificationCenterActivity.EXTRA_PANEL, right ? "control" : "notif")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            }
            return true;
        }
    }

    // ------------------------------------------------------------------ banner opened by tapping the island

    private final Runnable bannerGone = new Runnable() {
        @Override public void run() {
            drop(banner);
            banner = null;
            bannerKind = "";
            bannerT1 = null;
            bannerT2 = null;
            bannerPP = null;
            bannerArt = null;
        }
    };

    /** Keeps an open island banner in step with what is happening: new track, torch switched off elsewhere, and so on. */
    private void updateBanner() {
        if (banner == null || bannerKind.length() == 0) {
            return;
        }
        Act cur = null;
        for (Act a : acts) {
            if (a.kind.equals(bannerKind)) {
                cur = a;
                break;
            }
        }
        if (cur == null) {
            bannerGone.run();
            return;
        }
        if (bannerT1 != null) {
            bannerT1.setText(cur.title);
        }
        if (bannerT2 != null) {
            bannerT2.setText(cur.sub);
        }
        if (bannerPP != null) {
            bannerPP.set(cur.playing ? "pause.fill" : "play.fill", 0xFFFFFFFF);
        }
        if (bannerArt != null && cur.art != null) {
            bannerArt.setImageBitmap(cur.art);
        }
    }

    private void showActBanner(final Act a) {
        h.post(new Runnable() {
            @Override public void run() {
                if (wm == null) {
                    return;
                }
                h.removeCallbacks(bannerGone);
                drop(banner);
                float d = getResources().getDisplayMetrics().density;
                final LinearLayout b = new LinearLayout(SystemUiOverlayService.this);
                b.setGravity(Gravity.CENTER_VERTICAL);
                int pd = (int) (14 * d);
                b.setPadding(pd, (int) (12 * d), pd, (int) (12 * d));
                b.setBackground(Ui.rounded(0xF2111113, (int) (30 * d)));

                // leading picture: album art, the app icon, or a coloured symbol
                int ps = (int) (50 * d);
                android.widget.FrameLayout pic = new android.widget.FrameLayout(SystemUiOverlayService.this);
                pic.setBackground(Ui.rounded(a.kind.equals("music") ? 0xFF2C2C2E : (a.color & 0xFFFFFF) | 0x33000000, (int) (13 * d)));
                Sf.SymView sym = new Sf.SymView(SystemUiOverlayService.this, a.icon.length() > 0 ? a.icon : "music.note", a.color);
                pic.addView(sym, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                final android.widget.ImageView art = new android.widget.ImageView(SystemUiOverlayService.this);
                art.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                if (a.art != null) {
                    art.setImageBitmap(a.art);
                } else if (a.kind.equals("music") && a.pkg.length() > 0 && appIcon(a.pkg) != null) {
                    art.setImageDrawable(appIcon(a.pkg));
                    art.setPadding((int) (6 * d), (int) (6 * d), (int) (6 * d), (int) (6 * d));
                } else {
                    art.setVisibility(View.GONE);
                }
                pic.addView(art, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                b.addView(pic, new LinearLayout.LayoutParams(ps, ps));

                LinearLayout col = new LinearLayout(SystemUiOverlayService.this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding((int) (12 * d), 0, 0, 0);
                TextView t1 = new TextView(SystemUiOverlayService.this);
                t1.setText(a.title);
                t1.setTextColor(0xFFFFFFFF);
                t1.setTextSize(15);
                t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                t1.setSingleLine(true);
                t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
                TextView t2 = new TextView(SystemUiOverlayService.this);
                t2.setText(a.sub);
                t2.setTextColor(0xB3FFFFFF);
                t2.setTextSize(13);
                t2.setSingleLine(true);
                t2.setEllipsize(android.text.TextUtils.TruncateAt.END);
                col.addView(t1);
                col.addView(t2);

                if (a.progress >= 0 && (a.kind.equals("charge") || a.kind.equals("battery") || a.kind.equals("live"))) {
                    LinearLayout bar2 = new LinearLayout(SystemUiOverlayService.this);
                    bar2.setBackground(Ui.rounded(0x33FFFFFF, (int) (3 * d)));
                    View fill = new View(SystemUiOverlayService.this);
                    fill.setBackground(Ui.rounded(a.color, (int) (3 * d)));
                    bar2.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, a.progress)));
                    bar2.addView(new View(SystemUiOverlayService.this), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, 100 - a.progress)));
                    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (5 * d));
                    blp.topMargin = (int) (8 * d);
                    col.addView(bar2, blp);
                }

                bannerPP = null;
                if (a.kind.equals("music")) {
                    LinearLayout ctl = new LinearLayout(SystemUiOverlayService.this);
                    ctl.setGravity(Gravity.CENTER_VERTICAL);
                    String[] syms = {"backward.fill", a.playing ? "pause.fill" : "play.fill", "forward.fill"};
                    final int[] keys = {android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, android.view.KeyEvent.KEYCODE_MEDIA_NEXT};
                    for (int i = 0; i < 3; i++) {
                        final int kc = keys[i];
                        Sf.SymView sv = new Sf.SymView(SystemUiOverlayService.this, syms[i], 0xFFFFFFFF).fill(0.5f);
                        sv.setClickable(true);
                        sv.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                mediaKey(kc);
                                h.postDelayed(new Runnable() {
                                    @Override public void run() {
                                        poll();
                                    }
                                }, 350);
                            }
                        });
                        if (i == 1) {
                            bannerPP = sv;
                        }
                        ctl.addView(sv, new LinearLayout.LayoutParams((int) (52 * d), (int) (38 * d)));
                    }
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    clp.topMargin = (int) (4 * d);
                    col.addView(ctl, clp);
                } else if (!a.labels.isEmpty()) {
                    LinearLayout row = new LinearLayout(SystemUiOverlayService.this);
                    row.setPadding(0, (int) (9 * d), 0, 0);
                    for (int i = 0; i < a.labels.size(); i++) {
                        final Runnable run = a.runs.get(i);
                        boolean first = i == 0;
                        TextView ab = new TextView(SystemUiOverlayService.this);
                        ab.setText(a.labels.get(i));
                        ab.setTextColor(0xFFFFFFFF);
                        ab.setTextSize(13);
                        ab.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                        ab.setSingleLine(true);
                        ab.setGravity(Gravity.CENTER);
                        ab.setPadding((int) (16 * d), (int) (7 * d), (int) (16 * d), (int) (7 * d));
                        boolean danger = first && (a.kind.equals("torch") || a.kind.equals("hotspot"));
                        ab.setBackground(Ui.rounded(danger ? 0xFFFF453A : 0x33FFFFFF, (int) (17 * d)));
                        ab.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                try {
                                    run.run();
                                } catch (Throwable ignored) {
                                    // action not possible on this ROM
                                }
                                bannerGone.run();
                            }
                        });
                        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        alp.rightMargin = (int) (8 * d);
                        row.addView(ab, alp);
                    }
                    col.addView(row);
                }
                b.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                b.setOnTouchListener(new View.OnTouchListener() {
                    private float y0;
                    private float x0;
                    private boolean done;

                    @Override public boolean onTouch(View v, MotionEvent e) {
                        switch (e.getAction()) {
                            case MotionEvent.ACTION_DOWN:
                                y0 = e.getRawY();
                                x0 = e.getRawX();
                                done = false;
                                h.removeCallbacks(bannerGone);
                                return true;
                            case MotionEvent.ACTION_MOVE:
                                if (!done && (y0 - e.getRawY() > 24 || Math.abs(e.getRawX() - x0) > 60)) {
                                    done = true;
                                    bannerGone.run();
                                }
                                return true;
                            case MotionEvent.ACTION_UP:
                                if (!done) {
                                    try {
                                        if (a.open != null) {
                                            a.open.run();
                                        }
                                    } catch (Throwable ignored) {
                                        // cannot open
                                    }
                                    bannerGone.run();
                                }
                                return true;
                            default:
                                bannerGone.run();
                                return true;
                        }
                    }
                });

                float sw = Insets.screen(SystemUiOverlayService.this).x - 16 * d;
                WindowManager.LayoutParams lp = lp((int) sw, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0,
                        Insets.statusBar(SystemUiOverlayService.this) + (int) (2 * d), true, 0);
                if (add(b, lp)) {
                    banner = b;
                    bannerKind = a.kind;
                    bannerT1 = t1;
                    bannerT2 = t2;
                    bannerArt = art;
                    b.setPivotX(sw / 2f);
                    b.setPivotY(0f);
                    b.setScaleX(0.55f);
                    b.setScaleY(0.35f);
                    b.setAlpha(0f);
                    b.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(280).setInterpolator(new OvershootInterpolator(1.05f)).start();
                    h.postDelayed(bannerGone, a.kind.equals("music") ? 9000 : 6500);
                }
            }
        });
    }

    // ------------------------------------------------------------------ floating notification banner

    private void showBanner(final LumenNotificationListener.Item it) {
        h.post(new Runnable() {
            @Override public void run() {
                if (wm == null) {
                    return;
                }
                h.removeCallbacks(bannerGone);
                drop(banner);
                bannerKind = "";
                float d = getResources().getDisplayMetrics().density;
                final LinearLayout b = new LinearLayout(SystemUiOverlayService.this);
                b.setGravity(Gravity.CENTER_VERTICAL);
                int pd = (int) (12 * d);
                b.setPadding(pd, (int) (10 * d), pd, (int) (10 * d));
                b.setBackground(Ui.rounded(0xF2111113, (int) (26 * d)));
                android.widget.ImageView ic = new android.widget.ImageView(SystemUiOverlayService.this);
                try {
                    ic.setImageDrawable(getPackageManager().getApplicationIcon(it.pkg));
                } catch (Throwable ignored) {
                    // no icon
                }
                b.addView(ic, new LinearLayout.LayoutParams((int) (38 * d), (int) (38 * d)));
                LinearLayout col = new LinearLayout(SystemUiOverlayService.this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding((int) (12 * d), 0, 0, 0);
                TextView t1 = new TextView(SystemUiOverlayService.this);
                t1.setText(it.title.length() > 0 ? it.title : it.label);
                t1.setTextColor(0xFFFFFFFF);
                t1.setTextSize(14);
                t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                t1.setSingleLine(true);
                TextView t2 = new TextView(SystemUiOverlayService.this);
                t2.setText(it.text);
                t2.setTextColor(0xCCFFFFFF);
                t2.setTextSize(13);
                t2.setSingleLine(true);
                t2.setEllipsize(android.text.TextUtils.TruncateAt.END);
                col.addView(t1);
                col.addView(t2);
                if (!it.actionTitles.isEmpty()) {
                    LinearLayout acts = new LinearLayout(SystemUiOverlayService.this);
                    acts.setPadding(0, (int) (8 * d), 0, 0);
                    for (int ai = 0; ai < it.actionTitles.size(); ai++) {
                        final android.app.PendingIntent pi = it.actionIntents.get(ai);
                        TextView ab = new TextView(SystemUiOverlayService.this);
                        ab.setText(it.actionTitles.get(ai));
                        ab.setTextColor(0xFFFFFFFF);
                        ab.setTextSize(13);
                        ab.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                        ab.setSingleLine(true);
                        ab.setGravity(Gravity.CENTER);
                        ab.setPadding((int) (14 * d), (int) (6 * d), (int) (14 * d), (int) (6 * d));
                        ab.setBackground(Ui.rounded(0x33FFFFFF, (int) (16 * d)));
                        ab.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                try {
                                    pi.send();
                                } catch (Throwable ignored) {
                                    // expired
                                }
                                drop(banner);
                                banner = null;
                            }
                        });
                        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        alp.rightMargin = (int) (8 * d);
                        acts.addView(ab, alp);
                    }
                    col.addView(acts);
                }
                b.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                final Runnable gone = new Runnable() {
                    @Override public void run() {
                        if (banner == b) {
                            drop(b);
                            banner = null;
                        }
                    }
                };
                b.setOnTouchListener(new View.OnTouchListener() {
                    private float y0, x0;
                    private boolean done;

                    @Override public boolean onTouch(View v, MotionEvent e) {
                        switch (e.getAction()) {
                            case MotionEvent.ACTION_DOWN:
                                y0 = e.getRawY();
                                x0 = e.getRawX();
                                done = false;
                                h.removeCallbacks(gone);
                                return true;
                            case MotionEvent.ACTION_MOVE:
                                if (!done && (y0 - e.getRawY() > 24 || Math.abs(e.getRawX() - x0) > 60)) {
                                    done = true;
                                    gone.run();
                                }
                                return true;
                            case MotionEvent.ACTION_UP:
                                if (!done) {
                                    try {
                                        if (it.intent != null) {
                                            it.intent.send();
                                        }
                                    } catch (Throwable ignored) {
                                        // intent expired
                                    }
                                    gone.run();
                                }
                                return true;
                            default:
                                gone.run();
                                return true;
                        }
                    }
                });
                WindowManager.LayoutParams lp = lp(Insets.screen(SystemUiOverlayService.this).x - (int) (16 * d),
                        ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0,
                        Insets.statusBar(SystemUiOverlayService.this) + (int) (2 * d), true, 0);
                if (add(b, lp)) {
                    banner = b;
                    b.setTranslationY(-80 * d);
                    b.setAlpha(0f);
                    b.animate().translationY(0).alpha(1f).setDuration(260).setInterpolator(new OvershootInterpolator(1.0f)).start();
                    h.postDelayed(gone, Cfg.sp(SystemUiOverlayService.this).getInt("banner_ms", 4500));
                }
            }
        });
    }

    // ------------------------------------------------------------------ gesture navigation

    private void goHome() {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void openRecents() {
        startActivity(new Intent(this, StackedRecentsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    private void goBack() {
        if (!SystemNeutralizerService.globalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)) {
            Ui.toast(this, "Turn on Lumen Neutralizer in Accessibility for the Back gesture");
        }
    }

    @SuppressWarnings("deprecation")
    private void quickSwitch() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            List<ActivityManager.RecentTaskInfo> l = am.getRecentTasks(4, ActivityManager.RECENT_IGNORE_UNAVAILABLE);
            int seen = 0;
            for (ActivityManager.RecentTaskInfo t : l) {
                if (t.baseIntent == null || t.baseIntent.getComponent() == null
                        || t.baseIntent.getComponent().getPackageName().equals(getPackageName())) {
                    continue;
                }
                if (++seen == 2) {
                    Intent i = new Intent(t.baseIntent);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    startActivity(i);
                    return;
                }
            }
        } catch (Throwable ignored) {
            // no recents access
        }
    }

    /** Applies pill option changes (size, opacity, colour, hidden) right away. */
    static void rebuildGestures() {
        final SystemUiOverlayService s = inst;
        if (s == null) {
            return;
        }
        s.h.post(new Runnable() {
            @Override public void run() {
                if (s.bar != null) {
                    s.bar.refresh();
                }
                if (s.pill != null) {
                    s.drop(s.pill);
                    s.drop(s.edgeL);
                    s.drop(s.edgeR);
                    s.pill = s.edgeL = s.edgeR = null;
                    s.buildGestures();
                }
            }
        });
    }

    private void buildGestures() {
        final int d3 = Cfg.dp(this, 1);
        final FrameLayout pv = new FrameLayout(this);
        final View bar2 = new View(this);
        int gpa = Cfg.sp(this).getInt("gp_a", 70);
        int gpc = Cfg.sp(this).getInt("gp_c", 0);
        int rgb = gpc == 2 || (gpc == 0 && Ui.light) ? 0x000000 : 0xFFFFFF;
        bar2.setBackground(Ui.rounded(((gpa * 255 / 100) << 24) | rgb, Cfg.dp(this, 3)));
        bar2.setVisibility(Cfg.bool(this, "gp_hide", false) ? View.INVISIBLE : View.VISIBLE);
        int gpw = 60 + Cfg.sp(this).getInt("gp_w", 40);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(Cfg.dp(this, gpw), Cfg.dp(this, 5),
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        bp.bottomMargin = Cfg.dp(this, 7);
        pv.addView(bar2, bp);
        pv.setOnTouchListener(new View.OnTouchListener() {
            private float dx0, dy0;
            private long t0;
            private boolean held, done;
            private final Runnable hold = new Runnable() {
                @Override public void run() {
                    held = true;
                    done = true;
                    pv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    openRecents();
                }
            };

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx0 = e.getRawX();
                        dy0 = e.getRawY();
                        t0 = e.getEventTime();
                        held = false;
                        done = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dy = e.getRawY() - dy0;
                        bar2.setTranslationY(Math.max(-Cfg.dp(SystemUiOverlayService.this, 30), Math.min(0, dy) / 2));
                        if (!done && dy < -Cfg.dp(SystemUiOverlayService.this, 70)) {
                            h.removeCallbacks(hold);
                            h.postDelayed(hold, 380);
                            done = false;
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        h.removeCallbacks(hold);
                        float ux = e.getRawX() - dx0;
                        float uy = e.getRawY() - dy0;
                        if (!held) {
                            if (uy < -Cfg.dp(SystemUiOverlayService.this, 60)) {
                                goHome();
                            } else if (Math.abs(ux) > Cfg.dp(SystemUiOverlayService.this, 60)) {
                                quickSwitch();
                            }
                        }
                        bar2.animate().translationY(0).setDuration(260).setInterpolator(new OvershootInterpolator(2f));
                        return true;
                    default:
                        return true;
                }
            }
        });
        pill = pv;
        int nav = Insets.navBar(this);
        if (!add(pv, lp(Cfg.dp(this, 200), Cfg.dp(this, 28), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, nav, false, 0))) {
            pill = null;
            return;
        }
        edgeL = edge(true);
        edgeR = edge(false);
    }

    private View edge(final boolean left) {
        final View v = new View(this);
        v.setOnTouchListener(new View.OnTouchListener() {
            private float x0;
            private boolean fired;

            @Override public boolean onTouch(View view, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = e.getRawX();
                        fired = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = (e.getRawX() - x0) * (left ? 1 : -1);
                        if (!fired && dx > Cfg.dp(SystemUiOverlayService.this, 56)) {
                            fired = true;
                            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                            bubble(left, (int) e.getRawY());
                            goBack();
                        }
                        return true;
                    default:
                        return true;
                }
            }
        });
        if (!add(v, lp(Cfg.dp(this, 14), Insets.screen(this).y / 2, (left ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL,
                0, 0, false, 0))) {
            return null;
        }
        return v;
    }

    /** Brief curved back-arrow bubble that slides in from the swiped edge. */
    private void bubble(boolean left, int rawY) {
        final FrameLayout b = new FrameLayout(this);
        b.setBackground(Ui.rounded(0xE61C1C1E, Cfg.dp(this, 22)));
        int p = Cfg.dp(this, 10);
        b.setPadding(p, p, p, p);
        b.addView(new Glyph(this, Glyph.BACK, 0xFFFFFFFF, 0), new FrameLayout.LayoutParams(Cfg.dp(this, 24), Cfg.dp(this, 24)));
        WindowManager.LayoutParams lp = lp(Cfg.dp(this, 44), Cfg.dp(this, 44), Gravity.TOP | (left ? Gravity.LEFT : Gravity.RIGHT),
                Cfg.dp(this, 8), Math.max(0, rawY - Cfg.dp(this, 22)), false, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        if (!add(b, lp)) {
            return;
        }
        b.setTranslationX(left ? -Cfg.dp(this, 60) : Cfg.dp(this, 60));
        b.animate().translationX(0).setDuration(160).setInterpolator(new OvershootInterpolator(1.6f));
        h.postDelayed(new Runnable() {
            @Override public void run() {
                drop(b);
            }
        }, 450);
    }

    // ------------------------------------------------------------------ Quick Ball

    private final class BallView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float dx, dy;
        private int startX, startY;
        private boolean moved;

        BallView(Context c) {
            super(c);
            setAlpha(0.8f);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x99202024);
            cv.drawCircle(w / 2, w / 2, w / 2, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Cfg.dp(getContext(), 1.2f));
            p.setColor(0x66FFFFFF);
            cv.drawCircle(w / 2, w / 2, w / 2 - 1, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xCCFFFFFF);
            cv.drawCircle(w / 2, w / 2, w * 0.22f, p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            WindowManager.LayoutParams l = (WindowManager.LayoutParams) getLayoutParams();
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    dx = e.getRawX();
                    dy = e.getRawY();
                    startX = l.x;
                    startY = l.y;
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(e.getRawX() - dx) > Cfg.dp(getContext(), 6) || Math.abs(e.getRawY() - dy) > Cfg.dp(getContext(), 6)) {
                        moved = true;
                    }
                    if (moved) {
                        l.x = startX + (int) (e.getRawX() - dx);
                        l.y = startY + (int) (e.getRawY() - dy);
                        try {
                            wm.updateViewLayout(this, l);
                        } catch (Throwable ignored) {
                            // detached
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        openMenu();
                    } else {
                        int sw = Insets.screen(getContext()).x;
                        l.x = l.x + getWidth() / 2 < sw / 2 ? 0 : sw - getWidth(); // snap to nearest edge
                        try {
                            wm.updateViewLayout(this, l);
                        } catch (Throwable ignored) {
                            // detached
                        }
                    }
                    return true;
                default:
                    return true;
            }
        }
    }

    private void closeMenu() {
        if (menu != null) {
            drop(menu);
            menu = null;
        }
    }

    private void openMenu() {
        if (menu != null) {
            closeMenu();
            return;
        }
        menu = new FrameLayout(this);
        menu.setBackgroundColor(0x66000000);
        menu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeMenu();
            }
        });
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 10), Cfg.dp(this, 10), Cfg.dp(this, 10));
        panel.setBackground(Ui.rounded(0xE61C1C1E, Cfg.dp(this, 28)));
        LinearLayout r1 = new LinearLayout(this);
        LinearLayout r2 = new LinearLayout(this);
        panel.addView(r1);
        panel.addView(r2);
        r1.addView(menuItem(Glyph.HOME, "Home", new Runnable() { @Override public void run() { goHome(); } }));
        r1.addView(menuItem(Glyph.BACK, "Back", new Runnable() { @Override public void run() { goBack(); } }));
        r1.addView(menuItem(Glyph.LOCK, "Lock", new Runnable() {
            @Override public void run() {
                if (LockState.enabled(SystemUiOverlayService.this)) {
                    LockState.lockAndShow(SystemUiOverlayService.this);
                } else {
                    Ui.toast(SystemUiOverlayService.this, "Turn on the custom lock screen first");
                }
            }
        }));
        r2.addView(menuItem(Glyph.GRID, "Recents", new Runnable() { @Override public void run() { openRecents(); } }));
        r2.addView(menuItem(Glyph.SPARK, "Control", new Runnable() {
            @Override public void run() {
                startActivity(new Intent(SystemUiOverlayService.this, NotificationCenterActivity.class)
                        .putExtra(NotificationCenterActivity.EXTRA_PANEL, "control")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        }));
        r2.addView(menuItem(Glyph.BOLT, "Purge", new Runnable() {
            @Override public void run() {
                Ui.toast(SystemUiOverlayService.this, "Deep Purge running...");
                DeepPurgeEngine.purgeAsync(SystemUiOverlayService.this, null);
            }
        }));
        menu.addView(panel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        if (!add(menu, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.LEFT,
                0, 0, false, 0))) {
            menu = null;
            return;
        }
        panel.setScaleX(0.8f);
        panel.setScaleY(0.8f);
        panel.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(new OvershootInterpolator(1.3f));
    }

    private View menuItem(int glyph, String label, final Runnable action) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Cfg.dp(this, 10);
        c.setPadding(p, p, p, p);
        c.addView(new Glyph(this, glyph, 0xFFFFFFFF, 0x33FFFFFF), new LinearLayout.LayoutParams(Cfg.dp(this, 52), Cfg.dp(this, 52)));
        TextView t = Ui.text(this, label, 11, 0xFFFFFFFF);
        t.setPadding(0, Cfg.dp(this, 4), 0, 0);
        c.addView(t);
        c.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeMenu();
                action.run();
            }
        });
        return c;
    }
}
