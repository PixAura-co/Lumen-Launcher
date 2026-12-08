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
import android.widget.FrameLayout;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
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
 dev/ios27-pass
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

        // Top bar: + on the left, power on the right.
        FrameLayout top = new FrameLayout(this);
        top.addView(roundIcon("plus", false), new FrameLayout.LayoutParams(Cfg.dp(this, 34), Cfg.dp(this, 34), Gravity.LEFT));
        View pw = roundIcon("power", false);
        pw.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(NotificationCenterActivity.this, LauncherSettingsActivity.class));
                finish();
            }
        });
        top.addView(pw, new FrameLayout.LayoutParams(Cfg.dp(this, 34), Cfg.dp(this, 34), Gravity.RIGHT));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.bottomMargin = Cfg.dp(this, 14);
        root.addView(top, tl);

        CcGrid grid = new CcGrid(this);
        tilesGrid = grid;
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        buildGrid(grid);

        TextView n = Ui.text(this, "Notifications", 20, Ui.FG);
        n.setTypeface(null, android.graphics.Typeface.BOLD);
        n.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 26), 0, Cfg.dp(this, 8));
        root.addView(n);
        stacks = new LinearLayout(this);
        stacks.setOrientation(LinearLayout.VERTICAL);
        root.addView(stacks);
        buildStacks();
 main
    }

    private CcGrid tilesGrid;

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

 dev/ios27-pass
    private void buildTiles() {
        if (tiles == null) {
            return;
        }
        tiles.removeAllViews();

    private View roundIcon(String sym, boolean on) {
        CcTile t = new CcTile(this, sym, null, null, on, 0xFFFFFFFF);
        return t;
    }

    private static boolean btOn() {
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            return a != null && a.isEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean dataOn() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm.getNetworkInfo(android.net.ConnectivityManager.TYPE_MOBILE);
            return ni != null && ni.isConnected();
        } catch (Throwable t) {
            return false;
        }
    }

    private void cell(CcGrid g, View v, int col, int row, int cs, int rs) {
        g.addView(v, new CcGrid.Lp(col, row, cs, rs));
    }

    private void buildGrid(CcGrid g) {
 main
        final WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        final AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        // Connectivity group (2x2).
        CcGroup conn = new CcGroup(this);
        conn.add(new CcTile(this, "airplane", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return false;
            }
        }, false, 0xFFFF9F0A), 0, 0);
        conn.add(new CcTile(this, "personalhotspot", null, new Tap() {
            @Override public boolean tap() {
                boolean to = !ClarityController.isHotspotEnabled(NotificationCenterActivity.this);
                if (!ClarityController.setHotspot(NotificationCenterActivity.this, to)) {
                    startActivity(ClarityController.tetherSettingsIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return !to;
                }
                return to;
            }
        }, ClarityController.isHotspotEnabled(this), 0xFF0A84FF), 1, 0);
        conn.add(new CcTile(this, "wifi", null, new Tap() {
            @Override public boolean tap() {
                boolean to = !wm.isWifiEnabled();
                wm.setWifiEnabled(to);
                return to;
            }
        }, wm != null && wm.isWifiEnabled(), 0xFF0A84FF), 0, 1);
        conn.add(new CcTile(this, "bluetooth", null, new Tap() {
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
        }, btOn(), 0xFF0A84FF), 1, 1);
        cell(g, conn, 0, 0, 2, 2);

        // Media tile (2x2).
        cell(g, new MediaTile(this), 2, 0, 2, 2);

        // Round: rotation lock, silent.
        cell(g, new CcTile(this, "lock.rotation", null, new Tap() {
            @Override public boolean tap() {
                try {
                    int cur = Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1);
                    Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, cur == 1 ? 0 : 1);
                    return cur == 1;
                } catch (Throwable t) {
                    return false;
                }
            }
        }, rotationLocked(), 0xFFFF453A), 0, 2, 1, 1);
        cell(g, new CcTile(this, "bell.fill", null, new Tap() {
            @Override public boolean tap() {
                boolean silent = am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
                am.setRingerMode(silent ? AudioManager.RINGER_MODE_NORMAL : AudioManager.RINGER_MODE_SILENT);
                return !silent;
            }
        }, am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL, 0xFFFF453A), 1, 2, 1, 1);
        // Focus pill (Clarity Mode).
        cell(g, new CcTile(this, "moon.fill", "Focus", new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, MainActivity.class)
                        .putExtra(MainActivity.EXTRA_TOGGLE_CLARITY, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                finish();
                return false;
            }
        }, ClarityController.isOn(this), 0xFF5E5CE6), 0, 3, 2, 1);

        // Brightness and volume sliders.
        cell(g, new VSlider(this, "sun.max.fill", brightness(), 255, new IosSlider.Listener() {
            @Override public void onChange(int v, boolean u) {
                setBrightness(v);
            }
        }), 2, 2, 1, 2);
        cell(g, new VSlider(this, "speaker.wave.2.fill", am.getStreamVolume(AudioManager.STREAM_MUSIC),
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), new IosSlider.Listener() {
            @Override public void onChange(int v, boolean u) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
            }
        }), 3, 2, 1, 2);

        // Bluetooth pill, Lumi, calculator.
        cell(g, new CcTile(this, "bluetooth", "Bluetooth", new Tap() {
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
        }, btOn(), 0xFF0A84FF).sub(btOn() ? "On" : "Off"), 0, 4, 2, 1);
        cell(g, new CcTile(this, "sparkles", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, LumiActivity.class));
                finish();
                return false;
            }
        }, false, 0xFF0A84FF), 2, 4, 1, 1);
        cell(g, new CcTile(this, "plus.forwardslash.minus", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, CalculatorActivity.class));
                finish();
                return false;
            }
        }, false, 0xFFFF9F0A), 3, 4, 1, 1);

        // Mobile data pill, dark mode, torch.
        cell(g, new CcTile(this, "cellularbars", "Mobile Data", new Tap() {
            @Override public boolean tap() {
                try {
                    startActivity(new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
                return dataOn();
            }
        }, dataOn(), 0xFF34C759).sub(dataOn() ? "On" : "Off"), 0, 5, 2, 1);
        cell(g, new CcTile(this, "circle.lefthalf.filled", null, new Tap() {
            @Override public boolean tap() {
                int t = Cfg.sp(NotificationCenterActivity.this).getInt(Cfg.THEME, 0);
                Cfg.sp(NotificationCenterActivity.this).edit().putInt(Cfg.THEME, Ui.light ? 0 : 1).apply();
                Ui.refresh(NotificationCenterActivity.this);
                recreate();
                return !Ui.light;
            }
        }, !Ui.light, 0xFF8E8E93), 2, 5, 1, 1);
        cell(g, new CcTile(this, "flashlight.on.fill", null, new Tap() {
            @Override public boolean tap() {
                return LockScreenActivity.Torch.toggle();
            }
        }, LockScreenActivity.Torch.on, 0xFFFFD60A), 3, 5, 1, 1);

        // Bottom row: night shield, timer, saver, clean.
        cell(g, new CcTile(this, "moon.stars.fill", null, new Tap() {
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
        }, NightShield.mode(this) != NightShield.MODE_OFF, 0xFF5E5CE6), 0, 6, 1, 1);
        cell(g, new CcTile(this, "timer", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, ClockActivity.class));
                finish();
                return false;
            }
        }, false, 0xFFFF9F0A), 1, 6, 1, 1);
        cell(g, new CcTile(this, "battery.100percent", null, new Tap() {
            @Override public boolean tap() {
                boolean to = !Cfg.bool(NotificationCenterActivity.this, PowerModes.SAVER, false);
                PowerModes.setSaver(NotificationCenterActivity.this, to);
                return to;
            }
        }, PowerModes.saverActive(this), 0xFF34C759), 2, 6, 1, 1);
        cell(g, new CcTile(this, "bolt.fill", null, new Tap() {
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
        }, false, 0xFFFF9F0A), 3, 6, 1, 1);
    }

    private boolean rotationLocked() {
        try {
            return Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1) == 0;
        } catch (Throwable t) {
            return false;
        }
    }

 dev/ios27-pass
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

    /** Lays children on a 4 column grid of square cells; each child carries its column, row and span. */
    static final class CcGrid extends ViewGroup {
        static final class Lp extends ViewGroup.LayoutParams {
            final int col, row, cs, rs;

            Lp(int col, int row, int cs, int rs) {
                super(0, 0);
                this.col = col;
                this.row = row;
                this.cs = cs;
                this.rs = rs;
 main
            }
        }

        private final int gap;

        CcGrid(Context c) {
            super(c);
            gap = Cfg.dp(c, 12);
        }

        private int cell(int w) {
            return (w - gap * 3) / 4;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int cell = cell(w);
            int rows = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                Lp lp = (Lp) v.getLayoutParams();
                v.measure(MeasureSpec.makeMeasureSpec(cell * lp.cs + gap * (lp.cs - 1), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(cell * lp.rs + gap * (lp.rs - 1), MeasureSpec.EXACTLY));
                rows = Math.max(rows, lp.row + lp.rs);
            }
            setMeasuredDimension(w, rows * cell + Math.max(0, rows - 1) * gap);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int cell = cell(r - l);
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                Lp lp = (Lp) v.getLayoutParams();
                int x = lp.col * (cell + gap);
                int y = lp.row * (cell + gap);
                v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            }
        }

        @Override
        protected boolean checkLayoutParams(ViewGroup.LayoutParams p) {
            return p instanceof Lp;
        }
    }

    /** Frosted rounded container (the 2x2 connectivity block) whose four circles are laid out by hand. */
    static final class CcGroup extends ViewGroup {
        CcGroup(Context c) {
            super(c);
            setBackground(new GlassDrawable(c, this, Cfg.dp(c, 34), Ui.light ? 0x66FFFFFF : 0x40808080));
        }

        void add(View v, int col, int row) {
            v.setTag(new int[]{col, row});
            addView(v);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int h = MeasureSpec.getSize(hSpec);
            setMeasuredDimension(w, h);
            int pad = Cfg.dp(getContext(), 10);
            int d = (Math.min(w, h) - pad * 3) / 2;
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(d, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(d, MeasureSpec.EXACTLY));
            }
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            int h = b - t;
            int pad = Cfg.dp(getContext(), 10);
            int d = (Math.min(w, h) - pad * 3) / 2;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int[] pos = (int[]) v.getTag();
                int x = pad + pos[0] * (d + pad);
                int y = pad + pos[1] * (d + pad);
                v.layout(x, y, x + d, y + d);
            }
        }
    }

    /** One Control Center button: round, or a pill with a label. Glass when off, colour when on. */
    static final class CcTile extends View {
        private final String sym;
        private final String label;
        private final Tap tap;
        private boolean on;
        private final int color;
        private String sub = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rf = new android.graphics.RectF();

        CcTile(Context c, String sym, String label, Tap tap, boolean on, int color) {
            super(c);
            this.sym = sym;
            this.label = label;
            this.tap = tap;
            this.on = on;
            this.color = color;
            setClickable(tap != null);
            setBackground(new GlassDrawable(c, this, Cfg.dp(c, 40), Ui.light ? 0x66FFFFFF : 0x40808080));
            if (tap != null) {
                setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            CcTile.this.on = CcTile.this.tap.tap();
                        } catch (Throwable ex) {
                            Ui.toast(getContext(), "Not available on this phone");
                        }
                        if (CcTile.this.sub.length() > 0) {
                            CcTile.this.sub = CcTile.this.on ? "On" : "Off";
                        }
                        invalidate();
                    }
                });
            }
        }

        CcTile sub(String s) {
            sub = s;
            return this;
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            float h = getHeight();
            float rad = Math.min(w, h) / 2f;
            if (on) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(color == 0xFFFFD60A || color == 0xFFFFFFFF ? 0xFFFFFFFF : color);
                rf.set(0, 0, w, h);
                cv.drawRoundRect(rf, rad, rad, p);
            }
            int ink = on ? (color == 0xFFFFD60A || color == 0xFFFFFFFF ? 0xFF1C1C1E : 0xFFFFFFFF) : (Ui.light ? 0xFF1C1C1E : 0xFFFFFFFF);
            float isz = Math.min(w, h) * (label == null ? 0.42f : 0.40f);
            float cx = label == null ? w / 2f : h / 2f;
            if (sym.equals("bluetooth")) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(isz * 0.1f);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(ink);
                float cy = h / 2f;
                float u = isz * 0.5f;
                Path bt = new Path();
                bt.moveTo(cx - u * 0.9f, cy - u * 0.55f);
                bt.lineTo(cx + u * 0.75f, cy + u * 0.6f);
                bt.lineTo(cx, cy + u * 1.1f);
                bt.lineTo(cx, cy - u * 1.1f);
                bt.lineTo(cx + u * 0.75f, cy - u * 0.6f);
                bt.lineTo(cx - u * 0.9f, cy + u * 0.55f);
                cv.drawPath(bt, p);
            } else {
                Sf.draw(getContext(), cv, sym, cx, h / 2f, isz * 1.15f, ink);
            }
            if (label != null) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(ink);
                p.setTextSize(Cfg.dp(getContext(), 15));
                p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                float tx = h * 0.95f;
                if (sub.length() > 0) {
                    cv.drawText(label, tx, h / 2f - Cfg.dp(getContext(), 1), p);
                    p.setTextSize(Cfg.dp(getContext(), 12));
                    p.setTypeface(Typeface.DEFAULT);
                    p.setColor(on ? 0xCCFFFFFF : 0x99FFFFFF);
                    if (Ui.light && !on) {
                        p.setColor(0x99000000);
                    }
                    cv.drawText(sub, tx, h / 2f + Cfg.dp(getContext(), 15), p);
                } else {
                    cv.drawText(label, tx, h / 2f + Cfg.dp(getContext(), 5), p);
                }
            }
        }
    }

    /** Tall brightness or volume slider: a glass pill that fills from the bottom with the icon sitting at the base. */
    static final class VSlider extends View {
        private final String sym;
        private final int max;
        private int value;
        private final IosSlider.Listener l;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rf = new android.graphics.RectF();

        VSlider(Context c, String sym, int value, int max, IosSlider.Listener l) {
            super(c);
 dev/ios27-pass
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

            this.sym = sym;
            this.value = value;
            this.max = Math.max(1, max);
            this.l = l;
            setBackground(new GlassDrawable(c, this, Cfg.dp(c, 36), Ui.light ? 0x66FFFFFF : 0x40808080));
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            float h = getHeight();
            float rad = w / 2f;
            float fillH = h * value / max;
            cv.save();
            Path clip = new Path();
            rf.set(0, 0, w, h);
            clip.addRoundRect(rf, rad, rad, Path.Direction.CW);
            cv.clipPath(clip);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            cv.drawRect(0, h - fillH, w, h, p);
            cv.restore();
            boolean overFill = fillH > h * 0.12f;
            Sf.draw(getContext(), cv, sym, w / 2f, h - w * 0.5f, w * 0.46f, overFill ? 0xFF8E8E93 : (Ui.light ? 0xFF1C1C1E : 0xFFFFFFFF));
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    set(e.getY());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    set(e.getY());
                    return true;
                default:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
            }
        }

        private void set(float y) {
            int v = Math.round(Math.max(0f, Math.min(1f, 1f - y / Math.max(1, getHeight()))) * max);
            if (v != value) {
                value = v;
                invalidate();
                l.onChange(v, true);
            }
        }
    }

    /** Now Playing tile: title and artist from the music app's notification, with transport keys. */
    static final class MediaTile extends LinearLayout {
        MediaTile(final Context c) {
            super(c);
            setOrientation(VERTICAL);
            setBackground(new GlassDrawable(c, this, Cfg.dp(c, 34), Ui.light ? 0x66FFFFFF : 0x40808080));
            int p = Cfg.dp(c, 14);
            setPadding(p, p, p, p);
            String t = "Not Playing";
            String a = "";
            try {
                if (((AudioManager) c.getSystemService(AUDIO_SERVICE)).isMusicActive()) {
                    t = "Now Playing";
                    for (LumenNotificationListener.Item it : LumenNotificationListener.snapshot()) {
                        String k = (it.pkg + " " + it.label).toLowerCase(java.util.Locale.US);
                        if (k.contains("music") || k.contains("player") || k.contains("spotify") || k.contains("audio") || k.contains("youtube")) {
                            if (it.title != null) {
                                t = it.title.toString();
                            }
                            if (it.text != null) {
                                a = it.text.toString();
                            }
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {
                // keep defaults
            }
            LinearLayout head = new LinearLayout(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            Sf.SymView art = new Sf.SymView(c, "music.note", 0xFFFFFFFF);
            art.setBackground(Ui.rounded(0xFFFF375F, Cfg.dp(c, 9)));
            head.addView(art, new LinearLayout.LayoutParams(Cfg.dp(c, 38), Cfg.dp(c, 38)));
            addView(head);
            TextView tt = Ui.text(c, t, 14, Ui.FG);
            tt.setSingleLine(true);
            tt.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tt.setPadding(0, Cfg.dp(c, 8), 0, 0);
            addView(tt);
            TextView aa = Ui.text(c, a, 12, Ui.SUB);
            aa.setSingleLine(true);
            addView(aa);
            addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1f));
            LinearLayout ctl = new LinearLayout(c);
            ctl.setGravity(Gravity.CENTER);
            String[] syms = {"backward.fill", "pause.fill", "forward.fill"};
            final int[] keys = {android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, android.view.KeyEvent.KEYCODE_MEDIA_NEXT};
            for (int i = 0; i < 3; i++) {
                final int kc = keys[i];
                Sf.SymView s = new Sf.SymView(c, syms[i], Ui.FG).fill(0.55f);
                s.setClickable(true);
                s.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            AudioManager am = (AudioManager) c.getSystemService(AUDIO_SERVICE);
                            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, kc));
                            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, kc));
                        } catch (Throwable ignored) {
                            // no player
                        }
                    }
                });
                ctl.addView(s, new LinearLayout.LayoutParams(0, Cfg.dp(c, 34), 1f));
 main
            }
            addView(ctl);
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
