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

    private LinearLayout root;
    private LinearLayout stacks;
    private final List<String> expanded = new ArrayList<String>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        Blur.invalidate();
        controlMode = "control".equals(getIntent().getStringExtra(EXTRA_PANEL));
        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int sidePad = Cfg.dp(this, 26 + (100 - Cfg.sp(this).getInt("cc_scale", 100)) * 0.9f);
        root.setPadding(sidePad, Insets.statusBar(this) + Cfg.dp(this, 10), sidePad,
                Insets.navBar(this) + Cfg.dp(this, 40));
        sv.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
        sv.setBackground(new GlassDrawable(this, sv, 0, Ui.glassTint()));
        build();
        int from = getIntent().getIntExtra("from", 0);
        sv.setTranslationY(-Insets.screen(this).y + from);
        ObjectAnimator.ofFloat(sv, "translationY", -Insets.screen(this).y + from, 0).setDuration(240).start();
        sv.setOnTouchListener(new SwipeUpClose());
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
        // the pull-down curtain stays up until this panel is on screen, so the phone's own status bar never peeks through
        SystemUiOverlayService.curtainDone();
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
        private float downX;

        @Override public boolean onTouch(View v, MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                downY = e.getRawY();
                downX = e.getRawX();
            } else if (e.getAction() == MotionEvent.ACTION_UP) {
                float dx = e.getRawX() - downX;
                float dy = e.getRawY() - downY;
                if (downY - e.getRawY() > Cfg.dp(NotificationCenterActivity.this, 140)) {
                    finish();
                } else if (Math.abs(dx) > Cfg.dp(NotificationCenterActivity.this, 110) && Math.abs(dx) > Math.abs(dy) * 1.8f) {
                    // swipe between the two panels: right from Control Center goes to Notifications, left comes back
                    if ((dx > 0 && controlMode) || (dx < 0 && !controlMode)) {
                        switchPanel(dx > 0);
                    }
                }
            }
            return false;
        }
    }

    private void switchPanel(final boolean fromLeft) {
        final View sv = (View) root.getParent();
        float w = Insets.screen(this).x;
        sv.animate().translationX(fromLeft ? w : -w).alpha(0.3f).setDuration(150).withEndAction(new Runnable() {
            @Override public void run() {
                controlMode = !controlMode;
                build();
                sv.setTranslationX(fromLeft ? -Insets.screen(NotificationCenterActivity.this).x : Insets.screen(NotificationCenterActivity.this).x);
                sv.animate().translationX(0f).alpha(1f).setDuration(180).start();
            }
        }).start();
    }

    private void build() {
        root.removeAllViews();
        if (!controlMode) {
            TextView ttl = Ui.text(this, new java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(new java.util.Date()), 15, Ui.SUB);
            ttl.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 6), 0, 0);
            root.addView(ttl);
            TextView big = Ui.text(this, "Notifications", 32, Ui.FG);
            big.setTypeface(null, android.graphics.Typeface.BOLD);
            big.setPadding(Cfg.dp(this, 6), 0, 0, Cfg.dp(this, 10));
            root.addView(big);
            stacks = new LinearLayout(this);
            stacks.setOrientation(LinearLayout.VERTICAL);
            root.addView(stacks);
            buildStacks();
            return;
        }
        // Top bar: + on the left, power on the right.
        FrameLayout top = new FrameLayout(this);
        View plus = roundIcon("plus", false);
        plus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                editControls();
            }
        });
        top.addView(plus, new FrameLayout.LayoutParams(Cfg.dp(this, 34), Cfg.dp(this, 34), Gravity.LEFT));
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

    }

    static final String EXTRA_PANEL = "panel";
    private boolean controlMode;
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

    // ---- configurable controls -------------------------------------------------------------

    static final String[][] OPT = {
            {"rot", "Rotation lock"}, {"silent", "Silent mode"}, {"bright", "Brightness"}, {"vol", "Volume"},
            {"focus", "Focus"}, {"btpill", "Bluetooth bar"}, {"lumi", "Lumi"}, {"calc", "Calculator"},
            {"datapill", "Mobile data bar"}, {"dark", "Dark mode"}, {"torch", "Flashlight"}, {"night", "Night Shield"},
            {"timer", "Timer"}, {"saver", "Battery saver"}, {"clean", "Clean"},
            {"photos", "Photos"}, {"music", "Music"}, {"xplorer", "Xplorer"}};
    private boolean[][] occ;
    private java.util.Set<String> off;

    private void put(CcGrid g, String id, View v, int cs, int rs) {
        if (off.contains(id)) {
            return;
        }
        for (int r = 0; r < occ.length - rs; r++) {
            for (int c = 0; c + cs <= 4; c++) {
                boolean free = true;
                for (int dr = 0; dr < rs && free; dr++) {
                    for (int dc = 0; dc < cs; dc++) {
                        if (occ[r + dr][c + dc]) {
                            free = false;
                            break;
                        }
                    }
                }
                if (free) {
                    for (int dr = 0; dr < rs; dr++) {
                        for (int dc = 0; dc < cs; dc++) {
                            occ[r + dr][c + dc] = true;
                        }
                    }
                    cell(g, v, c, r, cs, rs);
                    return;
                }
            }
        }
    }

    /** Lumen's own page for a system setting, instead of Android's. */
    private Intent nativePage(String page) {
        return new Intent(this, NativeSettingsActivity.class).putExtra("page", page);
    }

    private Runnable open(final Intent i) {
        return new Runnable() {
            @Override public void run() {
                try {
                    startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    Ui.toast(NotificationCenterActivity.this, "Not available on this phone");
                }
            }
        };
    }

    private Runnable openLumen(final String page) {
        return open(new Intent(this, LauncherSettingsActivity.class).putExtra("page", page));
    }

    private Tap tapWifi(final WifiManager wm) {
        return new Tap() {
            @Override public boolean tap() {
                boolean to = !wm.isWifiEnabled();
                wm.setWifiEnabled(to);
                return to;
            }
        };
    }

    private Tap tapBt() {
        return new Tap() {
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
        };
    }

    private Tap tapHotspot() {
        return new Tap() {
            @Override public boolean tap() {
                boolean to = !ClarityController.isHotspotEnabled(NotificationCenterActivity.this);
                if (!ClarityController.setHotspot(NotificationCenterActivity.this, to)) {
                    startActivity(nativePage("hotspot").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return !to;
                }
                return to;
            }
        };
    }

    private Tap tapAirplane() {
        return new Tap() {
            @Override public boolean tap() {
                // Android 4.4 gives normal apps no way to switch flight mode; the system screen is the only door
                startActivity(nativePage("wireless").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return airplaneOn();
            }
        };
    }

    private Tap tapData() {
        return new Tap() {
            @Override public boolean tap() {
                try {
                    startActivity(new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
                return dataOn();
            }
        };
    }

    private boolean airplaneOn() {
        try {
            return Settings.System.getInt(getContentResolver(), "airplane_mode_on", 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    private String wifiName(WifiManager wm) {
        try {
            if (wm != null && wm.isWifiEnabled()) {
                String n = wm.getConnectionInfo() == null ? null : wm.getConnectionInfo().getSSID();
                if (n != null && n.length() > 2 && !n.equals("<unknown ssid>")) {
                    return n.replace("\"", "");
                }
                return "Not connected";
            }
        } catch (Throwable ignored) {
            // no permission
        }
        return "Off";
    }

    private void buildGrid(CcGrid g) {
        final WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        final AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        off = Cfg.set(this, "cc_off");
        occ = new boolean[40][4];
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 4; c++) {
                occ[r][c] = true;
            }
        }

        // Connectivity group (2x2): tap toggles, long-press opens that setting, the centre dot expands the group.
        CcGroup conn = new CcGroup(this);
        conn.add(new CcTile(this, "airplane", null, tapAirplane(), airplaneOn(), 0xFFFF9F0A)
                .lng(open(nativePage("wireless"))), 0, 0);
        conn.add(new CcTile(this, "personalhotspot", null, tapHotspot(), ClarityController.isHotspotEnabled(this), 0xFF34C759)
                .lng(open(nativePage("hotspot"))), 1, 0);
        conn.add(new CcTile(this, "wifi", null, tapWifi(wm), wm != null && wm.isWifiEnabled(), 0xFF0A84FF)
                .lng(open(nativePage("wifi"))), 0, 1);
        conn.add(new CcTile(this, "bluetooth", null, tapBt(), btOn(), 0xFF0A84FF)
                .lng(open(nativePage("bluetooth"))), 1, 1);
        conn.expander(new Runnable() {
            @Override public void run() {
                showConnDetail(wm);
            }
        });
        cell(g, conn, 0, 0, 2, 2);

        // Media tile (2x2): tap expands, long-press opens the player.
        MediaTile mt = new MediaTile(this);
        mt.setClickable(true);
        mt.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showMediaDetail();
            }
        });
        mt.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                LumenNotificationListener.Item it = LumenNotificationListener.media();
                if (it != null && it.intent != null) {
                    try {
                        it.intent.send();
                        finish();
                    } catch (Throwable ignored) {
                        // expired
                    }
                }
                return true;
            }
        });
        cell(g, mt, 2, 0, 2, 2);

        put(g, "rot", new CcTile(this, "lock.rotation", null, new Tap() {
            @Override public boolean tap() {
                try {
                    int cur = Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1);
                    Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, cur == 1 ? 0 : 1);
                    return cur == 1;
                } catch (Throwable t) {
                    return false;
                }
            }
        }, rotationLocked(), 0xFFFF453A).lng(open(nativePage("display"))), 1, 1);
        put(g, "silent", new CcTile(this, "bell.fill", null, new Tap() {
            @Override public boolean tap() {
                boolean silent = am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
                am.setRingerMode(silent ? AudioManager.RINGER_MODE_NORMAL : AudioManager.RINGER_MODE_VIBRATE);
                return !silent;
            }
        }, am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL, 0xFFFF453A).lng(new Runnable() {
            @Override public void run() {
                int m = am.getRingerMode();
                int to = m == AudioManager.RINGER_MODE_SILENT ? AudioManager.RINGER_MODE_NORMAL : m == AudioManager.RINGER_MODE_NORMAL
                        ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_SILENT;
                am.setRingerMode(to);
                Ui.toast(NotificationCenterActivity.this, to == AudioManager.RINGER_MODE_SILENT ? "Silent" : "Ring");
            }
        }), 1, 1);
        VSlider bs = new VSlider(this, "sun.max.fill", brightness(), 255, new IosSlider.Listener() {
            @Override public void onChange(int v, boolean u) {
                setBrightness(v);
            }
        });
        bs.onTap(new Runnable() {
            @Override public void run() {
                showSliderDetail("Brightness", "sun.max.fill", brightness(), 255, new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean u) {
                        setBrightness(v);
                    }
                });
            }
        }).onHold(open(nativePage("display")));
        put(g, "bright", bs, 1, 2);
        VSlider vs = new VSlider(this, "speaker.wave.2.fill", am.getStreamVolume(AudioManager.STREAM_MUSIC),
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), new IosSlider.Listener() {
            @Override public void onChange(int v, boolean u) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
            }
        });
        vs.onTap(new Runnable() {
            @Override public void run() {
                showSliderDetail("Volume", "speaker.wave.2.fill", am.getStreamVolume(AudioManager.STREAM_MUSIC),
                        am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean u) {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    }
                });
            }
        }).onHold(open(nativePage("sound")));
        put(g, "vol", vs, 1, 2);
        put(g, "focus", new CcTile(this, "moon.fill", "Focus", new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, MainActivity.class)
                        .putExtra(MainActivity.EXTRA_TOGGLE_CLARITY, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                finish();
                return false;
            }
        }, ClarityController.isOn(this), 0xFF5E5CE6).lng(open(new Intent(this, ClaritySettingsActivity.class))), 2, 1);
        put(g, "btpill", new CcTile(this, "bluetooth", "Bluetooth", tapBt(), btOn(), 0xFF0A84FF).sub(btOn() ? "On" : "Off")
                .lng(open(nativePage("bluetooth"))), 2, 1);
        put(g, "lumi", new CcTile(this, "sparkles", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, LumiActivity.class));
                finish();
                return false;
            }
        }, false, 0xFF0A84FF), 1, 1);
        put(g, "calc", new CcTile(this, "plus.forwardslash.minus", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, CalculatorActivity.class));
                finish();
                return false;
            }
        }, false, 0xFFFF9F0A), 1, 1);
        put(g, "photos", new CcTile(this, "photo.fill", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, GalleryActivity.class));
                finish();
                return false;
            }
        }, false, 0xFFFF375F), 1, 1);
        put(g, "music", new CcTile(this, "music.note", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, MusicActivity.class));
                finish();
                return false;
            }
        }, false, 0xFFFF453A), 1, 1);
        put(g, "xplorer", new CcTile(this, "globe", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, LumenBrowserActivity.class));
                finish();
                return false;
            }
        }, false, 0xFF0A84FF), 1, 1);
        put(g, "datapill", new CcTile(this, "cellularbars", "Mobile Data", tapData(), dataOn(), 0xFF34C759).sub(dataOn() ? "On" : "Off")
                .lng(open(new Intent(Settings.ACTION_WIRELESS_SETTINGS))), 2, 1);
        put(g, "dark", new CcTile(this, "circle.lefthalf.filled", null, new Tap() {
            @Override public boolean tap() {
                Cfg.sp(NotificationCenterActivity.this).edit().putInt(Cfg.THEME, Ui.light ? 0 : 1).apply();
                Ui.refresh(NotificationCenterActivity.this);
                recreate();
                return !Ui.light;
            }
        }, !Ui.light, 0xFF8E8E93).lng(openLumen("Display")), 1, 1);
        put(g, "torch", new CcTile(this, "flashlight.on.fill", null, new Tap() {
            @Override public boolean tap() {
                return LockScreenActivity.Torch.toggle();
            }
        }, LockScreenActivity.Torch.on, 0xFFFFD60A), 1, 1);
        put(g, "night", new CcTile(this, "moon.stars.fill", null, new Tap() {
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
        }, NightShield.mode(this) != NightShield.MODE_OFF, 0xFF5E5CE6).lng(openLumen("Display")), 1, 1);
        put(g, "timer", new CcTile(this, "timer", null, new Tap() {
            @Override public boolean tap() {
                startActivity(new Intent(NotificationCenterActivity.this, ClockActivity.class));
                finish();
                return false;
            }
        }, false, 0xFFFF9F0A), 1, 1);
        put(g, "saver", new CcTile(this, "battery.100percent", null, new Tap() {
            @Override public boolean tap() {
                boolean to = !Cfg.bool(NotificationCenterActivity.this, PowerModes.SAVER, false);
                PowerModes.setSaver(NotificationCenterActivity.this, to);
                return to;
            }
        }, PowerModes.saverActive(this), 0xFF34C759).lng(open(new Intent(this, BatteryActivity.class))), 1, 1);
        put(g, "clean", new CcTile(this, "bolt.fill", null, new Tap() {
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
        }, false, 0xFFFF9F0A).lng(openLumen("Cleanup")), 1, 1);
    }

    // ---- expanded views ----------------------------------------------------------------------

    private FrameLayout overlay;

    private void closeDetail() {
        if (overlay != null) {
            final View o = overlay;
            overlay = null;
            o.animate().alpha(0f).setDuration(160).withEndAction(new Runnable() {
                @Override public void run() {
                    ((ViewGroup) o.getParent()).removeView(o);
                }
            }).start();
        }
    }

    private void showDetail(View card, int w, int h) {
        closeDetail();
        final FrameLayout ov = new FrameLayout(this);
        ov.setBackgroundColor(Ui.light ? 0x66FFFFFF : 0x99000000);
        ov.setClickable(true);
        ov.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeDetail();
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.CENTER);
        ov.addView(card, lp);
        addContentView(ov, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ov.setAlpha(0f);
        card.setScaleX(0.85f);
        card.setScaleY(0.85f);
        ov.animate().alpha(1f).setDuration(180).start();
        card.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(new android.view.animation.OvershootInterpolator(1.05f)).start();
        overlay = ov;
    }

    private void showConnDetail(WifiManager wm) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = Cfg.dp(this, 14);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(new GlassDrawable(this, card, Cfg.dp(this, 34), Ui.light ? 0xCCFFFFFF : 0xCC2A2A2E));
        card.setClickable(true);
        String[] syms = {"airplane", "wifi", "cellularbars", "bluetooth", "personalhotspot"};
        String[] names = {"Flight Mode", "Wi-Fi", "Mobile Data", "Bluetooth", "Hotspot"};
        Tap[] taps = {tapAirplane(), tapWifi(wm), tapData(), tapBt(), tapHotspot()};
        boolean[] ons = {airplaneOn(), wm != null && wm.isWifiEnabled(), dataOn(), btOn(), ClarityController.isHotspotEnabled(this)};
        String[] subs = {airplaneOn() ? "On" : "Off", wifiName(wm), dataOn() ? "On" : "Off", btOn() ? "On" : "Off",
                ClarityController.isHotspotEnabled(this) ? "On" : "Off"};
        int[] cols = {0xFFFF9F0A, 0xFF0A84FF, 0xFF34C759, 0xFF0A84FF, 0xFF34C759};
        Intent[] longs = {nativePage("wireless"), nativePage("wifi"),
                new Intent(Settings.ACTION_WIRELESS_SETTINGS), nativePage("bluetooth"), nativePage("hotspot")};
        for (int i = 0; i < 5; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 54));
            lp.bottomMargin = Cfg.dp(this, 8);
            card.addView(new CcTile(this, syms[i], names[i], taps[i], ons[i], cols[i]).sub(subs[i]).lng(open(longs[i])), lp);
        }
        showDetail(card, Insets.screen(this).x - Cfg.dp(this, 56), ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void showSliderDetail(String title, String sym, int value, int max, IosSlider.Listener l) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setClickable(true);
        TextView t = Ui.text(this, title, 18, Ui.FG);
        t.setPadding(0, 0, 0, Cfg.dp(this, 12));
        card.addView(t);
        card.addView(new VSlider(this, sym, value, max, l), new LinearLayout.LayoutParams(Cfg.dp(this, 110), Cfg.dp(this, 300)));
        showDetail(card, Cfg.dp(this, 150), ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void showMediaDetail() {
        MediaTile big = new MediaTile(this);
        big.setClickable(true);
        showDetail(big, Insets.screen(this).x - Cfg.dp(this, 56), Cfg.dp(this, 230));
    }

    private void editControls() {
        final ScrollView sv = new ScrollView(this);
        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col);
        final java.util.Set<String> cur = Cfg.set(this, "cc_off");
        for (final String[] o : OPT) {
            col.addView(Ui.switchRow(this, Glyph.GRID, 0xFF0A84FF, o[1], null, !cur.contains(o[0]),
                    new android.widget.CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                            java.util.Set<String> s2 = Cfg.set(NotificationCenterActivity.this, "cc_off");
                            if (on) s2.remove(o[0]); else s2.add(o[0]);
                            Cfg.putSet(NotificationCenterActivity.this, "cc_off", s2);
                        }
                    }));
        }
        new IosDialog.Builder(this).setTitle("Controls").setView(sv)
                .setPositiveButton("Done", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        build();
                    }
                }).show();
    }

    private boolean rotationLocked() {
        try {
            return Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1) == 0;
        } catch (Throwable t) {
            return false;
        }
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
            }
        }

        private final int gap;

        CcGrid(Context c) {
            super(c);
            gap = Cfg.dp(c, 9);
        }

        private int rowH(int cell) {
            return cell;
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
                        MeasureSpec.makeMeasureSpec(rowH(cell) * lp.rs + gap * (lp.rs - 1), MeasureSpec.EXACTLY));
                rows = Math.max(rows, lp.row + lp.rs);
            }
            setMeasuredDimension(w, rows * rowH(cell) + Math.max(0, rows - 1) * gap);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int cell = cell(r - l);
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                Lp lp = (Lp) v.getLayoutParams();
                int x = lp.col * (cell + gap);
                int y = lp.row * (rowH(cell) + gap);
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

        private View dot;

        void add(View v, int col, int row) {
            v.setTag(new int[]{col, row});
            addView(v);
        }

        /** Small centre button that expands the group into a detail card. */
        void expander(final Runnable r) {
            dot = new View(getContext()) {
                @Override protected void onDraw(Canvas cv) {
                    Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    pp.setColor(Ui.light ? 0xFFFFFFFF : 0xFF3A3A3C);
                    cv.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f, pp);
                    Sf.draw(getContext(), cv, "ellipsis", getWidth() / 2f, getHeight() / 2f, getWidth() * 0.6f, Ui.light ? 0xFF1C1C1E : 0xFFFFFFFF);
                }
            };
            dot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    r.run();
                }
            });
            addView(dot);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int h = MeasureSpec.getSize(hSpec);
            setMeasuredDimension(w, h);
            int pad = Cfg.dp(getContext(), 10);
            int d = (Math.min(w, h) - pad * 3) / 2;
            for (int i = 0; i < getChildCount(); i++) {
                int sz = getChildAt(i) == dot ? Cfg.dp(getContext(), 24) : d;
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(sz, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(sz, MeasureSpec.EXACTLY));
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
                if (v == dot) {
                    int ds = v.getMeasuredWidth();
                    v.layout((w - ds) / 2, (h - ds) / 2, (w + ds) / 2, (h + ds) / 2);
                    continue;
                }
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

        /** Long-press shortcut (that control's own settings). */
        CcTile lng(final Runnable r) {
            setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    r.run();
                    return true;
                }
            });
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

        private Runnable tapR;
        private Runnable holdR;
        private float downY0;
        private long downT;
        private boolean moved;

        VSlider onTap(Runnable r) {
            tapR = r;
            return this;
        }

        VSlider onHold(Runnable r) {
            holdR = r;
            return this;
        }

        VSlider(Context c, String sym, int value, int max, IosSlider.Listener l) {
            super(c);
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
            boolean direct = tapR == null;
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    downY0 = e.getY();
                    downT = android.os.SystemClock.uptimeMillis();
                    moved = false;
                    if (direct) {
                        set(e.getY());
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(e.getY() - downY0) > Cfg.dp(getContext(), 8)) {
                        moved = true;
                    }
                    if (direct || moved) {
                        set(e.getY());
                    }
                    return true;
                default:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    if (e.getAction() == MotionEvent.ACTION_UP && !moved && !direct) {
                        if (android.os.SystemClock.uptimeMillis() - downT > 450 && holdR != null) {
                            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                            holdR.run();
                        } else {
                            tapR.run();
                        }
                    }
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
            String[] ta = nowPlaying(c);
            String t = ta[0];
            String a = ta[1];
            LinearLayout head = new LinearLayout(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            android.widget.FrameLayout artBox = new android.widget.FrameLayout(c);
            artBox.setBackground(Ui.rounded(0xFFFF375F, Cfg.dp(c, 9)));
            Sf.SymView art = new Sf.SymView(c, "music.note", 0xFFFFFFFF);
            artBox.addView(art, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            artIv = new android.widget.ImageView(c);
            artIv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            artIv.setVisibility(GONE);
            artBox.addView(artIv, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            head.addView(artBox, new LinearLayout.LayoutParams(Cfg.dp(c, 38), Cfg.dp(c, 38)));
            symArt = art;
            addView(head);
            final TextView tt = Ui.text(c, t, 14, Ui.FG);
            tt.setSingleLine(true);
            tt.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tt.setPadding(0, Cfg.dp(c, 8), 0, 0);
            addView(tt);
            final TextView aa = Ui.text(c, a, 12, Ui.SUB);
            aa.setSingleLine(true);
            addView(aa);
            addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1f));
            LinearLayout ctl = new LinearLayout(c);
            ctl.setGravity(Gravity.CENTER);
            boolean on0 = false;
            try {
                on0 = ((AudioManager) c.getSystemService(AUDIO_SERVICE)).isMusicActive();
            } catch (Throwable ignored) {
                // idle
            }
            String[] syms = {"backward.fill", on0 ? "pause.fill" : "play.fill", "forward.fill"};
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
                if (i == 1) {
                    pp = s;
                }
                ctl.addView(s, new LinearLayout.LayoutParams(0, Cfg.dp(c, 34), 1f));
            }
            addView(ctl);
            tickTt = tt;
            tickAa = aa;
        }

        private Sf.SymView pp;
        private android.widget.ImageView artIv;
        private Sf.SymView symArt;
        private TextView tickTt;
        private TextView tickAa;
        private final Runnable tick = new Runnable() {
            @Override public void run() {
                try {
                    Context c = getContext();
                    boolean on = ((AudioManager) c.getSystemService(AUDIO_SERVICE)).isMusicActive();
                    if (pp != null) {
                        pp.set(on ? "pause.fill" : "play.fill", Ui.FG);
                    }
                    String[] ta = nowPlaying(c);
                    if (tickTt != null) tickTt.setText(ta[0]);
                    if (tickAa != null) tickAa.setText(ta[1]);
                    LumenNotificationListener.Item mi = LumenNotificationListener.media();
                    if (artIv != null) {
                        if (mi != null && mi.art != null) {
                            artIv.setImageBitmap(mi.art);
                            artIv.setVisibility(VISIBLE);
                        } else {
                            artIv.setVisibility(GONE);
                        }
                    }
                } catch (Throwable ignored) {
                    // keep last state
                }
                postDelayed(this, 700);
            }
        };

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            post(tick);
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(tick);
            super.onDetachedFromWindow();
        }

        static String[] nowPlaying(Context c) {
            String t = "Not Playing";
            String a = "";
            try {
                boolean on = ((AudioManager) c.getSystemService(AUDIO_SERVICE)).isMusicActive();
                LumenNotificationListener.Item it = LumenNotificationListener.media();
                if (it != null) {
                    t = it.title;
                    a = it.text == null ? "" : it.text;
                } else if (on) {
                    t = "Now Playing";
                }
            } catch (Throwable ignored) {
                // keep defaults
            }
            return new String[]{t, a};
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
            List<LumenNotificationListener.Item> l = groups.get(it.pkg + "#" + it.id + "#" + it.time);
            if (l == null) {
                l = new ArrayList<LumenNotificationListener.Item>();
                groups.put(it.pkg + "#" + it.id + "#" + it.time, l);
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
        card.setBackground(Ui.notifBg(this, card, Cfg.dp(this, 20), (Ui.light ? 0xB3FFFFFF : 0x26FFFFFF), !Ui.light, 0));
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
                layer.setBackground(Ui.notifBg(this, layer, Cfg.dp(this, 16), (Ui.light ? 0x66FFFFFF : 0x1AFFFFFF), !Ui.light, i * 3));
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
        if (it.progress >= 0 || it.indeterminate) {
            android.widget.ProgressBar pb = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setIndeterminate(it.indeterminate);
            pb.setMax(100);
            pb.setProgress(Math.max(0, it.progress));
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 6));
            pl.topMargin = Cfg.dp(this, 6);
            r.addView(pb, pl);
        }
        if (!it.actionTitles.isEmpty() && !it.media) {
            LinearLayout acts = new LinearLayout(this);
            acts.setPadding(0, Cfg.dp(this, 8), 0, Cfg.dp(this, 2));
            for (int ai = 0; ai < it.actionTitles.size() && ai < 3; ai++) {
                final android.app.PendingIntent api = it.actionIntents.get(ai);
                TextView ab = Ui.text(this, it.actionTitles.get(ai), 13, Ui.BLUE);
                ab.setSingleLine(true);
                ab.setGravity(Gravity.CENTER);
                ab.setPadding(Cfg.dp(this, 12), Cfg.dp(this, 7), Cfg.dp(this, 12), Cfg.dp(this, 7));
                ab.setBackground(Ui.rounded(Ui.light ? 0x14000000 : 0x26FFFFFF, Cfg.dp(this, 14)));
                LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                al.rightMargin = Cfg.dp(this, 6);
                ab.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            api.send();
                        } catch (Throwable ignored) {
                            // intent expired
                        }
                        buildStacks();
                    }
                });
                acts.addView(ab, al);
            }
            r.addView(acts);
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
