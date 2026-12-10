package com.lumen.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Launcher Settings: themes, lock screen, Clarity, Deep Purge, Neutralizer, online sync and tools. */
public class LauncherSettingsActivity extends Activity {

    private static final int REQ_VPN = 81;

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout content;
    private String page;
    private String neutralizerStatus = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        page = getIntent().getStringExtra("page");
        content = Ui.page(this, page == null ? "Settings" : page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SystemNeutralizerService.setListener(new SystemNeutralizerService.Listener() {
            @Override public void onProgress(final String message) {
                main.post(new Runnable() {
                    @Override public void run() {
                        neutralizerStatus = message;
                        render();
                    }
                });
            }
        });
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        SystemNeutralizerService.setListener(null);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_VPN) {
            boolean ok = result == RESULT_OK;
            Cfg.putBool(this, Cfg.FW_ENABLED, ok);
            if (ok) {
                seedFirewallAllowList();
                if (ClarityController.isOn(this)) {
                    ClarityFirewallVpnService.start(this);
                }
            }
            render();
        }
    }

    // ------------------------------------------------------------------ rendering

    private LinearLayout group;

    private static String pageOf(String section) {
        if (section.equals("Appearance") || section.equals("Glass") || section.equals("Sizes") || section.equals("Fonts") || section.equals("Night Shield")) return "Display";
        if (section.startsWith("Home screen")) return "Home Screen";
        if (section.equals("Lock screen")) return "Lock Screen";
        if (section.equals("System overlays")) return "Status Bar and Island";
        if (section.equals("Control Center")) return "Control Center";
        if (section.equals("Messages") || section.equals("Built-in apps")) return "Apps";
        if (section.equals("Google")) return "Google";
        if (section.equals("Clarity Mode")) return "Clarity Mode";
        if (section.equals("Deep Purge") || section.equals("System Neutralizer")) return "Cleanup";
        if (section.startsWith("Online sync")) return "Updates and Online";
        return "Tools";
    }

    private void section(String title) {
        if (page == null || !page.equals(pageOf(title))) {
            group = Ui.group(this); // detached: rows built for other pages are simply not shown
            return;
        }
        content.addView(Ui.header(this, title));
        group = Ui.group(this);
        content.addView(group);
    }

    private void hubRow(LinearLayout g, int glyph, int color, final String title, String sub) {
        Ui.addTo(g, Ui.row(this, glyph, color, title, sub, new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LauncherSettingsActivity.this, LauncherSettingsActivity.class).putExtra("page", title));
            }
        }));
    }

    private void hub() {
        content.addView(deviceCard());
        LinearLayout g = Ui.group(this);
        content.addView(Ui.header(this, "General"));
        content.addView(g);
        hubRow(g, Glyph.SUN, 0xFF0A84FF, "Display", "Visual mode, wallpaper, dark mode, Night Shield");
        hubRow(g, Glyph.GRID, 0xFF5E5CE6, "Home Screen", "Icons, widgets, dock, app library");
        hubRow(g, Glyph.LOCK, 0xFF34C759, "Lock Screen", "Style, clock, Face Unlock, passcode");
        hubRow(g, Glyph.PHONE, 0xFFFF453A, "Status Bar and Island", "Dynamic Island, live activities, banners, gestures");
        hubRow(g, Glyph.GRID, 0xFF8E8E93, "Control Center", "Size, which controls to show");
        g = Ui.group(this);
        content.addView(Ui.header(this, "Apps"));
        content.addView(g);
        hubRow(g, Glyph.FOLDER, 0xFF0A84FF, "Apps", "Lumen Phone, Messages and Files vs the phone's own");
        hubRow(g, Glyph.GLOBE, 0xFF30B0C7, "Google", "Google services and Gmail");
        hubRow(g, Glyph.EYEOFF, 0xFF8E8E93, "Clarity Mode", "Focus, firewall and quiet hours");
        g = Ui.group(this);
        content.addView(Ui.header(this, "System"));
        content.addView(g);
        hubRow(g, Glyph.BRUSH, 0xFFFF9F0A, "Cleanup", "Deep Purge and System Neutralizer");
        hubRow(g, Glyph.DOWNLOAD, 0xFF34C759, "Updates and Online", "App updates, icon packs, sync");
        hubRow(g, Glyph.WRENCH, 0xFF8E8E93, "Tools", "Battery, disabled and hidden apps, setup");
    }

    private void add(View v) {
        if (group == null) {
            group = Ui.group(this);
            content.addView(group);
        }
        Ui.addTo(group, v);
    }

    private View.OnClickListener open(final Class<?> cls) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LauncherSettingsActivity.this, cls));
            }
        };
    }

    private void render() {
        Ui.refresh(this);
        content.removeAllViews();
        group = null;
        final boolean ios = Cfg.ios(this);
        if (page == null) {
            hub();
            return;
        }

        // ---- Appearance
        section("Appearance");
        add(Ui.row(this, "Visual mode", ios ? "Lumen iOS Minimal" : "Stock Android 4.4 KitKat", new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("Visual mode")
                        .setSingleChoiceItems(new CharSequence[]{"Stock KitKat", "iOS Minimal"}, ios ? 1 : 0,
                                new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        Cfg.putBool(LauncherSettingsActivity.this, Cfg.IOS, which == 1);
                                        d.dismiss();
                                        render();
                                        Ui.toast(LauncherSettingsActivity.this, "Applied instantly on the home screen");
                                    }
                                }).show();
            }
        }));
        add(Ui.switchRow(this, "Show wallpaper in Stock mode", "Off keeps the pitch-black #000000 background",
                Cfg.bool(this, Cfg.SHOW_WALLPAPER, false), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, Cfg.SHOW_WALLPAPER, on);
                    }
                }));
        add(Ui.row(this, Glyph.SUN, 0xFFFF9F0A, "Appearance",
                new String[]{"Dark", "Light", "Automatic (light by day)"}[Cfg.sp(this).getInt(Cfg.THEME, 0)],
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("Appearance")
                                .setSingleChoiceItems(new CharSequence[]{"Dark", "Light", "Automatic (light by day)"},
                                        Cfg.sp(LauncherSettingsActivity.this).getInt(Cfg.THEME, 0),
                                        new DialogInterface.OnClickListener() {
                                            @Override public void onClick(DialogInterface d, int which) {
                                                Cfg.sp(LauncherSettingsActivity.this).edit().putInt(Cfg.THEME, which).apply();
                                                Blur.invalidate();
                                                recreate();
                                            }
                                        }).show();
                    }
                }));
        add(Ui.switchRow(this, Glyph.MOON, 0xFF5E5CE6, "Force Dark Mode",
                "Pitch-black #000000 surfaces and darker glass on every Lumen screen",
                Cfg.bool(this, Cfg.FORCE_DARK, false), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, Cfg.FORCE_DARK, on);
                        main.post(new Runnable() { @Override public void run() { render(); } });
                    }
                }));
        add(Ui.sliderRow(this, Glyph.SPARK, 0xFF0A84FF, "Glass blur", Cfg.sp(this).getInt(Cfg.BLUR, 55), 100,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt(Cfg.BLUR, v).apply();
                        Blur.invalidate();
                    }
                }));
        add(Ui.sliderRow(this, Glyph.SUN, 0xFFFF9F0A, "Wallpaper dimming", Cfg.sp(this).getInt(Cfg.WALLPAPER_DIM, 25), 80,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt(Cfg.WALLPAPER_DIM, v).apply();
                        Blur.invalidate();
                    }
                }));
        String pack = Cfg.str(this, Cfg.ICON_PACK, "");
        add(Ui.row(this, "Icon pack", pack.length() == 0 ? "System icons" : pack, new View.OnClickListener() {
            @Override public void onClick(View v) {
                chooseIconPack();
            }
        }));

        // ---- Home screen and drawer
        section("Home screen and drawer");
        final String[] drawerNames = {"Swipe pages (grid)", "Vertical grid", "Vertical list"};
        add(Ui.row(this, Glyph.GRID, 0xFF0A84FF, "App drawer layout", drawerNames[Cfg.sp(this).getInt(Cfg.DRAWER_STYLE, 0)],
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("App drawer layout")
                                .setSingleChoiceItems(drawerNames, Cfg.sp(LauncherSettingsActivity.this).getInt(Cfg.DRAWER_STYLE, 0),
                                        new DialogInterface.OnClickListener() {
                                            @Override public void onClick(DialogInterface d, int which) {
                                                Cfg.sp(LauncherSettingsActivity.this).edit().putInt(Cfg.DRAWER_STYLE, which).apply();
                                                render();
                                            }
                                        }).show();
                    }
                }));
        add(Ui.switchRow(this, Glyph.SEARCH, 0xFF5E5CE6, "Alphabet index", "A to Z strip on the edge of the drawer",
                Cfg.bool(this, Cfg.ALPHA_INDEX, true), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, Cfg.ALPHA_INDEX, on);
                    }
                }));
        final String[] grids = {"4 x 5", "4 x 6", "5 x 5", "5 x 6"};
        final int[][] gridVals = {{4, 5}, {4, 6}, {5, 5}, {5, 6}};
        add(Ui.row(this, Glyph.GRID, 0xFF34C759, "Home screen grid",
                Cfg.sp(this).getInt(Cfg.GRID_COLS, 4) + " x " + Cfg.sp(this).getInt(Cfg.GRID_ROWS, 5),
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("Columns x rows")
                                .setItems(grids, new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt(Cfg.GRID_COLS, gridVals[which][0])
                                                .putInt(Cfg.GRID_ROWS, gridVals[which][1]).apply();
                                        render();
                                    }
                                }).show();
                    }
                }));
        final String[] sizes = {"Small", "Medium", "Large", "Extra large"};
        final int[] sizeVals = {85, 100, 115, 130};
        int curScale = Cfg.sp(this).getInt(Cfg.ICON_SCALE, 100);
        String curSize = "Medium";
        for (int i = 0; i < sizeVals.length; i++) {
            if (sizeVals[i] == curScale) {
                curSize = sizes[i];
            }
        }
        add(Ui.row(this, Glyph.SPARK, 0xFFFF9F0A, "Icon size", curSize, new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("Icon size")
                        .setItems(sizes, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                Cfg.sp(LauncherSettingsActivity.this).edit().putInt(Cfg.ICON_SCALE, sizeVals[which]).apply();
                                render();
                            }
                        }).show();
            }
        }));
        add(Ui.switchRow(this, "Icon labels", "App names under icons", Cfg.bool(this, Cfg.SHOW_LABELS, true),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, Cfg.SHOW_LABELS, on);
                    }
                }));
        add(Ui.switchRow(this, "Unified system icons", "Phone, Messages, Camera, Settings and more share one icon style (glass mode)",
                Cfg.bool(this, Cfg.UNIFIED_ICONS, true), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, Cfg.UNIFIED_ICONS, on);
                    }
                }));
        add(Ui.row(this, Glyph.PHOTOS, 0xFFFF375F, "Wallpaper", "Built-in wallpapers or your photos", open(WallpaperStudioActivity.class)));

        section("Messages");
        MsgSettings.addRows(this, group, new Runnable() {
            @Override public void run() {
                render();
            }
        });

        // ---- System overlays
        section("System overlays");
        add(Ui.switchRow(this, Glyph.PHONE, 0xFF0A84FF, "iOS status bar and Dynamic Island",
                "Covers the Vivo status bar: time, signal, battery, island for charging, purge, hotspot, music, messages",
                Cfg.bool(this, Cfg.STATUS_BAR, false), overlayToggle(Cfg.STATUS_BAR)));
        add(Ui.switchRow(this, Glyph.BELL, 0xFFFF453A, "Island: floating notifications", "New notifications drop down as a banner. Tap to open, swipe up to dismiss",
                Cfg.bool(this, SystemUiOverlayService.ISL_NOTIF, true), islandToggle(SystemUiOverlayService.ISL_NOTIF)));
        add(Ui.switchRow(this, Glyph.BOLT, 0xFF34C759, "Island: charging", "Shows the percentage while plugged in",
                Cfg.bool(this, SystemUiOverlayService.ISL_CHARGE, true), islandToggle(SystemUiOverlayService.ISL_CHARGE)));
        add(Ui.switchRow(this, Glyph.MUSIC, 0xFFFF375F, "Island: music", "Animated bars while music plays",
                Cfg.bool(this, SystemUiOverlayService.ISL_MUSIC, true), islandToggle(SystemUiOverlayService.ISL_MUSIC)));
        add(Ui.switchRow(this, Glyph.TORCH, 0xFFFFD60A, "Island: flashlight", "A reminder while the torch is on",
                Cfg.bool(this, SystemUiOverlayService.ISL_TORCH, true), islandToggle(SystemUiOverlayService.ISL_TORCH)));
        add(Ui.switchRow(this, Glyph.WIFI, 0xFF0A84FF, "Island: hotspot", "Shows when the hotspot is on",
                Cfg.bool(this, SystemUiOverlayService.ISL_HOTSPOT, true), islandToggle(SystemUiOverlayService.ISL_HOTSPOT)));
        add(Ui.switchRow(this, Glyph.WIFI, 0xFF0A84FF, "Island always visible",
                "Off: the island only pops up when it has something to show", Cfg.bool(this, SystemUiOverlayService.ISL_ALWAYS, true),
                islandToggle(SystemUiOverlayService.ISL_ALWAYS)));
        add(Ui.sliderRow(this, Glyph.SPARK, 0xFFFF9F0A, "Banner time (seconds)", Cfg.sp(this).getInt("banner_ms", 4500) / 1000 - 2, 8,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt("banner_ms", (v + 2) * 1000).apply();
                    }
                }));
        add(Ui.switchRow(this, Glyph.HOME, 0xFF34C759, "Gesture navigation",
                "Bottom pill: swipe up Home, hold for recents, slide to switch. Edge swipe is Back",
                Cfg.bool(this, Overlays.GESTURES, false), overlayToggle(Overlays.GESTURES)));
        add(Ui.switchRow(this, Glyph.EYEOFF, 0xFF8E8E93, "Hide the gesture bar",
                "Gestures keep working, the pill itself is invisible", Cfg.bool(this, "gp_hide", false),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton bt, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, "gp_hide", on);
                        SystemUiOverlayService.rebuildGestures();
                    }
                }));
        add(Ui.sliderRow(this, Glyph.HOME, 0xFF34C759, "Gesture bar width", Cfg.sp(this).getInt("gp_w", 40), 100,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt("gp_w", v).apply();
                        if (user) SystemUiOverlayService.rebuildGestures();
                    }
                }));
        add(Ui.sliderRow(this, Glyph.SUN, 0xFFFF9F0A, "Gesture bar opacity", Cfg.sp(this).getInt("gp_a", 70) - 10, 90,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt("gp_a", v + 10).apply();
                        if (user) SystemUiOverlayService.rebuildGestures();
                    }
                }));
        add(lockChoice("Gesture bar colour", "gp_c", 0, new String[]{"Automatic", "White", "Black"}));
        add(Ui.switchRow(this, Glyph.SPARK, 0xFF8E8E93, "Quick Ball",
                "Floating orb: Home, Back, Lock, Recents, Control Center, Deep Purge",
                Cfg.bool(this, Cfg.QUICK_BALL, false), overlayToggle(Cfg.QUICK_BALL)));
        add(Ui.row(this, Glyph.GRID, 0xFF5E5CE6, "Control Center and notifications", "Same page the status bar pulls down",
                open(NotificationCenterActivity.class)));
        add(Ui.row(this, Glyph.GRID, 0xFF30B0C7, "Stacked recents", "Flick, tap to open, swipe up to kill", open(StackedRecentsActivity.class)));

        // ---- Night Shield (force dark filter)
        section("Glass");
        add(Ui.sliderRow(this, Glyph.SUN, 0xFF0A84FF, "Glass transparency", Cfg.sp(this).getInt("glass_a", 50), 100,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt("glass_a", v).apply();
                    }
                }));
        section("Fonts");
        add(Ui.row(this, Glyph.BRUSH, 0xFF5E5CE6, "Font", FontManager.FAMILIES[Cfg.sp(this).getInt(FontManager.FAMILY, 0)],
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        final java.util.ArrayList<CharSequence> names = new java.util.ArrayList<CharSequence>();
                        final java.util.ArrayList<Integer> ids = new java.util.ArrayList<Integer>();
                        for (int i = 0; i < FontManager.FAMILIES.length; i++) {
                            if (FontManager.available(LauncherSettingsActivity.this, i)) {
                                names.add(FontManager.FAMILIES[i]);
                                ids.add(i);
                            }
                        }
                        int cur = Math.max(0, ids.indexOf(Cfg.sp(LauncherSettingsActivity.this).getInt(FontManager.FAMILY, 0)));
                        new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("Font")
                                .setSingleChoiceItems(names.toArray(new CharSequence[0]), cur, new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt(FontManager.FAMILY, ids.get(which)).apply();
                                        d.dismiss();
                                        FontManager.apply(LauncherSettingsActivity.this);
                                        recreate();
                                    }
                                }).show();
                    }
                }));
        add(lockChoiceFont());
        section("Sizes");
        add(Ui.sliderRow(this, Glyph.GRID, 0xFF5E5CE6, "Search pill size", Cfg.sp(this).getInt("search_size", 4), 12,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt("search_size", v).apply();
                    }
                }));
        add(Ui.sliderRow(this, Glyph.GRID, 0xFF0A84FF, "Tab bar icon size", Cfg.sp(this).getInt("tab_icon", 6), 14,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt("tab_icon", v).apply();
                    }
                }));
        section("Control Center");
        add(Ui.sliderRow(this, Glyph.GRID, 0xFF8E8E93, "Control Center size", Cfg.sp(this).getInt("cc_scale", 100) - 60, 40,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt("cc_scale", v + 60).apply();
                    }
                }));
        add(Ui.row(this, Glyph.GEAR, 0xFF0A84FF, "Choose controls", "Open Control Center and tap + to add or remove controls", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LauncherSettingsActivity.this, NotificationCenterActivity.class)
                        .putExtra(NotificationCenterActivity.EXTRA_PANEL, "control"));
            }
        }));
        section("Night Shield");
        int nsMode = NightShield.mode(this);
        add(Ui.row(this, Glyph.MOON, 0xFF5E5CE6, "Dark filter over every app",
                nsMode == NightShield.MODE_OFF ? "Off" : nsMode == NightShield.MODE_ALWAYS ? "Always on"
                        : "Scheduled " + NightShield.startHour(this) + ":00 to " + NightShield.endHour(this) + ":00",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("Night Shield")
                                .setSingleChoiceItems(new CharSequence[]{"Off", "Always on", "Scheduled"},
                                        NightShield.mode(LauncherSettingsActivity.this), new DialogInterface.OnClickListener() {
                                            @Override public void onClick(DialogInterface d, int which) {
                                                Cfg.sp(LauncherSettingsActivity.this).edit().putInt(NightShield.MODE, which).apply();
                                                d.dismiss();
                                                if (which != 0 && !NightShield.canDraw(LauncherSettingsActivity.this)) {
                                                    startActivity(NightShield.permissionIntent(LauncherSettingsActivity.this));
                                                }
                                                NightShield.evaluate(LauncherSettingsActivity.this);
                                                render();
                                            }
                                        }).show();
                    }
                }));
        add(Ui.sliderRow(this, Glyph.SUN, 0xFFFF9F0A, "Strength (0 light to 3 extreme)", NightShield.level(this), 3,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt(NightShield.LEVEL, v).apply();
                        NightShield.evaluate(LauncherSettingsActivity.this);
                    }
                }));
        add(Ui.switchRow(this, "Warm tint", "Amber, easier on the eyes at night", Cfg.bool(this, NightShield.WARM, false),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, NightShield.WARM, on);
                        NightShield.evaluate(LauncherSettingsActivity.this);
                    }
                }));
        add(Ui.row(this, "Schedule", NightShield.startHour(this) + ":00 to " + NightShield.endHour(this) + ":00",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        pickHour("Turn on at", NightShield.START, new Runnable() {
                            @Override public void run() {
                                pickHour("Turn off at", NightShield.END, new Runnable() {
                                    @Override public void run() {
                                        NightShield.evaluate(LauncherSettingsActivity.this);
                                        render();
                                    }
                                });
                            }
                        });
                    }
                }));
        add(Ui.row(this, "How it works", NightShield.canDraw(this)
                ? "A touch-through dim layer, not true per-app dark mode. Android 4.4 cannot re-theme other apps."
                : "Needs Draw over other apps permission. Tap Dark filter to grant it.", null));

        // ---- Lock screen
        section("Google");
        add(Ui.row(this, "Google services and Gmail", "Status, sign-in, and where to get each app", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LauncherSettingsActivity.this, GoogleServicesActivity.class));
            }
        }));
        section("Lock screen");
        add(Ui.row(this, "Face unlock", FaceUnlock.enabled(this) ? "On. Tap to retrain or remove" : "Set up with the front camera",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (FaceUnlock.enrolled(LauncherSettingsActivity.this)) {
                            new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("Face unlock")
                                    .setMessage("Convenience only: a photo of you could unlock the screen, so keep your PIN set.")
                                    .setPositiveButton("Retrain", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface d, int w) {
                                            startActivity(new Intent(LauncherSettingsActivity.this, FaceEnrollActivity.class));
                                        }
                                    }).setNegativeButton("Remove", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface d, int w) {
                                            FaceUnlock.clear(LauncherSettingsActivity.this);
                                            render();
                                        }
                                    }).show();
                        } else {
                            startActivity(new Intent(LauncherSettingsActivity.this, FaceEnrollActivity.class));
                        }
                    }
                }));
        add(lockChoice("Clock weight", "lk_weight", 1, new String[]{"Thin", "Light", "Regular", "Bold"}));
        add(lockChoice("Clock colour", "lk_color", 0, new String[]{"White", "Sand", "Sky", "Mint", "Black"}));
        add(Ui.sliderRow(this, Glyph.SUN, 0xFF0A84FF, "Clock size", Cfg.sp(this).getInt("lk_scale", 100) - 50, 50,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean user) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt("lk_scale", v + 50).apply();
                    }
                }));
        add(Ui.switchRow(this, "Tall clock digits", "Stretched iOS-style numerals",
                Cfg.sp(this).getBoolean("lk_tall", true), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.sp(LauncherSettingsActivity.this).edit().putBoolean("lk_tall", on).apply();
                    }
                }));
        add(Ui.switchRow(this, "Custom lock screen",
                "Set Android's own screen lock to None first, or you will see both",
                LockState.enabled(this), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, LockState.ENABLED, on);
                        if (!on) {
                            LockState.unlock(LauncherSettingsActivity.this);
                        }
                        KeyguardHolder.apply(LauncherSettingsActivity.this);
                    }
                }));
        add(Ui.switchRow(this, "Hide the phone's own lock screen",
                "Works when Vivo's lock is None or Swipe. A PIN or pattern in Vivo settings can't be bypassed, so remove it and use Lumen's PIN",
                Cfg.bool(this, "hide_system_lock", true), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, "hide_system_lock", on);
                        KeyguardHolder.apply(LauncherSettingsActivity.this);
                    }
                }));
        add(Ui.row(this, LockState.hasPin(this) ? "Change PIN" : "Set 4-digit PIN",
                "Stored as a salted SHA-256 hash; 5 wrong tries freeze the keypad for 30 s", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        askPin();
                    }
                }));
        if (LockState.hasPin(this)) {
            add(Ui.row(this, "Remove PIN", "Slide-up unlocks without a PIN", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    LockState.clearPin(LauncherSettingsActivity.this);
                    render();
                }
            }));
        }
        add(Ui.row(this, "Auto-sleep after 8 s idle",
                LauncherDeviceAdminReceiver.isActive(this) ? "Device admin active" : "Tap to grant device admin (screen lock only)",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!LauncherDeviceAdminReceiver.isActive(LauncherSettingsActivity.this)) {
                            startActivity(LauncherDeviceAdminReceiver.enableIntent(LauncherSettingsActivity.this));
                        }
                    }
                }));
        add(Ui.row(this, "Notification summary",
                LumenNotificationListener.isEnabled(this) ? "Access granted (app names and counts only)"
                        : "Tap to grant Notification access for the iOS lock summary",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            startActivity(LumenNotificationListener.settingsIntent());
                        } catch (Throwable t) {
                            Ui.toast(LauncherSettingsActivity.this, "Not available on this ROM");
                        }
                    }
                }));
        add(Ui.row(this, "Lock now", "Shows the lock screen immediately", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!LockState.enabled(LauncherSettingsActivity.this)) {
                    Ui.toast(LauncherSettingsActivity.this, "Turn on the custom lock screen first");
                    return;
                }
                LockState.lockAndShow(LauncherSettingsActivity.this);
            }
        }));

        // ---- Clarity
        section("Clarity Mode");
        add(Ui.switchRow(this, "Clarity Mode", "Text-only shell, radios and sync throttled",
                ClarityController.isOn(this), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        if (on == ClarityController.isOn(LauncherSettingsActivity.this)) {
                            return;
                        }
                        if (on) {
                            String skipped = ClarityController.enter(LauncherSettingsActivity.this);
                            if (skipped.length() > 0) {
                                Ui.toastLong(LauncherSettingsActivity.this, "Not applied: " + skipped);
                            }
                        } else {
                            ClarityController.exit(LauncherSettingsActivity.this);
                        }
                    }
                }));
        add(Ui.row(this, Glyph.BRUSH, 0xFF5E5CE6, "Customise Clarity", "Layout, accent colour, shortcuts, what it switches off", open(ClaritySettingsActivity.class)));
        add(Ui.switchRow(this, "Network firewall (null-route VPN)",
                Build.VERSION.SDK_INT >= 21 ? "Allowed apps bypass the block"
                        : "KitKat cannot exempt single apps: Internet and Hotspot open it while in use",
                Cfg.bool(this, Cfg.FW_ENABLED, false), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        toggleFirewall(on);
                    }
                }));
        add(Ui.row(this, "Firewall allowed apps", Cfg.set(this, Cfg.FW_ALLOW).size() + " selected"
                + (Build.VERSION.SDK_INT < 21 ? " (used on Android 5.0 and newer)" : ""), new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickApps("Apps that bypass the firewall", Cfg.FW_ALLOW);
            }
        }));
        if (Build.VERSION.SDK_INT >= 23 && !ClarityController.canWriteSettings(this)) {
            add(Ui.row(this, "Allow modifying system settings", "Needed to drop screen brightness", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startActivity(ClarityController.writeSettingsIntent(LauncherSettingsActivity.this));
                }
            }));
        }

        // ---- Deep purge
        section("Deep Purge");
        add(Ui.row(this, "Deep Purge now", "Kill background processes and services", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.toast(LauncherSettingsActivity.this, "Deep Purge running...");
                DeepPurgeEngine.purgeAsync(LauncherSettingsActivity.this, new Ui.StringCallback() {
                    @Override public void on(final String value) {
                        main.post(new Runnable() {
                            @Override public void run() {
                                Ui.toastLong(LauncherSettingsActivity.this, value);
                            }
                        });
                    }
                });
            }
        }));
        add(Ui.switchRow(this, "Purge when the screen turns off", "Runs once on every screen-off",
                Cfg.bool(this, Cfg.PURGE_SCREEN_OFF, true), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        Cfg.putBool(LauncherSettingsActivity.this, Cfg.PURGE_SCREEN_OFF, on);
                    }
                }));
        add(Ui.row(this, "Never purge these apps", Cfg.set(this, Cfg.PURGE_KEEP).size()
                + " selected (music players, messengers)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickApps("Never purge", Cfg.PURGE_KEEP);
            }
        }));

        // ---- Neutralizer
        section("System Neutralizer");
        add(Ui.row(this, "Accessibility service",
                SystemNeutralizerService.isEnabled(this) ? "Enabled" : "Off: tap, then enable \"Lumen System Neutralizer\"",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(SystemNeutralizerService.settingsIntent());
                    }
                }));
        add(Ui.row(this, "Status", neutralizerStatus.length() > 0 ? neutralizerStatus : SystemNeutralizerService.lastSummary(), null));
        add(Ui.row(this, "Disable system bloatware...",
                "Vivo/BBK/iQOO and Google/AOSP apps found on this phone", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        scanBloat();
                    }
                }));
        add(Ui.row(this, "Force-stop running apps...", "Pick user apps to stop through App Info", new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickForceStop();
            }
        }));
        add(Ui.row(this, "Restore disabled apps...", "Re-enable packages that are currently disabled", new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickRestore();
            }
        }));

        // ---- Built-in vs system apps
        section("Built-in apps");
        boolean allLumen = true;
        for (String slot : AppRouting.SLOTS) {
            if (AppRouting.mode(this, slot) != 0) allLumen = false;
        }
        add(Ui.switchRow(this, Glyph.HOME, 0xFF34C759, "Use Lumen apps as default",
                "Phone, Messages and Files open Lumen's own, and the phone's apps disappear from the launcher",
                allLumen, new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton bt, boolean on) {
                        if (!bt.isPressed() && !bt.isShown()) return;
                        for (String slot : AppRouting.SLOTS) AppRouting.setMode(LauncherSettingsActivity.this, slot, on ? 0 : 2);
                        render();
                    }
                }));
        StringBuilder sum = new StringBuilder();
        for (String slot : AppRouting.SLOTS) {
            if (sum.length() > 0) sum.append(", ");
            sum.append(AppRouting.title(slot)).append(": ").append(AppRouting.MODE_NAMES[AppRouting.mode(this, slot)]);
        }
        add(Ui.row(this, Glyph.GEAR, 0xFF8E8E93, "Choose which to use or keep", sum.toString(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                final CharSequence[] names = new CharSequence[AppRouting.SLOTS.length];
                for (int i = 0; i < names.length; i++) names[i] = AppRouting.title(AppRouting.SLOTS[i]);
                new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("Choose an app")
                        .setItems(names, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                final String slot = AppRouting.SLOTS[which];
                                new IosDialog.Builder(LauncherSettingsActivity.this).setTitle(AppRouting.title(slot))
                                        .setSingleChoiceItems(new CharSequence[]{"Lumen only (hide the phone's)", "Phone's own only", "Keep both"},
                                                AppRouting.mode(LauncherSettingsActivity.this, slot),
                                                new DialogInterface.OnClickListener() {
                                                    @Override public void onClick(DialogInterface d2, int w) {
                                                        AppRouting.setMode(LauncherSettingsActivity.this, slot, w);
                                                        d2.dismiss();
                                                        render();
                                                    }
                                                }).show();
                            }
                        }).show();
            }
        }));

        // ---- Online
        section("Online sync (only when you tap)");
        add(Ui.row(this, "Sync bloat database", "Refresh the list of safe, caution and protected packages",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        OnlineResourceManager.syncBloat(LauncherSettingsActivity.this, report());
                    }
                }));
        add(Ui.row(this, "Theme presets", "Mode, accent, wallpaper, icon pack", new View.OnClickListener() {
            @Override public void onClick(View v) {
                OnlineResourceManager.syncPresets(LauncherSettingsActivity.this, new OnlineResourceManager.Callback() {
                    @Override public void done(boolean ok, String message) {
                        Ui.toast(LauncherSettingsActivity.this, message);
                        if (ok) {
                            choosePreset();
                        }
                    }
                });
            }
        }));
        add(Ui.row(this, "Icon packs", "Built-in iOS icons, plus any installed pack", new View.OnClickListener() {
            @Override public void onClick(View v) {
                chooseIconPack();
            }
        }));
        add(Ui.row(this, "Wallpapers", "Built-in wallpapers and the wallpaper studio", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LauncherSettingsActivity.this, WallpaperStudioActivity.class));
            }
        }));
        add(Ui.row(this, "Check for launcher update", "Checks GitHub once, nothing runs in the background",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        checkUpdate();
                    }
                }));

        // ---- Tools
        section("Tools");
        add(Ui.row(this, Glyph.BATTERY, 0xFF34C759, "Battery and power", "Telemetry, Fast Charge, Battery Saver, Super Saver", open(BatteryActivity.class)));
        add(Ui.row(this, Glyph.POWER, 0xFF34C759, "Disabled Apps", "See and re-enable any disabled app, system ones too", open(DisabledAppsActivity.class)));
        add(Ui.row(this, Glyph.EYEOFF, 0xFF8E8E93, "Hidden Apps", "Vault for any app. Pinch out on the home screen or type #vault in search", open(HiddenAppsActivity.class)));
        add(Ui.row(this, Glyph.SPARK, 0xFF5E5CE6, "Run setup again", "The first-run Setup Assistant", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LauncherSettingsActivity.this, SetupWizardActivity.class));
            }
        }));
        add(Ui.row(this, "Lumen Store", "F-Droid, IzzyOnDroid and GitHub catalogs for Android 4.4", open(AppStoreActivity.class)));
        add(Ui.row(this, "Hidden Activity Explorer", "Launch or pin hidden Settings screens", open(HiddenActivityExplorer.class)));
        add(Ui.row(this, "Set as default launcher", "Opens the Home app chooser", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        }));
    }

    /** "Apple ID" style card at the top: device name, OS name and build. */
    private View deviceCard() {
        LinearLayout card = Ui.group(this);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 16), Cfg.dp(this, 16), Cfg.dp(this, 16));
        int sz = Cfg.dp(this, 56);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(sz, sz);
        gp.rightMargin = Cfg.dp(this, 14);
        row.addView(new Glyph(this, Glyph.SPARK, 0xFFFFFFFF, 0xFF5E5CE6), gp);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        String model = (Build.MANUFACTURER + " " + Build.MODEL).trim();
        col.addView(Ui.text(this, model + " \u2022 LumenOS 27", 18, Ui.FG));
        col.addView(Ui.text(this, "Android " + Build.VERSION.RELEASE + " \u2022 Lumen 1.1", 13, Ui.SUB));
        row.addView(col);
        card.addView(row);
        return card;
    }

    private View lockChoiceFont() {
        int cur = Cfg.sp(this).getInt(FontManager.WEIGHT, 0);
        return Ui.row(this, Glyph.SPARK, 0xFF8E8E93, "Weight", FontManager.WEIGHTS[cur], new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(LauncherSettingsActivity.this).setTitle("Weight")
                        .setSingleChoiceItems(FontManager.WEIGHTS, Cfg.sp(LauncherSettingsActivity.this).getInt(FontManager.WEIGHT, 0),
                                new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt(FontManager.WEIGHT, which).apply();
                                        d.dismiss();
                                        FontManager.apply(LauncherSettingsActivity.this);
                                        recreate();
                                    }
                                }).show();
            }
        });
    }

    private View lockChoice(final String title, final String key, final int def, final String[] names) {
        int cur = Math.max(0, Math.min(names.length - 1, Cfg.sp(this).getInt(key, def)));
        return Ui.row(this, title, names[cur], new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(LauncherSettingsActivity.this).setTitle(title)
                        .setSingleChoiceItems(names, Cfg.sp(LauncherSettingsActivity.this).getInt(key, def),
                                new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        Cfg.sp(LauncherSettingsActivity.this).edit().putInt(key, which).apply();
                                        SystemUiOverlayService.rebuildGestures();
                                        d.dismiss();
                                        render();
                                    }
                                }).show();
            }
        });
    }

    private CompoundButton.OnCheckedChangeListener islandToggle(final String key) {
        return new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                Cfg.putBool(LauncherSettingsActivity.this, key, on);
                Overlays.evaluate(LauncherSettingsActivity.this);
            }
        };
    }

    private CompoundButton.OnCheckedChangeListener overlayToggle(final String key) {
        return new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                Cfg.putBool(LauncherSettingsActivity.this, key, on);
                if (on && !NightShield.canDraw(LauncherSettingsActivity.this)) {
                    Ui.toastLong(LauncherSettingsActivity.this, "Allow Draw over other apps, then switch this on again");
                    startActivity(NightShield.permissionIntent(LauncherSettingsActivity.this));
                    return;
                }
                Overlays.evaluate(LauncherSettingsActivity.this);
            }
        };
    }

    private void pickHour(String title, final String key, final Runnable then) {
        CharSequence[] hrs = new CharSequence[24];
        for (int i = 0; i < 24; i++) {
            hrs[i] = (i < 10 ? "0" : "") + i + ":00";
        }
        new IosDialog.Builder(this).setTitle(title).setItems(hrs, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                Cfg.sp(LauncherSettingsActivity.this).edit().putInt(key, which).apply();
                                        SystemUiOverlayService.rebuildGestures();
                then.run();
            }
        }).show();
    }

    private OnlineResourceManager.Callback report() {
        return new OnlineResourceManager.Callback() {
            @Override public void done(boolean ok, String message) {
                Ui.toastLong(LauncherSettingsActivity.this, message);
                render();
            }
        };
    }

    private void urlRow(String label, final String key) {
        String v = Cfg.str(this, key, "");
        add(Ui.row(this, label, v.length() == 0 ? "Not set" : v, new View.OnClickListener() {
            @Override public void onClick(View x) {
                Ui.input(LauncherSettingsActivity.this, "URL", "https://raw.githubusercontent.com/<user>/<repo>/main/file",
                        Cfg.str(LauncherSettingsActivity.this, key, ""), new Ui.StringCallback() {
                            @Override public void on(String value) {
                                if (value.length() == 0 || value.startsWith("https://") || value.startsWith("http://")) {
                                    Cfg.putStr(LauncherSettingsActivity.this, key, value);
                                    render();
                                } else {
                                    Ui.toast(LauncherSettingsActivity.this, "Enter a full http(s) URL");
                                }
                            }
                        });
            }
        }));
    }

    // ------------------------------------------------------------------ actions

    private void chooseIconPack() {
        final List<String> packs = OnlineResourceManager.installedIconPacks(this);
        final List<String> names = new ArrayList<String>();
        names.add("System icons");
        names.addAll(packs);
        new IosDialog.Builder(this).setTitle("Icon pack")
                .setItems(names.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        Cfg.putStr(LauncherSettingsActivity.this, Cfg.ICON_PACK, which == 0 ? "" : packs.get(which - 1));
                        render();
                    }
                }).show();
    }

    private void choosePreset() {
        final List<OnlineResourceManager.Preset> presets = OnlineResourceManager.cachedPresets(this);
        if (presets.isEmpty()) {
            return;
        }
        List<String> names = new ArrayList<String>();
        for (OnlineResourceManager.Preset p : presets) {
            names.add(p.name);
        }
        new IosDialog.Builder(this).setTitle("Theme preset")
                .setItems(names.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        OnlineResourceManager.applyPreset(LauncherSettingsActivity.this, presets.get(which), report());
                    }
                }).show();
    }

    private void askPin() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint("4 digits");
        e.setSingleLine(true);
        new IosDialog.Builder(this).setTitle("New PIN").setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String p = e.getText().toString().trim();
                        if (p.matches("\\d{4}")) {
                            LockState.setPin(LauncherSettingsActivity.this, p);
                            render();
                        } else {
                            Ui.toast(LauncherSettingsActivity.this, "The PIN must be exactly 4 digits");
                        }
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void toggleFirewall(boolean on) {
        if (!on) {
            Cfg.putBool(this, Cfg.FW_ENABLED, false);
            ClarityFirewallVpnService.stop(this);
            return;
        }
        Intent consent = ClarityFirewallVpnService.consentIntent(this);
        if (consent != null) {
            startActivityForResult(consent, REQ_VPN);
        } else {
            Cfg.putBool(this, Cfg.FW_ENABLED, true);
            seedFirewallAllowList();
            if (ClarityController.isOn(this)) {
                ClarityFirewallVpnService.start(this);
            }
        }
    }

    /** First enable: let the default browser through so Internet works on Android 5.0 and newer. */
    private void seedFirewallAllowList() {
        if (!Cfg.set(this, Cfg.FW_ALLOW).isEmpty()) {
            return;
        }
        HomeStore.Entry browser = Sys.resolve(this, Sys.category(Intent.CATEGORY_APP_BROWSER));
        if (browser != null && browser.component() != null) {
            Set<String> s = new HashSet<String>();
            s.add(browser.component().getPackageName());
            Cfg.putSet(this, Cfg.FW_ALLOW, s);
        }
    }

    /** Multi-choice picker over launchable apps, persisted as a package set under the given key. */
    private void pickApps(String title, final String key) {
        PackageManager pm = getPackageManager();
        Map<String, String> byPkg = new LinkedHashMap<String, String>();
        List<ResolveInfo> l = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        for (ResolveInfo ri : l) {
            byPkg.put(ri.activityInfo.packageName, String.valueOf(ri.loadLabel(pm)));
        }
        final List<String> pkgs = new ArrayList<String>(byPkg.keySet());
        Collections.sort(pkgs, new Comparator<String>() {
            @Override public int compare(String a, String b) {
                return byLabel(byPkg, a).compareToIgnoreCase(byLabel(byPkg, b));
            }
        });
        Set<String> current = Cfg.set(this, key);
        final boolean[] checked = new boolean[pkgs.size()];
        CharSequence[] labels = new CharSequence[pkgs.size()];
        for (int i = 0; i < pkgs.size(); i++) {
            labels[i] = byPkg.get(pkgs.get(i));
            checked[i] = current.contains(pkgs.get(i));
        }
        new IosDialog.Builder(this).setTitle(title)
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface d, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                }).setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Set<String> out = new HashSet<String>();
                        for (int i = 0; i < checked.length; i++) {
                            if (checked[i]) {
                                out.add(pkgs.get(i));
                            }
                        }
                        Cfg.putSet(LauncherSettingsActivity.this, key, out);
                        render();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private static String byLabel(Map<String, String> m, String k) {
        String v = m.get(k);
        return v == null ? k : v;
    }

    // ------------------------------------------------------------------ neutralizer pickers

    private void scanBloat() {
        Ui.toast(this, "Scanning...");
        new Thread(new Runnable() {
            @Override public void run() {
                final List<BloatDatabase.Item> items = BloatDatabase.scan(LauncherSettingsActivity.this);
                main.post(new Runnable() {
                    @Override public void run() {
                        showBloat(items);
                    }
                });
            }
        }).start();
    }

    private void showBloat(final List<BloatDatabase.Item> items) {
        if (items.isEmpty()) {
            Ui.toast(this, "No known bloatware found");
            return;
        }
        final boolean[] checked = new boolean[items.size()];
        CharSequence[] labels = new CharSequence[items.size()];
        String[] tag = {"[safe] ", "[caution] ", "[vendor] "};
        for (int i = 0; i < items.size(); i++) {
            BloatDatabase.Item it = items.get(i);
            labels[i] = tag[it.tier] + it.label + (it.enabled ? "" : " (disabled)");
            checked[i] = it.tier == BloatDatabase.TIER_SAFE && it.enabled;
        }
        new IosDialog.Builder(this).setTitle("Disable system apps")
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface d, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                }).setPositiveButton("Queue", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        List<String> pk = new ArrayList<String>();
                        for (int i = 0; i < checked.length; i++) {
                            if (checked[i]) {
                                pk.add(items.get(i).pkg);
                            }
                        }
                        queue(pk, SystemNeutralizerService.MODE_DISABLE);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void pickForceStop() {
        final List<String> pkgs = DeepPurgeEngine.runningUserPackages(this);
        if (pkgs.isEmpty()) {
            Ui.toast(this, "No user apps are running");
            return;
        }
        final PackageManager pm = getPackageManager();
        CharSequence[] labels = new CharSequence[pkgs.size()];
        final boolean[] checked = new boolean[pkgs.size()];
        for (int i = 0; i < pkgs.size(); i++) {
            try {
                labels[i] = pm.getApplicationLabel(pm.getApplicationInfo(pkgs.get(i), 0));
            } catch (PackageManager.NameNotFoundException e) {
                labels[i] = pkgs.get(i);
            }
        }
        new IosDialog.Builder(this).setTitle("Force stop")
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface d, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                }).setPositiveButton("Queue", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        List<String> pk = new ArrayList<String>();
                        for (int i = 0; i < checked.length; i++) {
                            if (checked[i]) {
                                pk.add(pkgs.get(i));
                            }
                        }
                        queue(pk, SystemNeutralizerService.MODE_FORCE_STOP);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void pickRestore() {
        final PackageManager pm = getPackageManager();
        final List<String> pkgs = new ArrayList<String>();
        final List<CharSequence> names = new ArrayList<CharSequence>();
        for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
            if (!ai.enabled) {
                pkgs.add(ai.packageName);
                names.add(ai.loadLabel(pm));
            }
        }
        if (pkgs.isEmpty()) {
            Ui.toast(this, "Nothing is disabled");
            return;
        }
        final boolean[] checked = new boolean[pkgs.size()];
        new IosDialog.Builder(this).setTitle("Re-enable apps")
                .setMultiChoiceItems(names.toArray(new CharSequence[0]), checked,
                        new DialogInterface.OnMultiChoiceClickListener() {
                            @Override public void onClick(DialogInterface d, int which, boolean isChecked) {
                                checked[which] = isChecked;
                            }
                        }).setPositiveButton("Queue", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        List<String> pk = new ArrayList<String>();
                        for (int i = 0; i < checked.length; i++) {
                            if (checked[i]) {
                                pk.add(pkgs.get(i));
                            }
                        }
                        queue(pk, SystemNeutralizerService.MODE_ENABLE);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void queue(List<String> pkgs, int mode) {
        if (pkgs.isEmpty()) {
            return;
        }
        int n = SystemNeutralizerService.enqueue(this, pkgs, mode);
        if (n == 0) {
            Ui.toast(this, "Nothing queued (protected or already queued)");
            return;
        }
        if (!SystemNeutralizerService.isEnabled(this)) {
            new IosDialog.Builder(this).setTitle("Enable the service")
                    .setMessage(n + " apps are queued. Turn on \"Lumen System Neutralizer\" in Accessibility; the batch starts as soon as it is on.")
                    .setPositiveButton("Open Accessibility", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            startActivity(SystemNeutralizerService.settingsIntent());
                        }
                    }).setNegativeButton("Later", null).show();
        } else {
            Ui.toastLong(this, n + " queued. Lumen will open each App Info page; please do not touch the screen.");
        }
    }

    // ------------------------------------------------------------------ OTA

    private void checkUpdate() {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final org.json.JSONObject o = new org.json.JSONObject(
                            OnlineResourceManager.fetchString(LauncherSettingsActivity.this, OnlineResourceManager.DEF_RELEASES, 256 * 1024));
                    String tag = o.getString("tag_name");
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("build(\\d+)").matcher(tag);
                    if (!m.find()) {
                        throw new Exception("Unrecognised release " + tag);
                    }
                    final int vc = Integer.parseInt(m.group(1)) + 100;
                    final String vn = tag;
                    org.json.JSONArray assets = o.getJSONArray("assets");
                    String found = "";
                    for (int i = 0; i < assets.length(); i++) {
                        String u = assets.getJSONObject(i).optString("browser_download_url");
                        if (u.endsWith(".apk")) {
                            found = u;
                        }
                    }
                    if (found.length() == 0) {
                        throw new Exception("No APK in the latest release");
                    }
                    final String apk = found;
                    final String sha = "";
                    int mine = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
                    final boolean newer = vc > mine;
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (!newer) {
                                Ui.toast(LauncherSettingsActivity.this, "You are up to date");
                                return;
                            }
                            Intent i = new Intent(LauncherSettingsActivity.this, AppStoreActivity.class);
                            i.putExtra(AppStoreActivity.EXTRA_OTA_URL, apk);
                            i.putExtra(AppStoreActivity.EXTRA_OTA_SHA, sha);
                            i.putExtra(AppStoreActivity.EXTRA_OTA_VERSION, vn);
                            i.putExtra(AppStoreActivity.EXTRA_OTA_CODE, vc);
                            startActivity(i);
                        }
                    });
                } catch (final Throwable t) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            Ui.toastLong(LauncherSettingsActivity.this, "Update check failed: " + OnlineResourceManager.msg(t));
                        }
                    });
                }
            }
        }).start();
    }
}
