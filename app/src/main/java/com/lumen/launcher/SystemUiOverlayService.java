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

    private final Runnable musicTick = new Runnable() {
        @Override public void run() {
            if (bar != null && bar.music) {
                bar.phase += 0.35f;
                bar.invalidate();
                h.postDelayed(this, 120);
            }
        }
    };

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
            if (bar != null) {
                bar.music = am.isMusicActive();
                if (bar.music) {
                    h.removeCallbacks(musicTick);
                    h.post(musicTick);
                }
                bar.refresh();
            }
        } catch (Throwable ignored) {
            // best effort
        }
    }

    private void setFlash(String icon, String text, int ms) {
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

    // ------------------------------------------------------------------ status bar + island

    private final class StatusBarView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        boolean music;
        float phase;
        private float expand; // 0 compact, 1 expanded
        private ValueAnimator anim;
        private String islandText = "";
        private float downY;
        private float downX;

        StatusBarView(Context c) {
            super(c);
        }

        private android.graphics.drawable.Drawable musicIcon() {
            LumenNotificationListener.Item it = mediaItem();
            if (it == null) {
                return null;
            }
            android.graphics.drawable.Drawable ic = noteIcons.get(it.pkg);
            if (ic == null) {
                try {
                    ic = getPackageManager().getApplicationIcon(it.pkg);
                    noteIcons.put(it.pkg, ic);
                } catch (Throwable t) {
                    return null;
                }
            }
            return ic;
        }

        private String musicTitle() {
            LumenNotificationListener.Item it = mediaItem();
            return it == null || it.title == null ? "" : it.title.toString();
        }

        private LumenNotificationListener.Item mediaItem() {
            for (LumenNotificationListener.Item it : LumenNotificationListener.snapshot()) {
                String k = (it.pkg + " " + it.label).toLowerCase(java.util.Locale.US);
                if (k.contains("music") || k.contains("player") || k.contains("spotify") || k.contains("audio") || k.contains("youtube") || k.contains("deezer")) {
                    return it;
                }
            }
            return null;
        }

        private String islandLive = "";
        private int liveProgress = -1;

        private boolean liveText() {
            java.util.List<LumenNotificationListener.Item> l = LumenNotificationListener.live();
            if (l.isEmpty()) {
                liveProgress = -1;
                return false;
            }
            LumenNotificationListener.Item it = l.get(0);
            liveProgress = it.progress;
            String ttl = it.title.length() > 18 ? it.title.substring(0, 17) + "." : it.title;
            islandLive = it.progress >= 0 ? ttl + " " + it.progress + "%" : (it.text != null && it.text.length() > 0 && it.text.length() < 14 ? it.text : ttl);
            return true;
        }

        String islandIcon = "";
        String islandKind = "";
        private float iconT = 1f;
        private ValueAnimator iconAnim;

        void refresh() {
            String t;
            String ic = "";
            String kind;
            if (flashText.length() > 0) {
                t = flashText;
                ic = flashIcon;
                kind = "flash";
            } else if (LockScreenActivity.Torch.on && Cfg.bool(getContext(), ISL_TORCH, true)) {
                t = "Flashlight on";
                ic = "flashlight.on.fill";
                kind = "torch";
            } else if (hotspot && Cfg.bool(getContext(), ISL_HOTSPOT, true)) {
                t = "Hotspot on";
                ic = "personalhotspot";
                kind = "hotspot";
            } else if (Cfg.bool(getContext(), ISL_LIVE, true) && liveText()) {
                t = islandLive;
                ic = liveProgress >= 0 ? "arrow.down.circle.fill" : "timer";
                kind = "live";
            } else if (charging && pct < 100 && Cfg.bool(getContext(), ISL_CHARGE, true)) {
                t = pct + "% charging";
                ic = "bolt.fill";
                kind = "charge";
            } else if (pct <= 15 && !charging) {
                t = "Low battery " + pct + "%";
                ic = "bolt.fill";
                kind = "battery";
            } else {
                t = "";
                kind = music ? "music" : "";
            }
            if (!(ic.equals(islandIcon) && t.equals(islandText))) {
                if (iconAnim != null) {
                    iconAnim.cancel();
                }
                iconAnim = ValueAnimator.ofFloat(0f, 1f);
                iconAnim.setDuration(520);
                iconAnim.setInterpolator(new OvershootInterpolator(1.4f));
                iconAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(ValueAnimator a) {
                        iconT = (Float) a.getAnimatedValue();
                        invalidate();
                    }
                });
                iconAnim.start();
            }
            islandIcon = ic;
            islandKind = kind;
            boolean big = t.length() > 0 || (music && Cfg.bool(getContext(), ISL_MUSIC, true));
            islandText = t;
            float to = big ? 1f : 0f;
            if (anim != null) {
                anim.cancel();
            }
            anim = ValueAnimator.ofFloat(expand, to);
            anim.setDuration(240);
            anim.setInterpolator(new OvershootInterpolator(1.1f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    expand = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
            invalidate();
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

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            float h2 = getHeight();
            float d = getResources().getDisplayMetrics().density;
            p.setStyle(Paint.Style.FILL);
            boolean dark = onOwn && !onHome && !onLock && Ui.light;
            if (dark) {
                p.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFF000000, android.graphics.PorterDuff.Mode.SRC_IN));
            } else {
                p.setColorFilter(null);
            }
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
            float base = h2 / 2f + 5 * d;
            cv.drawText(time, 14 * d, base, p);

            p.setColorFilter(null);
            // dynamic island
            float cw = (88 + (islandText.length() == 0 && music ? 150 : 112) * expand) * d;
            float ch = (h2 - 6 * d);
            r.set((w - cw) / 2f, 3 * d, (w + cw) / 2f, 3 * d + ch);
            boolean showIsland = Cfg.bool(getContext(), ISL_ALWAYS, true) || expand > 0.04f;
            p.setColor(0xFF1C1C1E);
            if (showIsland) {
                cv.drawRoundRect(r, ch / 2f, ch / 2f, p);
            }
            if (showIsland && expand > 0.6f) {
                p.setColor(0xFFFFFFFF);
                p.setTypeface(Typeface.DEFAULT);
                p.setTextSize(11 * d);
                p.setTextAlign(Paint.Align.CENTER);
                if (islandText.length() > 0) {
                    String s = islandText;
                    float max = cw - 20 * d - (islandIcon.length() > 0 ? 22 * d : 0);
                    float tcx = w / 2f + (islandIcon.length() > 0 ? 10 * d : 0);
                    if (islandIcon.length() > 0) {
                        float ix = (w - cw) / 2f + 18 * d;
                        float sc = Math.max(0f, iconT);
                        float ox = islandIcon.equals("airplane") ? (1f - Math.min(1f, iconT)) * -26 * d : 0f;
                        int ac = (int) (255 * Math.max(0f, Math.min(1f, iconT * 1.4f)));
                        int col = (ac << 24) | (islandIcon.equals("bolt.fill") && charging ? 0x34C759 : islandIcon.equals("flashlight.on.fill") ? 0xFFD60A
                                : islandIcon.equals("bluetooth") ? 0x0A84FF : islandIcon.equals("personalhotspot") ? 0x34C759 : 0xFFFFFF);
                        drawIconAt(cv, islandIcon, ix + ox, h2 / 2f, 15 * d * (islandIcon.equals("airplane") ? 1f : sc), col);
                    }
                    while (p.measureText(s) > max && s.length() > 4) {
                        s = s.substring(0, s.length() - 2);
                    }
                    if (!s.equals(islandText)) {
                        s += "...";
                    }
                    cv.drawText(s, tcx, base - 1 * d, p);
                    if (liveProgress >= 0 && s.length() > 0) {
                        float bl = (w - cw) / 2f + 14 * d;
                        float br = (w + cw) / 2f - 14 * d;
                        p.setColor(0x44FFFFFF);
                        r.set(bl, 3 * d + ch - 5 * d, br, 3 * d + ch - 3 * d);
                        cv.drawRoundRect(r, d, d, p);
                        p.setColor(0xFF34C759);
                        r.set(bl, 3 * d + ch - 5 * d, bl + (br - bl) * liveProgress / 100f, 3 * d + ch - 3 * d);
                        cv.drawRoundRect(r, d, d, p);
                    }
                } else if (music) {
                    // music island: player icon on the left, track title in the middle, equaliser on the right
                    float left = (w - cw) / 2f;
                    android.graphics.drawable.Drawable mi = musicIcon();
                    if (mi != null) {
                        mi.setBounds((int) (left + 12 * d), (int) (h2 / 2f - 8 * d), (int) (left + 28 * d), (int) (h2 / 2f + 8 * d));
                        mi.draw(cv);
                    } else {
                        Sf.draw(getContext(), cv, "music.note", left + 20 * d, h2 / 2f, 14 * d, 0xFFFF375F);
                    }
                    String mt = musicTitle();
                    if (mt.length() > 0) {
                        p.setColor(0xFFFFFFFF);
                        p.setTypeface(Typeface.DEFAULT);
                        p.setTextSize(11 * d);
                        p.setTextAlign(Paint.Align.LEFT);
                        float maxw = cw - 82 * d;
                        while (p.measureText(mt) > maxw && mt.length() > 4) {
                            mt = mt.substring(0, mt.length() - 2);
                        }
                        cv.drawText(mt, left + 34 * d, base - 1 * d, p);
                    }
                    p.setColor(0xFFFF375F);
                    for (int i = 0; i < 4; i++) {
                        float bh = (2 + 6 * (0.5f + 0.5f * (float) Math.sin(phase + i * 1.3f))) * d;
                        float x = left + cw - 20 * d + i * 4.5f * d;
                        r.set(x - 1.4f * d, h2 / 2f - bh, x + 1.4f * d, h2 / 2f + bh);
                        cv.drawRoundRect(r, 1.4f * d, 1.4f * d, p);
                    }
                }
            }

            if (dark) {
                p.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFF000000, android.graphics.PorterDuff.Mode.SRC_IN));
            }
            // battery capsule + percent
            float bx = w - 14 * d;
            float bw = 24 * d;
            float bh = 11 * d;
            float by = h2 / 2f - bh / 2f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1f * d);
            p.setColor(0x99FFFFFF);
            r.set(bx - bw, by, bx, by + bh);
            cv.drawRoundRect(r, 3.5f * d, 3.5f * d, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(PowerModes.saverActive(getContext()) && !charging ? 0xFFFF9F0A : charging ? 0xFF34C759 : (pct <= 20 ? 0xFFFF453A : 0xFFFFFFFF));
            r.set(bx - bw + 1.8f * d, by + 1.8f * d, bx - bw + 1.8f * d + (bw - 3.6f * d) * pct / 100f, by + bh - 1.8f * d);
            cv.drawRoundRect(r, 2f * d, 2f * d, p);
            if (charging) {
                float cx = bx - bw / 2f;
                float cy = by + bh / 2f;
                android.graphics.Path bolt = new android.graphics.Path();
                bolt.moveTo(cx + 1.6f * d, cy - 4.6f * d);
                bolt.lineTo(cx - 2.8f * d, cy + 0.6f * d);
                bolt.lineTo(cx - 0.2f * d, cy + 0.6f * d);
                bolt.lineTo(cx - 1.4f * d, cy + 4.6f * d);
                bolt.lineTo(cx + 2.8f * d, cy - 0.8f * d);
                bolt.lineTo(cx + 0.2f * d, cy - 0.8f * d);
                bolt.close();
                p.setColor(0xFF000000);
                cv.drawPath(bolt, p);
            }
            p.setColor(0x99FFFFFF);
            r.set(bx + 1f * d, by + 3.5f * d, bx + 2.6f * d, by + bh - 3.5f * d);
            cv.drawRoundRect(r, 1f * d, 1f * d, p);
            p.setColor(0xFFFFFFFF);
            p.setTextSize(11 * d);
            p.setTypeface(Typeface.DEFAULT);
            p.setTextAlign(Paint.Align.RIGHT);
            cv.drawText(pct + "%", bx - bw - 5 * d, base - 1 * d, p);

            // wifi arcs / signal bars
            boolean isl = Cfg.bool(getContext(), ISL_ALWAYS, true) || expand > 0.04f;
            float goal = isl ? 1f : 0f;
            if (Math.abs(gapVis - goal) > 0.01f) {
                gapVis += (goal - gapVis) * 0.22f;
                postInvalidateDelayed(16);
            } else {
                gapVis = goal;
            }
            float sx = bx - bw - 5 * d - p.measureText(pct + "%") - (2 + 5 * gapVis) * d;
            float d1 = d;
            if (airplane) {
                Sf.draw(getContext(), cv, "airplane", sx - 8 * d, by + bh / 2f, 17 * d, 0xFFFFFFFF);
                sx -= 22 * d;
            } else {
                if (wifi) {
                    Sf.draw(getContext(), cv, "wifi", sx - 9 * d, by + bh / 2f + 0.5f * d, 17 * d, 0xFFFFFFFF);
                    sx -= 20 * d;
                }
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) {
                    p.setColor(i < signal ? 0xFFFFFFFF : 0x55FFFFFF);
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
                    p.setColor(dataOn ? 0xFFFFFFFF : 0x66FFFFFF);
                    cv.drawText(netLabel, nx, base - 1 * d, p);
                    float tw = p.measureText(netLabel);
                    if (!dataOn) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(1.2f * d);
                        cv.drawLine(nx - tw, by + bh, nx, by + 2 * d, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                    sx = nx - tw - 6 * d + 4 * 4.4f * d + 4 * d;
                }
                sx = nx - (netLabel.length() > 0 && !wifiOnly() ? p.measureText(netLabel) + 6 * d : 2 * d);
            }
            // extras: silent / vibrate, bluetooth, hotspot, alarm
            float ex = (airplane ? sx : sx) - 2 * d;
            String[] extras = new String[4];
            int en = 0;
            if (ringer == AudioManager.RINGER_MODE_SILENT) extras[en++] = "bell.slash.fill";
            else if (ringer == AudioManager.RINGER_MODE_VIBRATE) extras[en++] = "vibrate";
            if (btOn) extras[en++] = "bluetooth";
            if (hotspot) extras[en++] = "personalhotspot";
            if (alarmText.length() > 0) extras[en++] = "stopwatch.fill";
            for (int k = 0; k < en; k++) {
                drawIconAt(cv, extras[k], ex - 6 * d, by + bh / 2f, 12 * d, 0xFFFFFFFF);
                ex -= 15 * d;
            }
            // missed notifications, left of the island, like a normal Android status bar
            if (!(onLock || onHome) || true) {
                float ix = 14 * d + p.measureText("00:00") + 14 * d;
                float limit = (w - (88 + 112 * Math.max(expand, 0)) * d) / 2f - 8 * d;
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
                    android.graphics.drawable.Drawable ic = noteIcons.get(it.pkg);
                    if (ic == null) {
                        try {
                            ic = getPackageManager().getApplicationIcon(it.pkg);
                        } catch (Throwable t) {
                            continue;
                        }
                        noteIcons.put(it.pkg, ic);
                    }
                    ic.setBounds((int) ix, (int) (h2 / 2f - 6 * d), (int) (ix + 12 * d), (int) (h2 / 2f + 6 * d));
                    ic.draw(cv);
                    ix += 16 * d;
                    drawn++;
                }
            }
            p.setColorFilter(null);
            if (pulling) {
                // the panel follows the finger down; it opens fully when released past a short distance
                float shown = Math.max(h2, pullY);
                p.setStyle(Paint.Style.FILL);
                float prog = Math.min(1f, pullY / (160 * d));
                p.setColor(((int) (200 * prog) << 24) | 0x101014);
                cv.drawRect(0, h2, w, shown, p);
                p.setColor(((int) (255 * prog) << 24) | 0xFFFFFF);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(20 * d);
                p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                if (shown > h2 + 40 * d) {
                    cv.drawText(pullRight ? "Control Center" : "Notifications", w / 2f, h2 + 40 * d, p);
                }
                p.setColor(((int) (200 * prog) << 24) | 0xFFFFFF);
                r.set(w / 2f - 18 * d, shown - 8 * d, w / 2f + 18 * d, shown - 4 * d);
                cv.drawRoundRect(r, 2 * d, 2 * d, p);
            }
        }

        /** Tap on the island does what the activity shows: stop the torch, hotspot settings, media pause, open Clock... */
        private boolean islandAction() {
            Context c = getContext();
            try {
                if (islandKind.equals("torch")) {
                    LockScreenActivity.Torch.toggle();
                    refresh();
                    return true;
                }
                if (islandKind.equals("hotspot")) {
                    if (!ClarityController.setHotspot(c, false)) {
                        startActivity(new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    }
                    poll();
                    return true;
                }
                if (islandKind.equals("music")) {
                    for (LumenNotificationListener.Item it : LumenNotificationListener.snapshot()) {
                        String k = (it.pkg + " " + it.label).toLowerCase(java.util.Locale.US);
                        if (!it.actionTitles.isEmpty() && (k.contains("music") || k.contains("player") || k.contains("spotify") || k.contains("audio") || k.contains("youtube"))) {
                            showBanner(it);
                            return true;
                        }
                    }
                    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                    return true;
                }
                if (islandIcon.equals("bluetooth")) {
                    startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                }
            } catch (Throwable ignored) {
                // action not possible on this ROM
            }
            return false;
        }

        private boolean pulling;
        private float pullY;
        private boolean pullRight;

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

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                downY = e.getRawY() - 0;
                downY = e.getY();
                downX = e.getX();
                pulling = false;
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_MOVE) {
                boolean onIsl = Math.abs(downX - getWidth() / 2f) < Cfg.dp(getContext(), 60);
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
                setFull(false);
                invalidate();
                if (from > Cfg.dp(getContext(), 70)) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    startActivity(new Intent(getContext(), NotificationCenterActivity.class)
                            .putExtra(NotificationCenterActivity.EXTRA_PANEL, right ? "control" : "notif")
                            .putExtra("from", (int) from)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP) {
                float dy = e.getY() - downY;
                boolean onIsland = Math.abs(downX - getWidth() / 2f) < Cfg.dp(getContext(), 60);
                boolean tapIsland = onIsland;
                java.util.List<LumenNotificationListener.Item> lv = LumenNotificationListener.live();
                if (tapIsland && Math.abs(dy) < Cfg.dp(getContext(), 8) && expand > 0.5f && !lv.isEmpty()
                        && Cfg.bool(getContext(), ISL_LIVE, true)) {
                    // live activity: the island grows into a banner (with action buttons when the app offers any)
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    showBanner(lv.get(0));
                    return true;
                }
                if (onIsland && Math.abs(dy) < Cfg.dp(getContext(), 8) && expand > 0.5f && islandAction()) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    return true;
                }
                if (dy > Cfg.dp(getContext(), 24) || (onIsland && Math.abs(dy) < Cfg.dp(getContext(), 8))) {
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

    // ------------------------------------------------------------------ floating notification banner

    private void showBanner(final LumenNotificationListener.Item it) {
        h.post(new Runnable() {
            @Override public void run() {
                if (wm == null) {
                    return;
                }
                drop(banner);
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
