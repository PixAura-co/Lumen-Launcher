package com.lumen.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Full-screen replacement lock screen for phones whose system lock is set to None. It matches the active
 * theme: Holo glow-ring on stock, large clock + summary bar + quick buttons on iOS Minimal. It launches on
 * screen-off and boot (ScreenStateReceiver), yields to incoming calls, and puts the screen to sleep after
 * 8 idle seconds with DevicePolicyManager.lockNow() when device admin is granted.
 */
public class LockScreenActivity extends Activity {

    private static final int ACT_HOME = 0;
    private static final int ACT_CLARITY = 1;
    private static final int ACT_NOTIF = 2;
    private LumenNotificationListener.Item pendingOpen;
    private static final long IDLE_SLEEP_MS = 8000;

    private static LockScreenActivity current;

    /** Called by ScreenStateReceiver when a call rings. */
    static void yieldToCall() {
        LockScreenActivity a = current;
        if (a != null) {
            a.finish();
        }
    }

    private boolean tickOn;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable sleepNow = new Runnable() {
        @Override public void run() {
            LauncherDeviceAdminReceiver.lockNow(LockScreenActivity.this);
        }
    };
    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            refreshTexts();
        }
    };

    private boolean ios;
    private TextView clock;
    private TextView date;
    private TextView summary;
    private LinearLayout notifBox;
    private final java.util.Set<String> openStacks = new java.util.HashSet<String>();
    private TextView pill;
    private FrameLayout root;
    private boolean faceTried;
    private FrameLayout padLayer;
    private TextView padTitle;
    private View[] padDots;
    private final StringBuilder entry = new StringBuilder();
    private int pendingAction = ACT_HOME;
    private GlyphButton torchButton;
    private BigClock bigClock;
    private TextView batt;
    private LinearLayout mediaCard;
    private TextView mediaTitle;
    private TextView mediaSub;
    private android.widget.ImageView mediaArt;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        ios = Cfg.ios(this);
        build();
    }

    // ------------------------------------------------------------------ UI

    private void build() {
        root = new FrameLayout(this) {
            private float dy0, dx0;
            private boolean swiping;

            private float rawY0;

            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                switch (e.getAction() & MotionEvent.ACTION_MASK) {
                    case MotionEvent.ACTION_DOWN:
                        dy0 = e.getY();
                        dx0 = e.getX();
                        rawY0 = e.getRawY();
                        swiping = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (!swiping && rawY0 - e.getRawY() > Cfg.dp(LockScreenActivity.this, 28)
                                && Math.abs(e.getX() - dx0) < (rawY0 - e.getRawY())) {
                            swiping = true;
                            return true;
                        }
                        break;
                    default:
                        break;
                }
                return false;
            }

            @Override public boolean onTouchEvent(MotionEvent e) {
                int act = e.getAction() & MotionEvent.ACTION_MASK;
                if (swiping && act == MotionEvent.ACTION_MOVE) {
                    // the whole lock screen follows the finger up and away, like iOS
                    float dy = Math.min(0f, e.getRawY() - rawY0);
                    setTranslationY(dy);
                    setAlpha(1f - Math.min(0.5f, -dy / (getHeight() * 1.2f)));
                    return true;
                }
                if (swiping && (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL)) {
                    swiping = false;
                    if (act == MotionEvent.ACTION_UP && rawY0 - e.getRawY() > Cfg.dp(LockScreenActivity.this, 110)) {
                        if (LockState.hasPin(LockScreenActivity.this)) {
                            snapBack(this);
                            requestUnlock(ACT_HOME);
                        } else {
                            slideAway(ACT_HOME);
                        }
                    } else {
                        snapBack(this);
                    }
                    return true;
                }
                return swiping || super.onTouchEvent(e);
            }
        };
        root.setBackgroundColor(ios ? 0x33000000 : 0xB3000000);
        if (ios) {
            buildIos();
            return;
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Cfg.dp(this, 24), Cfg.dp(this, 36), Cfg.dp(this, 24), 0);

        pill = Ui.text(this, "", 12, 0xFFFFFFFF);
        pill.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 7), Cfg.dp(this, 14), Cfg.dp(this, 7));
        GradientDrawable pg = new GradientDrawable();
        pg.setCornerRadius(Cfg.dp(this, 20));
        pg.setColor(0x33FFFFFF);
        pg.setStroke(1, 0x55FFFFFF);
        pill.setBackground(pg);
        pill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                requestUnlock(ACT_CLARITY);
            }
        });
        col.addView(pill);

        View top = new View(this);
        col.addView(top, new LinearLayout.LayoutParams(1, 0, 1f));

        clock = Ui.text(this, "", ios ? 84 : 72, 0xFFFFFFFF);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setGravity(Gravity.CENTER);
        col.addView(clock);
        date = Ui.text(this, "", ios ? 18 : 16, 0xCCFFFFFF);
        date.setGravity(Gravity.CENTER);
        col.addView(date);

        summary = Ui.text(this, "", 13, 0xFFFFFFFF);
        summary.setGravity(Gravity.CENTER);
        summary.setSingleLine(true);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        int sp = Cfg.dp(this, 14);
        summary.setPadding(sp, Cfg.dp(this, 9), sp, Cfg.dp(this, 9));
        if (ios) {
            GradientDrawable sg = new GradientDrawable();
            sg.setCornerRadius(Cfg.dp(this, 16));
            sg.setColor(0x40FFFFFF);
            sg.setStroke(1, 0x33FFFFFF);
            summary.setBackground(sg);
        }
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Cfg.dp(this, 26);
        col.addView(summary, slp);

        android.widget.ScrollView ns = new android.widget.ScrollView(this);
        ns.setVerticalScrollBarEnabled(false);
        notifBox = new LinearLayout(this);
        notifBox.setOrientation(LinearLayout.VERTICAL);
        ns.addView(notifBox, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.4f);
        nlp.topMargin = Cfg.dp(this, 10);
        col.addView(ns, nlp);


        if (ios) {
            LinearLayout quick = new LinearLayout(this);
            quick.setOrientation(LinearLayout.HORIZONTAL);
            quick.setGravity(Gravity.CENTER);
            quick.addView(quickButton(GlyphButton.CAMERA), quickLp());
            torchButton = quickButton(GlyphButton.TORCH);
            torchButton.setActive(Torch.on);
            quick.addView(torchButton, quickLp());
            quick.addView(quickButton(GlyphButton.CLARITY), quickLp());
            col.addView(quick);
        }

        UnlockView unlock = new UnlockView(this, ios, new UnlockView.Callback() {
            @Override public void onUnlock() {
                requestUnlock(ACT_HOME);
            }
        });
        col.addView(unlock, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 170)));
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }


    // ------------------------------------------------------------------ iOS 27 layout

    private void buildIos() {
        int sh = Insets.screen(this).y;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 10), Cfg.dp(this, 20), 0);

        // Status row: Clarity chip on the left, wifi and battery pill on the right.
        LinearLayout status = new LinearLayout(this);
        status.setGravity(Gravity.CENTER_VERTICAL);
        pill = Ui.text(this, "", 11, 0xFFFFFFFF);
        pill.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 4), Cfg.dp(this, 10), Cfg.dp(this, 4));
        pill.setBackground(Ui.rounded(0x33FFFFFF, Cfg.dp(this, 12)));
        pill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                requestUnlock(ACT_CLARITY);
            }
        });
        pill.setVisibility(View.GONE);
        status.addView(pill);
        status.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        batt = Ui.text(this, "", 12, 0xFF1C1C1E);
        batt.setTypeface(null, Typeface.BOLD);
        batt.setGravity(Gravity.CENTER);
        batt.setBackground(Ui.rounded(0xE6FFFFFF, Cfg.dp(this, 7)));
        batt.setPadding(Cfg.dp(this, 7), Cfg.dp(this, 1), Cfg.dp(this, 7), Cfg.dp(this, 1));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.leftMargin = Cfg.dp(this, 6);
        batt.setVisibility(View.GONE);
        status.addView(batt, bl);
        col.addView(status, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 28)));

        // Date, then the tall clock.
        date = Ui.text(this, "", 19, 0xFFFFFFFF);
        date.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        date.setGravity(Gravity.CENTER);
        date.setPadding(0, Cfg.dp(this, 14), 0, 0);
        col.addView(date);
        clock = new TextView(this);
        bigClock = new BigClock(this);
        col.addView(bigClock, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(sh * 0.23f)));

        android.widget.ScrollView ns = new android.widget.ScrollView(this);
        ns.setVerticalScrollBarEnabled(false);
        ns.setOverScrollMode(View.OVER_SCROLL_NEVER);
        notifBox = new LinearLayout(this);
        notifBox.setOrientation(LinearLayout.VERTICAL);
        ns.addView(notifBox, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams nlp0 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        nlp0.topMargin = Cfg.dp(this, 14);
        col.addView(ns, nlp0);

        // Notification summary card.
        summary = Ui.text(this, "", 13, 0xFFFFFFFF);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        summary.setSingleLine(true);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        summary.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 12), Cfg.dp(this, 16), Cfg.dp(this, 12));
        summary.setBackground(new GlassDrawable(this, summary, Cfg.dp(this, 22), 0x40FFFFFF));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = Cfg.dp(this, 10);
        col.addView(summary, slp);

        // Now playing card (only while music is active).
        mediaCard = new LinearLayout(this);
        mediaCard.setOrientation(LinearLayout.VERTICAL);
        mediaCard.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 14), Cfg.dp(this, 16), Cfg.dp(this, 10));
        mediaCard.setBackground(new GlassDrawable(this, mediaCard, Cfg.dp(this, 26), 0x40FFFFFF));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout art = new FrameLayout(this);
        art.setBackground(Ui.rounded(0x55FFFFFF, Cfg.dp(this, 8)));
        art.addView(new Sf.SymView(this, "music.note", 0xFFFFFFFF), new FrameLayout.LayoutParams(Cfg.dp(this, 46), Cfg.dp(this, 46)));
        mediaArt = new android.widget.ImageView(this);
        mediaArt.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        mediaArt.setVisibility(View.GONE);
        art.addView(mediaArt, new FrameLayout.LayoutParams(Cfg.dp(this, 46), Cfg.dp(this, 46)));
        head.addView(art, new LinearLayout.LayoutParams(Cfg.dp(this, 46), Cfg.dp(this, 46)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(Cfg.dp(this, 12), 0, 0, 0);
        mediaTitle = Ui.text(this, "Now Playing", 16, 0xFFFFFFFF);
        mediaTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mediaTitle.setSingleLine(true);
        mediaSub = Ui.text(this, "", 15, 0xB3FFFFFF);
        mediaSub.setSingleLine(true);
        tx.addView(mediaTitle);
        tx.addView(mediaSub);
        head.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mediaCard.addView(head);
        LinearLayout ctl = new LinearLayout(this);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(0, Cfg.dp(this, 12), 0, Cfg.dp(this, 4));
        ctl.addView(mediaKey("backward.fill", android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS), mediaLp());
        ctl.addView(mediaKey("pause.fill", android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), mediaLp());
        ctl.addView(mediaKey("forward.fill", android.view.KeyEvent.KEYCODE_MEDIA_NEXT), mediaLp());
        mediaCard.addView(ctl);
        mediaCard.setVisibility(View.GONE);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.bottomMargin = Cfg.dp(this, 14);
        col.addView(mediaCard, mlp);

        // Torch left, camera right.
        LinearLayout quick = new LinearLayout(this);
        quick.setGravity(Gravity.CENTER_VERTICAL);
        quick.setPadding(Cfg.dp(this, 26), 0, Cfg.dp(this, 26), 0);
        torchButton = quickButton(GlyphButton.TORCH);
        torchButton.setActive(Torch.on);
        quick.addView(torchButton, new LinearLayout.LayoutParams(Cfg.dp(this, 50), Cfg.dp(this, 50)));
        quick.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        quick.addView(quickButton(GlyphButton.CAMERA), new LinearLayout.LayoutParams(Cfg.dp(this, 50), Cfg.dp(this, 50)));
        col.addView(quick, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        UnlockView unlock = new UnlockView(this, true, new UnlockView.Callback() {
            @Override public void onUnlock() {
                requestUnlock(ACT_HOME);
            }
        });
        col.addView(unlock, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 64)));
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setPadding(0, Insets.statusBar(this) == 0 ? Cfg.dp(this, 8) : 0, 0, 0);
        setContentView(root);
    }

    private LinearLayout.LayoutParams mediaLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Cfg.dp(this, 56), Cfg.dp(this, 40));
        lp.setMargins(Cfg.dp(this, 18), 0, Cfg.dp(this, 18), 0);
        return lp;
    }

    private View mediaKey(String sym, final int keyCode) {
        Sf.SymView v = new Sf.SymView(this, sym, 0xFFFFFFFF).fill(0.7f);
        v.setClickable(true);
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                try {
                    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keyCode));
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keyCode));
                } catch (Throwable ignored) {
                    // no media app listening
                }
            }
        });
        return v;
    }

    /** Picks a title and artist from the newest notification of a music app, if one is posted. */
    private void refreshMedia() {
        if (mediaCard == null) {
            return;
        }
        boolean active = false;
        try {
            active = ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).isMusicActive();
        } catch (Throwable ignored) {
            // treat as silent
        }
        if (!active) {
            mediaCard.setVisibility(View.GONE);
            return;
        }
        String t = "Now Playing";
        String a = "";
        android.graphics.Bitmap bmp = null;
        try {
            LumenNotificationListener.Item m = LumenNotificationListener.media();
            if (m != null) {
                t = m.title.length() > 0 ? m.title : m.label;
                a = m.text.length() > 0 ? m.text : m.label;
                bmp = m.art;
            }
        } catch (Throwable ignored) {
            // listener not connected
        }
        if (bmp != null) {
            mediaArt.setImageBitmap(bmp);
            mediaArt.setVisibility(View.VISIBLE);
        } else {
            mediaArt.setVisibility(View.GONE);
        }
        mediaTitle.setText(t);
        mediaSub.setText(a);
        mediaCard.setVisibility(View.VISIBLE);
    }

    /** The tall, light, champagne-tinted clock of iOS 27: system font stretched vertically with a soft metal gradient. */
    static final class BigClock extends View {
        private String text = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        BigClock(Context c) {
            super(c);
            p.setTextSize(200f);
            p.setTextAlign(Paint.Align.LEFT);
        }

        private static final String[] FACES = {"sans-serif-thin", "sans-serif-light", "sans-serif", "sans-serif"};
        private static final int[] COLORS = {0xFFFFFFFF, 0xFFFFE9C7, 0xFFCFE8FF, 0xFFD8F5DC, 0xFF111111};

        void setText(String t) {
            if (!t.equals(text)) {
                text = t;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            if (text.length() == 0) {
                return;
            }
            android.graphics.Rect b = new android.graphics.Rect();
            p.getTextBounds("0123456789", 0, 10, b);
            float capH = b.height();
            float w = p.measureText(text);
            float sx = getWidth() * 0.94f / w;
            SharedPreferences sp = Cfg.sp(getContext());
            int wt = Math.max(0, Math.min(3, sp.getInt("lk_weight", 1)));
            p.setTypeface(Typeface.create(FACES[wt], wt == 3 ? Typeface.BOLD : Typeface.NORMAL));
            int col = COLORS[Math.max(0, Math.min(COLORS.length - 1, sp.getInt("lk_color", 0)))];
            float scale = sp.getInt("lk_scale", 100) / 100f;
            float sy = Math.min(getHeight() * 0.92f / capH, sx * (sp.getBoolean("lk_tall", true) ? 1.35f : 1f)) * scale;
            sx = Math.min(sx, sx * scale + 0.0001f);
            float top = (getHeight() - capH * sy) / 2f;
            c.save();
            c.translate((getWidth() - w * sx) / 2f, top + capH * sy);
            c.scale(sx, sy);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(0x33000000);
            c.drawText(text, 1.5f, 2.5f, p);
            p.setColor(col);
            c.drawText(text, 0, 0, p);
            p.setShader(null);
            c.restore();
        }
    }

    private LinearLayout.LayoutParams quickLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Cfg.dp(this, 62), Cfg.dp(this, 62));
        lp.setMargins(Cfg.dp(this, 14), Cfg.dp(this, 10), Cfg.dp(this, 14), Cfg.dp(this, 10));
        return lp;
    }

    private GlyphButton quickButton(final int kind) {
        final GlyphButton g = new GlyphButton(this, kind);
        g.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (kind == GlyphButton.CAMERA) {
                    launchCamera();
                } else if (kind == GlyphButton.TORCH) {
                    boolean on = Torch.toggle();
                    g.setActive(on);
                    if (!on && !Torch.lastOk) {
                        Ui.toast(LockScreenActivity.this, "Flashlight unavailable");
                    }
                } else {
                    requestUnlock(ACT_CLARITY);
                }
            }
        });
        return g;
    }

    private void launchCamera() {
        try {
            Intent i = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Ui.toast(this, "No camera app found");
        }
    }

    private void refreshTexts() {
        Date now = new Date();
        String pattern = DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm";
        String hm = new SimpleDateFormat(pattern, Locale.getDefault()).format(now);
        clock.setText(hm);
        if (bigClock != null) {
            bigClock.setText(hm);
        }
        date.setText(new SimpleDateFormat(ios ? "EEE MMM d" : "EEEE, d MMMM", Locale.getDefault()).format(now));
        if (batt != null) {
            Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi != null) {
                int lv = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int sc = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                batt.setText(lv < 0 ? "" : String.valueOf(lv * 100 / Math.max(1, sc)));
            }
        }
        refreshMedia();
        pill.setText(ClarityController.isOn(this) ? "CLARITY ON" : "CLARITY");
        updateSummary(LumenNotificationListener.summary());
    }

    private void updateSummary(String notif) {
        String t = notif;
        if (ios && (t == null || t.length() == 0)) {
            t = "";
        } else if (t == null || t.length() == 0) {
            StringBuilder sb = new StringBuilder();
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (level >= 0 && scale > 0) {
                    sb.append("Battery ").append(level * 100 / scale).append("%");
                }
            }
            try {
                String alarm = Settings.System.getString(getContentResolver(), Settings.System.NEXT_ALARM_FORMATTED);
                if (alarm != null && alarm.length() > 0) {
                    sb.append(sb.length() > 0 ? "  ·  " : "").append("Alarm ").append(alarm);
                }
            } catch (Throwable ignored) {
                // optional
            }
            if (!LumenNotificationListener.isEnabled(this) && ios) {
                sb.append(sb.length() > 0 ? "  ·  " : "").append("Notification summary: grant access in Lumen Settings");
            }
            t = sb.toString();
        }
        summary.setText(t);
        boolean any = rebuildNotifs();
        summary.setVisibility(any || t.length() == 0 ? View.GONE : View.VISIBLE);
    }

    /** Stacked notification cards, grouped per app. Tap a stack to expand it, tap a card to unlock and open it. */
    private boolean rebuildNotifs() {
        if (notifBox == null) {
            return false;
        }
        notifBox.removeAllViews();
        if (!LumenNotificationListener.isEnabled(this)) {
            return false;
        }
        java.util.List<LumenNotificationListener.Item> all = LumenNotificationListener.snapshot();
        if (all.isEmpty()) {
            return false;
        }
        java.util.Map<String, java.util.List<LumenNotificationListener.Item>> groups =
                new java.util.LinkedHashMap<String, java.util.List<LumenNotificationListener.Item>>();
        for (LumenNotificationListener.Item it : all) {
            java.util.List<LumenNotificationListener.Item> l = groups.get(it.pkg + "#" + it.id + "#" + it.time);
            if (l == null) {
                l = new java.util.ArrayList<LumenNotificationListener.Item>();
                groups.put(it.pkg + "#" + it.id + "#" + it.time, l);
            }
            l.add(it);
        }
        for (final java.util.Map.Entry<String, java.util.List<LumenNotificationListener.Item>> g : groups.entrySet()) {
            final java.util.List<LumenNotificationListener.Item> items = g.getValue();
            boolean open = items.size() == 1 || openStacks.contains(g.getKey());
            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            wl.bottomMargin = Cfg.dp(this, 8);
            notifBox.addView(wrap, wl);
            int shown = open ? items.size() : 1;
            for (int i = 0; i < shown; i++) {
                final LumenNotificationListener.Item it = items.get(i);
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 9), Cfg.dp(this, 14), Cfg.dp(this, 9));
                card.setBackground(Ui.notifBg(this, card, Cfg.dp(this, 20), 0x33FFFFFF, true, 0));
                TextView head = Ui.text(this, it.label.toUpperCase(Locale.getDefault())
                        + (!open && items.size() > 1 ? "   " + items.size() + " notifications" : ""), 10, 0xCCFFFFFF);
                card.addView(head);
                if (it.title.length() > 0) {
                    TextView a = Ui.text(this, it.title, 14, 0xFFFFFFFF);
                    a.setTypeface(null, Typeface.BOLD);
                    a.setSingleLine(true);
                    card.addView(a);
                }
                if (it.text.length() > 0) {
                    TextView b = Ui.text(this, it.text, 12, 0xE6FFFFFF);
                    b.setMaxLines(2);
                    card.addView(b);
                }
                final boolean stackClosed = !open;
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (stackClosed) {
                            openStacks.add(g.getKey());
                            rebuildNotifs();
                        } else {
                            openNotification(it);
                        }
                    }
                });
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) {
                    cl.topMargin = Cfg.dp(this, 5);
                }
                wrap.addView(card, cl);
            }
            if (!open) {
                for (int i = 1; i <= Math.min(2, items.size() - 1); i++) {
                    View layer = new View(this);
                    layer.setBackground(Cfg.bool(this, Cfg.NOTIF_SOLID, true) ? Ui.notifBg(this, layer, Cfg.dp(this, 14), 0, true, i * 3)
                            : Ui.rounded(0x33FFFFFF - (i * 0x0A000000), Cfg.dp(this, 14)));
                    LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 9));
                    ll.setMargins(Cfg.dp(this, 10 * i), -Cfg.dp(this, 4), Cfg.dp(this, 10 * i), 0);
                    wrap.addView(layer, ll);
                }
            }
        }
        return true;
    }

    private void openNotification(final LumenNotificationListener.Item it) {
        pendingOpen = it;
        requestUnlock(ACT_NOTIF);
    }

    // ------------------------------------------------------------------ PIN pad

    private void snapBack(View v) {
        v.animate().translationY(0f).alpha(1f).setDuration(220).start();
    }

    /** Lock screen slides up and off the screen, then the unlock completes. */
    private void slideAway(final int action) {
        if (root == null) {
            completeUnlock(action);
            return;
        }
        pendingAction = action;
        root.animate().translationY(-root.getHeight()).alpha(0f).setDuration(260).setInterpolator(new android.view.animation.AccelerateInterpolator(1.2f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        completeUnlock(action);
                    }
                }).start();
    }

    private void requestUnlock(int action) {
        pendingAction = action;
        if (LockState.hasPin(this)) {
            showPad();
        } else {
            slideAway(action);
        }
    }

    private void completeUnlock(int action) {
        LockState.unlock(this);
        if (action == ACT_CLARITY) {
            Intent i = new Intent(this, MainActivity.class);
            i.putExtra(MainActivity.EXTRA_TOGGLE_CLARITY, true);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        }
        if (action == ACT_NOTIF && pendingOpen != null) {
            try {
                if (pendingOpen.intent != null) {
                    pendingOpen.intent.send();
                }
            } catch (Throwable ignored) {
                // intent expired
            }
            pendingOpen = null;
        }
        finish();
        overridePendingTransition(0, 0);
    }

    private void showPad() {
        if (padLayer != null) {
            return;
        }
        entry.setLength(0);
        padLayer = new FrameLayout(this);
        padLayer.setBackgroundColor(0xF2000000);
        padLayer.setClickable(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Cfg.dp(this, 24), Cfg.dp(this, 40), Cfg.dp(this, 24), Cfg.dp(this, 20));

        padTitle = Ui.text(this, "Enter PIN", 20, 0xFFFFFFFF);
        box.addView(padTitle);

        LinearLayout dots = new LinearLayout(this);
        dots.setGravity(Gravity.CENTER);
        padDots = new View[4];
        for (int i = 0; i < 4; i++) {
            View d = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Cfg.dp(this, 14), Cfg.dp(this, 14));
            lp.setMargins(Cfg.dp(this, 10), Cfg.dp(this, 26), Cfg.dp(this, 10), Cfg.dp(this, 26));
            dots.addView(d, lp);
            padDots[i] = d;
        }
        box.addView(dots);
        paintDots();

        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"Cancel", "0", "Del"}};
        for (String[] rowKeys : keys) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER);
            for (final String k : rowKeys) {
                TextView t = Ui.text(this, k, k.length() > 1 ? 14 : 28, 0xFFFFFFFF);
                t.setGravity(Gravity.CENTER);
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(k.length() > 1 ? 0x00000000 : 0x26FFFFFF);
                t.setBackground(bg);
                t.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        onKey(k);
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Cfg.dp(this, 74), Cfg.dp(this, 74));
                lp.setMargins(Cfg.dp(this, 9), Cfg.dp(this, 7), Cfg.dp(this, 9), Cfg.dp(this, 7));
                row.addView(t, lp);
            }
            box.addView(row);
        }
        padLayer.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(padLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        scheduleSleep();
    }

    private void hidePad() {
        if (padLayer != null) {
            root.removeView(padLayer);
            padLayer = null;
        }
        entry.setLength(0);
    }

    private void paintDots() {
        for (int i = 0; i < padDots.length; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            if (i < entry.length()) {
                g.setColor(0xFFFFFFFF);
            } else {
                g.setColor(0x00000000);
                g.setStroke(2, 0xAAFFFFFF);
            }
            padDots[i].setBackground(g);
        }
    }

    private void onKey(String k) {
        scheduleSleep();
        if ("Cancel".equals(k)) {
            hidePad();
            return;
        }
        if ("Del".equals(k)) {
            if (entry.length() > 0) {
                entry.setLength(entry.length() - 1);
            }
            paintDots();
            return;
        }
        int wait = LockState.lockoutSeconds();
        if (wait > 0) {
            padTitle.setText("Try again in " + wait + "s");
            return;
        }
        if (entry.length() < 4) {
            entry.append(k);
            paintDots();
        }
        if (entry.length() == 4) {
            if (LockState.checkPin(this, entry.toString())) {
                completeUnlock(pendingAction);
            } else {
                int w = LockState.lockoutSeconds();
                padTitle.setText(w > 0 ? "Too many attempts, wait " + w + "s" : "Wrong PIN");
                entry.setLength(0);
                paintDots();
                ValueAnimator shake = ValueAnimator.ofFloat(0f, 1f);
                shake.setDuration(300);
                final View target = padDots[0].getParent() instanceof View ? (View) padDots[0].getParent() : null;
                shake.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(ValueAnimator a) {
                        if (target != null) {
                            float f = (Float) a.getAnimatedValue();
                            target.setTranslationX((float) Math.sin(f * Math.PI * 6) * Cfg.dp(LockScreenActivity.this, 12) * (1 - f));
                        }
                    }
                });
                shake.addListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator a) {
                        if (target != null) {
                            target.setTranslationX(0);
                        }
                    }
                });
                shake.start();
            }
        }
    }

    /** Looks for the face; one automatic second try when no face was seen at all (phone still being raised). */
    private void startFace(final int attempt) {
        SystemUiOverlayService.flash("lock.fill", "Face ID", 9000);
        FaceUnlock.verify(this, new FaceUnlock.Result() {
            @Override public void done(boolean match) {
                if (isFinishing()) {
                    return;
                }
                if (match) {
                    SystemUiOverlayService.flash("lock.open.fill", "Unlocked", 900);
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (!isFinishing()) slideAway(ACT_HOME);
                        }
                    }, 380);
                } else if (attempt == 0 && FaceUnlock.status.startsWith("No face") && current == LockScreenActivity.this) {
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (!isFinishing() && current == LockScreenActivity.this && faceTried) {
                                startFace(1);
                            }
                        }
                    }, 500);
                } else {
                    SystemUiOverlayService.flash("lock.fill", "Try again", 1600);
                    if (FaceUnlock.status.length() > 0) {
                        android.widget.Toast tt = android.widget.Toast.makeText(getApplicationContext(), FaceUnlock.status, android.widget.Toast.LENGTH_SHORT);
                        tt.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, Cfg.dp(LockScreenActivity.this, 120));
                        tt.show();
                    }
                }
            }
        });
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onResume() {
        SystemUiOverlayService.lock(true);
        super.onResume();
        current = this;
        if (!LockState.shouldEnforce(this)) {
            finish();
            return;
        }
        if (tickOn) {
            try {
                unregisterReceiver(tick);
            } catch (Throwable ignored) {
                // not registered
            }
            tickOn = false;
        }
        try {
            registerReceiver(tick, new IntentFilter(Intent.ACTION_TIME_TICK));
            tickOn = true;
        } catch (Throwable ignored) {
            // clock still refreshes on resume
        }
        if (FaceUnlock.enabled(this) && !faceTried) {
            faceTried = true;
            try {
                startFace(0);
            } catch (Throwable t) {
                faceTried = false;
            }
        }
        LumenNotificationListener.setListener(new LumenNotificationListener.Listener() {
            @Override public void onChanged(String s) {
                updateSummary(s);
            }
        });
        try {
            refreshTexts();
            if (torchButton != null) {
                torchButton.setActive(Torch.on);
            }
        } catch (Throwable ignored) {
            // never crash the lock screen over a label
        }
        scheduleSleep();
    }

    @Override
    protected void onPause() {
        faceTried = false;
        FaceUnlock.cancel();
        SystemUiOverlayService.lock(false);
        super.onPause();
        handler.removeCallbacks(sleepNow);
        LumenNotificationListener.setListener(null);
        if (tickOn) {
            tickOn = false;
            try {
                unregisterReceiver(tick);
            } catch (Throwable ignored) {
                // not registered
            }
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (current == this) {
            current = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (padLayer != null) {
            hidePad();
        }
        // Back never leaves the lock screen.
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN || ev.getAction() == MotionEvent.ACTION_MOVE) {
            scheduleSleep();
        }
        return super.dispatchTouchEvent(ev);
    }

    /** Restarts the 8-second idle countdown that ends in lockNow(). */
    private void scheduleSleep() {
        handler.removeCallbacks(sleepNow);
        if (!LockState.ringing) {
            handler.postDelayed(sleepNow, IDLE_SLEEP_MS);
        }
    }

    // ------------------------------------------------------------------ torch

    /** Flashlight through the legacy Camera API, which is the only one KitKat has. */
    static final class Torch {
        static boolean on;
        static boolean lastOk = true;
        private static Camera cam;

        static boolean toggle() {
            if (on) {
                off();
                lastOk = true;
                return false;
            }
            try {
                cam = Camera.open();
                Camera.Parameters p = cam.getParameters();
                p.setFlashMode(Camera.Parameters.FLASH_MODE_TORCH);
                cam.setParameters(p);
                try {
                    cam.setPreviewTexture(new SurfaceTexture(0));
                } catch (Throwable ignored) {
                    // some devices light the torch without a preview surface
                }
                cam.startPreview();
                on = true;
                lastOk = true;
            } catch (Throwable t) {
                off();
                lastOk = false;
            }
            return on;
        }

        static void off() {
            if (cam != null) {
                try {
                    cam.stopPreview();
                } catch (Throwable ignored) {
                    // already stopped
                }
                try {
                    cam.release();
                } catch (Throwable ignored) {
                    // already released
                }
                cam = null;
            }
            on = false;
        }
    }

    // ------------------------------------------------------------------ custom views

    /** Round quick-launch button with a drawn (not emoji) glyph. */
    static final class GlyphButton extends View {
        static final int CAMERA = 0;
        static final int TORCH = 1;
        static final int CLARITY = 2;
        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean active;

        GlyphButton(Context c, int kind) {
            super(c);
            this.kind = kind;
            setClickable(true);
        }

        void setActive(boolean a) {
            active = a;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(active ? 0xE6FFFFFF : (isPressed() ? 0x66FFFFFF : 0x40FFFFFF));
            c.drawCircle(cx, cy, Math.min(cx, cy), paint);
            if (kind == CAMERA || kind == TORCH) {
                Sf.draw(getContext(), c, kind == CAMERA ? "camera.fill" : "flashlight.on.fill", cx, cy,
                        Math.min(cx, cy) * 0.95f, active ? 0xFF000000 : 0xFFFFFFFF);
                return;
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(active ? 0xFF000000 : 0xFFFFFFFF);
            c.save();
            c.translate(cx, cy);
            if (kind == CAMERA) {
                c.drawRoundRect(new RectF(-13 * d, -8 * d, 13 * d, 11 * d), 3 * d, 3 * d, paint);
                c.drawCircle(0, 2 * d, 5 * d, paint);
                c.drawLine(-5 * d, -8 * d, -3 * d, -12 * d, paint);
                c.drawLine(-3 * d, -12 * d, 3 * d, -12 * d, paint);
                c.drawLine(3 * d, -12 * d, 5 * d, -8 * d, paint);
            } else if (kind == TORCH) {
                Path p = new Path();
                p.moveTo(-8 * d, -13 * d);
                p.lineTo(8 * d, -13 * d);
                p.lineTo(8 * d, -7 * d);
                p.lineTo(4 * d, -3 * d);
                p.lineTo(4 * d, 13 * d);
                p.lineTo(-4 * d, 13 * d);
                p.lineTo(-4 * d, -3 * d);
                p.lineTo(-8 * d, -7 * d);
                p.close();
                c.drawPath(p, paint);
                c.drawLine(0, 1 * d, 0, 5 * d, paint);
            } else {
                c.drawCircle(0, 0, 12 * d, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(0, 0, 3.5f * d, paint);
            }
            c.restore();
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            invalidate();
        }
    }

    /** Drag-up unlock handle: Holo glow ring on stock, a slim bar on iOS. */
    static final class UnlockView extends View {
        interface Callback {
            void onUnlock();
        }

        private final boolean ios;
        private final Callback cb;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private float dragY;
        private float startY;
        private boolean dragging;
        private Shader glow;

        UnlockView(Context c, boolean ios, Callback cb) {
            super(c);
            this.ios = ios;
            this.cb = cb;
            this.d = c.getResources().getDisplayMetrics().density;
        }

        private float restY() {
            return ios ? getHeight() - 16 * d : getHeight() - 52 * d;
        }

        private float threshold() {
            return 110 * d;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            glow = new RadialGradient(0, 0, 70 * d, new int[]{0xCC33B5E5, 0x4433B5E5, 0x0033B5E5},
                    new float[]{0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getAction() & MotionEvent.ACTION_MASK) {
                case MotionEvent.ACTION_DOWN:
                    if (Math.abs(e.getY() - restY()) > 90 * d) {
                        return false;
                    }
                    dragging = true;
                    startY = e.getY();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) {
                        dragY = Math.min(0, e.getY() - startY);
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (!dragging) {
                        return false;
                    }
                    dragging = false;
                    if (-dragY >= threshold() && e.getAction() == MotionEvent.ACTION_UP) {
                        cb.onUnlock();
                    }
                    springBack();
                    return true;
                default:
                    return true;
            }
        }

        private void springBack() {
            ValueAnimator a = ValueAnimator.ofFloat(dragY, 0f);
            a.setDuration(180);
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator v) {
                    dragY = (Float) v.getAnimatedValue();
                    invalidate();
                }
            });
            a.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f;
            float cy = restY() + dragY;
            float prog = Math.min(1f, -dragY / threshold());
            if (ios) {
                return; // Lumen's own gesture bar is the only one; no second pill on the lock screen
            }
            // Holo glow ring.
            for (int i = 1; i <= 3; i++) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.5f * d);
                paint.setColor((((int) (150 * (1f - prog) / i)) << 24) | 0xFFFFFF);
                float y = restY() - (28 + i * 18) * d;
                float s = 6 * d;
                Path chev = new Path();
                chev.moveTo(cx - s, y + s / 2);
                chev.lineTo(cx, y - s / 2);
                chev.lineTo(cx + s, y + s / 2);
                c.drawPath(chev, paint);
            }
            c.save();
            c.translate(cx, cy);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(glow);
            c.drawCircle(0, 0, 70 * d, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * d);
            paint.setColor(0xFF33B5E5);
            c.drawCircle(0, 0, 34 * d, paint);
            // Padlock.
            paint.setColor(0xFFFFFFFF);
            paint.setStrokeWidth(2.5f * d);
            c.drawArc(new RectF(-6 * d, -15 * d, 6 * d, -3 * d), 180, 180, false, paint);
            c.drawLine(-6 * d, -9 * d, -6 * d, -2 * d, paint);
            c.drawLine(6 * d, -9 * d, 6 * d, -2 * d, paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(-10 * d, -3 * d, 10 * d, 12 * d), 2.5f * d, 2.5f * d, paint);
            c.restore();
        }
    }
}
