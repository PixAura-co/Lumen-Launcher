package com.lumen.launcher;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pull-down Control Center plus stacked Notification Center in one glass page. Real toggles (Wi-Fi, Bluetooth,
 * Hotspot, Flashlight, Sync, Night Shield, Battery Saver, Turbo Clean), real brightness and volume sliders, and
 * notifications grouped per app into collapsible stacks. Swipe a notification left to dismiss it.
 */
public class NotificationCenterActivity extends Activity {

    static final String EXTRA_MODE = "mode";
    static final int MODE_NOTIFS = 0;
    static final int MODE_CONTROL = 1;

    private int mode;
    private LinearLayout root;
    private LinearLayout tiles;
    private LinearLayout stacks;
    private final List<String> expanded = new ArrayList<String>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_NOTIFS);
        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Cfg.dp(this, 14), Insets.statusBar(this) + Cfg.dp(this, 10), Cfg.dp(this, 14),
                Insets.navBar(this) + Cfg.dp(this, 40));
        sv.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
        sv.setBackground(new GlassDrawable(this, sv, 0, Ui.glassTint()));
        build();
        sv.setTranslationY(-Insets.screen(this).y);
        ObjectAnimator.ofFloat(sv, "translationY", -Insets.screen(this).y, 0).setDuration(260).start();
        sv.setOnTouchListener(new SwipeUpClose());
    }

    @Override
    protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        setIntent(in);
        mode = in.getIntExtra(EXTRA_MODE, MODE_NOTIFS);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
        LumenNotificationListener.setListener(new LumenNotificationListener.Listener() {
            @Override public void onChanged(String s) {
                buildStacks();
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        LumenNotificationListener.setListener(null);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }

    /** Swipe up anywhere on the page closes it. */
    private final class SwipeUpClose implements View.OnTouchListener {
        private float downY;

        @Override public boolean onTouch(View v, MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                downY = e.getRawY();
            } else if (e.getAction() == MotionEvent.ACTION_UP && downY - e.getRawY() > Cfg.dp(NotificationCenterActivity.this, 140)) {
                finish();
            }
            return false;
        }
    }

    private void build() {
        root.removeAllViews();
        boolean control = mode == MODE_CONTROL;
        TextView t = Ui.text(this, control ? "Control Center" : "Notifications", 22, Ui.FG);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setPadding(Cfg.dp(this, 6), 0, 0, Cfg.dp(this, 8));
        t.setGravity(control ? Gravity.RIGHT : Gravity.LEFT);
        root.addView(t);
        stacks = null;
        tiles = null;
        if (!control) {
            stacks = new LinearLayout(this);
            stacks.setOrientation(LinearLayout.VERTICAL);
            root.addView(stacks);
            buildStacks();
            return;
        }
        // Compact, right-aligned panel so it is not zoomed in on a small screen.
        tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.VERTICAL);
        tiles.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 8), Cfg.dp(this, 6), Cfg.dp(this, 4));
        tiles.setBackground(new GlassDrawable(this, tiles, Cfg.dp(this, 20), (Ui.light ? 0x99FFFFFF : 0x22FFFFFF)));
        root.addView(tiles);
        buildTiles();

        LinearLayout sl = new LinearLayout(this);
        sl.setOrientation(LinearLayout.VERTICAL);
        sl.setBackground(new GlassDrawable(this, sl, Cfg.dp(this, 20), (Ui.light ? 0x99FFFFFF : 0x22FFFFFF)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Cfg.dp(this, 10);
        root.addView(sl, lp);
        sl.addView(Ui.sliderRow(this, Glyph.SUN, 0xFFFF9F0A, "Brightness", brightness(), 255, new IosSlider.Listener() {
            @Override public void onChange(int v, boolean u) {
                setBrightness(v);
            }
        }));
        final AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        sl.addView(Ui.sliderRow(this, Glyph.VOLUME, 0xFF0A84FF, "Volume", am.getStreamVolume(AudioManager.STREAM_MUSIC),
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean u) {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    }
                }));
    }

    // ------------------------------------------------------------------ tiles

    private int brightness() {
        try {
            return Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
        } catch (Throwable t) {
            return 128;
        }
    }

    private void setBrightness(int v) {
        v = Math.max(1, v);
        try {
            Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
            Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, v);
        } catch (Throwable ignored) {
            // WRITE_SETTINGS unavailable
        }
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = v / 255f;
        getWindow().setAttributes(lp);
    }

    private interface Tap {
        boolean tap(); // returns the new active state
    }

    private void buildTiles() {
        if (tiles == null) {
            return;
        }
        tiles.removeAllViews();
        final WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        LinearLayout r1 = new LinearLayout(this);
        LinearLayout r2 = new LinearLayout(this);
        tiles.addView(r1);
        tiles.addView(r2);
        r1.addView(tile(Glyph.WIFI, "Wi-Fi", wm != null && wm.isWifiEnabled(), new Tap() {
            @Override public boolean tap() {
                boolean to = !wm.isWifiEnabled();
                wm.setWifiEnabled(to);
                return to;
            }
        }));
        r1.addView(tile(Glyph.BLUETOOTH, "Bluetooth", btOn(), new Tap() {
            @Override public boolean tap() {
                BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
                if (a == null) {
                    return false;
                }
                if (a.isEnabled()) {
                    a.disable();
                    return false;
                }
                a.enable();
                return true;
            }
        }));
        r1.addView(tile(Glyph.GLOBE, "Hotspot", ClarityController.isHotspotEnabled(this), new Tap() {
            @Override public boolean tap() {
                boolean to = !ClarityController.isHotspotEnabled(NotificationCenterActivity.this);
                if (!ClarityController.setHotspot(NotificationCenterActivity.this, to)) {
                    startActivity(ClarityController.tetherSettingsIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return !to;
                }
                return to;
            }
        }));
        r1.addView(tile(Glyph.TORCH, "Torch", LockScreenActivity.Torch.on, new Tap() {
            @Override public boolean tap() {
                return LockScreenActivity.Torch.toggle();
            }
        }));
        r2.addView(tile(Glyph.DOWNLOAD, "Sync", ContentResolver.getMasterSyncAutomatically(), new Tap() {
            @Override public boolean tap() {
                boolean to = !ContentResolver.getMasterSyncAutomatically();
                ContentResolver.setMasterSyncAutomatically(to);
                return to;
            }
        }));
        r2.addView(tile(Glyph.MOON, "Night", NightShield.mode(this) != NightShield.MODE_OFF, new Tap() {
            @Override public boolean tap() {
                boolean to = NightShield.mode(NotificationCenterActivity.this) == NightShield.MODE_OFF;
                if (to && !NightShield.canDraw(NotificationCenterActivity.this)) {
                    startActivity(NightShield.permissionIntent(NotificationCenterActivity.this));
                    return false;
                }
                Cfg.sp(NotificationCenterActivity.this).edit().putInt(NightShield.MODE, to ? NightShield.MODE_ALWAYS : 0).apply();
                NightShield.evaluate(NotificationCenterActivity.this);
                return to;
            }
        }));
        r2.addView(tile(Glyph.BATTERY, "Saver", PowerModes.saverActive(this), new Tap() {
            @Override public boolean tap() {
                boolean to = !Cfg.bool(NotificationCenterActivity.this, PowerModes.SAVER, false);
                PowerModes.setSaver(NotificationCenterActivity.this, to);
                return to;
            }
        }));
        r2.addView(tile(Glyph.BOLT, "Clean", false, new Tap() {
            @Override public boolean tap() {
                Ui.toast(NotificationCenterActivity.this, "Cleaning...");
                new Thread(new Runnable() {
                    @Override public void run() {
                        DeepPurgeEngine.purge(NotificationCenterActivity.this);
                        final StorageCleaner.Result sr = StorageCleaner.run(NotificationCenterActivity.this, true);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                Ui.toastLong(NotificationCenterActivity.this, "Apps purged, " + StorageCleaner.human(sr.bytes) + " of cache removed");
                            }
                        });
                    }
                }).start();
                return false;
            }
        }));
    }

    private static boolean btOn() {
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            return a != null && a.isEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    private View tile(int glyph, String label, boolean active, final Tap tap) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(0, Cfg.dp(this, 6), 0, Cfg.dp(this, 6));
        final int sz = Cfg.dp(this, 42);
        final Glyph g = new Glyph(this, glyph, Ui.FG, 0);
        final FrameLayoutBox box = new FrameLayoutBox(this, g, active);
        col.addView(box, new LinearLayout.LayoutParams(sz, sz));
        TextView t = Ui.text(this, label, 10, Ui.FG);
        t.setPadding(0, Cfg.dp(this, 3), 0, 0);
        col.addView(t);
        col.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    box.setOn(tap.tap());
                } catch (Throwable ex) {
                    Ui.toast(NotificationCenterActivity.this, "Not available on this phone");
                }
            }
        });
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return col;
    }

    /** Round glass tile that turns blue when active. */
    private static final class FrameLayoutBox extends android.widget.FrameLayout {
        private boolean on;

        private final View glyph;

        FrameLayoutBox(Context c, View glyph, boolean on) {
            super(c);
            this.glyph = glyph;
            int p = Cfg.dp(c, 10);
            setPadding(p, p, p, p);
            addView(glyph);
            setOn(on);
        }

        void setOn(boolean v) {
            on = v;
            setBackground(Ui.rounded(on ? Ui.BLUE : Ui.TILE, Cfg.dp(getContext(), 21)));
            if (glyph instanceof Glyph) {
                ((Glyph) glyph).setColor(on ? 0xFFFFFFFF : Ui.FG);
            }
        }
    }

    // ------------------------------------------------------------------ stacked notifications

    private void buildStacks() {
        if (stacks == null) {
            return;
        }
        stacks.removeAllViews();
        if (!LumenNotificationListener.isEnabled(this)) {
            stacks.addView(glassNote("Allow notification access to see notifications here.", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        startActivity(LumenNotificationListener.settingsIntent());
                    } catch (Throwable t) {
                        Ui.toast(NotificationCenterActivity.this, "Not available on this ROM");
                    }
                }
            }));
            return;
        }
        List<LumenNotificationListener.Item> all = LumenNotificationListener.snapshot();
        if (all.isEmpty()) {
            stacks.addView(glassNote("No new notifications", null));
            return;
        }
        Map<String, List<LumenNotificationListener.Item>> groups = new LinkedHashMap<String, List<LumenNotificationListener.Item>>();
        for (LumenNotificationListener.Item it : all) {
            List<LumenNotificationListener.Item> l = groups.get(it.pkg);
            if (l == null) {
                l = new ArrayList<LumenNotificationListener.Item>();
                groups.put(it.pkg, l);
            }
            l.add(it);
        }
        for (Map.Entry<String, List<LumenNotificationListener.Item>> g : groups.entrySet()) {
            stacks.addView(stack(g.getKey(), g.getValue()));
        }
        TextView clear = Ui.text(this, "Clear all", 15, Ui.FG);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(0, Cfg.dp(this, 12), 0, Cfg.dp(this, 12));
        clear.setBackground(new GlassDrawable(this, clear, Cfg.dp(this, 22), 0x33FFFFFF));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.topMargin = Cfg.dp(this, 10);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LumenNotificationListener.dismissAll();
                stacks.removeAllViews();
                stacks.addView(glassNote("No new notifications", null));
            }
        });
        stacks.addView(clear, cl);
    }

    private View glassNote(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 14, Ui.SUB);
        t.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 16), Cfg.dp(this, 16), Cfg.dp(this, 16));
        t.setBackground(new GlassDrawable(this, t, Cfg.dp(this, 20), (Ui.light ? 0x99FFFFFF : 0x22FFFFFF)));
        if (l != null) {
            t.setOnClickListener(l);
        }
        return t;
    }

    private View stack(final String pkg, final List<LumenNotificationListener.Item> items) {
        final boolean open = expanded.contains(pkg) || items.size() == 1;
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        wl.bottomMargin = Cfg.dp(this, 10);
        wrap.setLayoutParams(wl);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 10), Cfg.dp(this, 14), Cfg.dp(this, 10));
        card.setBackground(new GlassDrawable(this, card, Cfg.dp(this, 20), (Ui.light ? 0xB3FFFFFF : 0x26FFFFFF)));
        TextView head = Ui.text(this, items.get(0).label.toUpperCase() + (items.size() > 1 ? "   " + items.size() : ""), 11, Ui.SUB);
        card.addView(head);
        int shown = open ? items.size() : 1;
        for (int i = 0; i < shown; i++) {
            card.addView(row(items.get(i)));
        }
        if (!open) {
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    expanded.add(pkg);
                    buildStacks();
                }
            });
        }
        wrap.addView(card);
        if (!open) {
            // two thin "layers" under the top card give the stacked look
            for (int i = 1; i <= Math.min(2, items.size() - 1); i++) {
                View layer = new View(this);
                layer.setBackground(new GlassDrawable(this, layer, Cfg.dp(this, 16), (Ui.light ? 0x66FFFFFF : 0x1AFFFFFF)));
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 8));
                ll.setMargins(Cfg.dp(this, 8 * i), -Cfg.dp(this, 2), Cfg.dp(this, 8 * i), 0);
                wrap.addView(layer, ll);
            }
        }
        return wrap;
    }

    private View row(final LumenNotificationListener.Item it) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, Cfg.dp(this, 6), 0, Cfg.dp(this, 4));
        if (it.title.length() > 0) {
            TextView a = Ui.text(this, it.title, 15, Ui.FG);
            a.setTypeface(null, android.graphics.Typeface.BOLD);
            a.setSingleLine(true);
            r.addView(a);
        }
        if (it.text.length() > 0) {
            TextView b = Ui.text(this, it.text, 13, Ui.SUB);
            b.setMaxLines(2);
            r.addView(b);
        }
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (it.intent != null) {
                        it.intent.send();
                    }
                } catch (Throwable ignored) {
                    // intent expired
                }
                finish();
            }
        });
        r.setOnTouchListener(new View.OnTouchListener() {
            private float downX;

            @Override public boolean onTouch(final View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX;
                        if (dx < -Cfg.dp(NotificationCenterActivity.this, 12)) {
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                            v.setTranslationX(dx);
                            v.setAlpha(1f - Math.min(1f, -dx / v.getWidth()));
                            return true;
                        }
                        return false;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (v.getTranslationX() < -v.getWidth() * 0.4f) {
                            LumenNotificationListener.dismiss(it);
                            v.animate().translationX(-v.getWidth()).alpha(0f).setDuration(160)
                                    .withEndAction(new Runnable() {
                                        @Override public void run() {
                                            buildStacks();
                                        }
                                    });
                            return true;
                        }
                        v.animate().translationX(0).alpha(1f).setDuration(140);
                        return false;
                    default:
                        return false;
                }
            }
        });
        return r;
    }
}
