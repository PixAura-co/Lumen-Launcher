package com.lumen.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.Locale;

/**
 * The launcher. Two looks share one code path: Stock KitKat (Holo, #000 background, translucent bars,
 * 4x5 grid, translucent All Apps with fast-scroll index) and Lumen iOS Minimal (squircle icons, floating
 * glass dock pill, clock header). Switching rebuilds the views in place, so there is no restart.
 */
public class MainActivity extends Activity {

    static final String EXTRA_TOGGLE_CLARITY = "toggle_clarity";

    private int cols = 4;
    private int rows = 5;
    private int perPage = 20;
    private String builtSig = "";
    private ScrollView drawerScroll;
    private LinearLayout drawerList;
    private LinearLayout drawerStrip;
    private final java.util.TreeMap<Character, View> letterViews = new java.util.TreeMap<Character, View>();
    private static final int REQ_VPN = 71;
    private static final int WHERE_HOME = 0;
    private static final int WHERE_DOCK = 1;
    private static final int WHERE_DRAWER = 2;
    private static final String LETTERS = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean ios;
    private int uiMode;
    private IconLoader icons;

    private final List<HomeStore.Entry> apps = new ArrayList<HomeStore.Entry>();
    private List<HomeStore.Entry> homeItems = new ArrayList<HomeStore.Entry>();
    private List<HomeStore.Entry> dockItems = new ArrayList<HomeStore.Entry>();
    private List<HomeStore.Entry> drawerShown = new ArrayList<HomeStore.Entry>();
    private String drawerFilter = "";

    private FrameLayout root;
    private SwipeLinear home;
    private PagerLayout homePager;
    private DotsView homeDots;
    private LinearLayout dockBar;
    private TextView clockText;
    private TextView dateText;
    private TextView pill;
    private HomeWidgets widgets;
    private FrameLayout drawer;
    private PagerLayout drawerPager;
    private DotsView drawerDots;
    private TextView bubble;
    private ClarityView clarity;
    private boolean drawerOpen;

    private BroadcastReceiver pkgReceiver;
    private BroadcastReceiver tickReceiver;
    private final Runnable reloadApps = new Runnable() {
        @Override public void run() {
            loadAppsAsync();
        }
    };

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        if (Cfg.bool(this, Cfg.STATUS_BAR, false)) {
            // Lumen draws its own bar over a hidden system bar, so the wallpaper shows through it.
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
        Ui.refresh(this);
        if (!Cfg.bool(this, "wp_default_v1", false)) {
            Cfg.putBool(this, "wp_default_v1", true);
            final android.content.Context ac = getApplicationContext();
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        android.app.WallpaperManager wm = android.app.WallpaperManager.getInstance(ac);
                        Point sz = Insets.screen(ac);
                        wm.setBitmap(Wallpapers.render(ac, 0, Math.max(wm.getDesiredMinimumWidth(), sz.x), Math.max(wm.getDesiredMinimumHeight(), sz.y)));
                        Blur.invalidate();
                    } catch (Throwable ignored) {
                        // keep the current wallpaper
                    }
                }
            }).start();
        }
        loadGrid();
        builtSig = layoutSig();
        uiMode = Cfg.mode(this);
        ios = uiMode == 1;
        icons = new IconLoader(this, ios);
        root = new FrameLayout(this);
        setContentView(root);
        seedDefaults();
        reloadStores();
        buildAll();
        loadAppsAsync();

        pkgReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                handler.removeCallbacks(reloadApps);
                handler.postDelayed(reloadApps, 600);
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);
        handleIntent(getIntent());
        pinch = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            private float startSpan;

            @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                startSpan = d.getCurrentSpan();
                return true;
            }

            @Override public boolean onScale(ScaleGestureDetector d) {
                if (!pinchFired && !drawerOpen && startSpan > 0 && d.getCurrentSpan() > startSpan * 1.6f) {
                    pinchFired = true;
                    startActivity(new Intent(MainActivity.this, HiddenAppsActivity.class));
                }
                return true;
            }
        });
        if (!Cfg.bool(this, Cfg.WIZARD_DONE, false)) {
            startActivity(new Intent(this, SetupWizardActivity.class));
        }
    }

    private void loadGrid() {
        cols = Math.max(3, Math.min(6, Cfg.sp(this).getInt(Cfg.GRID_COLS, 4)));
        rows = Math.max(4, Math.min(7, Cfg.sp(this).getInt(Cfg.GRID_ROWS, 5)));
        if (ios) {
            // keep every label readable: only as many rows as really fit between the widgets and the dock
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            float dens = dm.density;
            float availDp = (dm.heightPixels - Insets.statusBar(this) - Insets.navBar(this)) / dens - 100 - 36 - 16;
            if (Cfg.bool(this, "widgets_on", true)) {
                availDp -= Cfg.sp(this).getInt("widget_h", 138) + 30;
            } else {
                availDp -= 20;
            }
            float cellMin = 56f * Cfg.sp(this).getInt(Cfg.ICON_SCALE, 100) / 100f + 34f;
            int fit = (int) Math.floor(availDp / cellMin);
            rows = Math.max(2, Math.min(rows, fit));
        }
        perPage = cols * rows;
    }

    /** Everything that changes how the launcher is built; a change makes onResume rebuild the screen. */
    private String layoutSig() {
        android.content.SharedPreferences sp = Cfg.sp(this);
        Ui.refresh(this);
        return sp.getInt("widget_h", 138) + "," + sp.getBoolean("widgets_on", true) + "," + sp.getInt(Cfg.GRID_COLS, 4) + "," + sp.getInt(Cfg.GRID_ROWS, 5) + "," + sp.getInt(Cfg.DRAWER_STYLE, 0) + ","
                + sp.getBoolean(Cfg.ALPHA_INDEX, true) + "," + sp.getInt(Cfg.ICON_SCALE, 100) + ","
                + sp.getBoolean(Cfg.SHOW_LABELS, true) + "," + sp.getBoolean(Cfg.UNIFIED_ICONS, true) + ","
                + Ui.light;
    }

    private ScaleGestureDetector pinch;
    private boolean pinchFired;

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (pinch != null) {
            pinch.onTouchEvent(ev);
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                pinchFired = false;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onStart() {
        super.onStart();
        tickReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                updateHeader();
                if (clarity != null) {
                    clarity.refresh();
                }
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(tickReceiver, f);
        updateHeader();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (tickReceiver != null) {
            try {
                unregisterReceiver(tickReceiver);
            } catch (IllegalArgumentException ignored) {
                // already gone
            }
            tickReceiver = null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(badgePoll);
        SystemUiOverlayService.home(false);
    }

    @Override
    protected void onResume() {
        handler.removeCallbacks(badgePoll);
        handler.postDelayed(badgePoll, 600);
        if (appsDirty && apps != null) {
            appsDirty = false;
            loadAppsAsync();
        }
        try {
            final android.content.SharedPreferences cp = getSharedPreferences("crash", MODE_PRIVATE);
            String tr = cp.getString("trace", null);
            if (tr != null) {
                cp.edit().remove("trace").commit();
                android.widget.ScrollView sv = new android.widget.ScrollView(this);
                TextView tv = Ui.text(this, tr, 10, Ui.FG);
                tv.setPadding(dp(16), dp(8), dp(16), dp(8));
                sv.addView(tv);
                new IosDialog.Builder(this).setTitle("Lumen crashed last time").setView(sv).setPositiveButton("OK", null).show();
            }
        } catch (Throwable ignored) {
            // diagnostics only
        }
        super.onResume();
        SystemUiOverlayService.home(true);
        Blur.invalidate();
        if (!layoutSig().equals(builtSig)) {
            recreate();
            return;
        }
        NightShield.evaluate(this);
        Overlays.evaluate(this);
        // Home-button lock enforcement: while locked, any return to the launcher snaps back to the lock screen.
        if (LockState.shouldEnforce(this)) {
            LockState.show(this);
            return;
        }
        if (Cfg.mode(this) != uiMode) {
            switchMode(Cfg.mode(this));
        }
        reloadStores();
        populateHome();
        populateDock();
        boolean clarityOn = ClarityController.isOn(this);
        if (clarityOn != (clarity.getVisibility() == View.VISIBLE)) {
            showClarity(clarityOn);
        }
        if (clarityOn) {
            ClarityController.applyWindow(this, true);
            if (Cfg.bool(this, Cfg.FW_ENABLED, false)) {
                ClarityFirewallVpnService.resume(this);
            }
            clarity.refresh();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.hasCategory(Intent.CATEGORY_HOME)) {
            LumenApp.finishChildren();
            loadAppsAsync();
        }
        if (!handleIntent(intent) && Intent.ACTION_MAIN.equals(intent.getAction())) {
            if (drawerOpen) {
                closeDrawer(true);
            } else if (homePager != null) {
                homePager.goTo(0, true);
            }
        }
    }

    private boolean handleIntent(Intent intent) {
        if (intent != null && intent.getBooleanExtra(EXTRA_TOGGLE_CLARITY, false)) {
            intent.removeExtra(EXTRA_TOGGLE_CLARITY);
            toggleClarity();
            return true;
        }
        return false;
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (pkgReceiver != null) {
            try {
                unregisterReceiver(pkgReceiver);
            } catch (IllegalArgumentException ignored) {
                // already gone
            }
        }
        icons.shutdown();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (drawerOpen) {
            closeDrawer(true);
        } else if (homePager != null && homePager.getPage() != 0 && !ClarityController.isOn(this)) {
            homePager.goTo(0, true);
        }
        // A launcher never exits on Back.
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU && !ClarityController.isOn(this)) {
            homeMenu();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_VPN && result == RESULT_OK && ClarityController.isOn(this)) {
            ClarityFirewallVpnService.start(this);
        }
    }

    // ------------------------------------------------------------------ data

    private void reloadStores() {
        homeItems = HomeStore.load(this, Cfg.HOME_ITEMS);
        dockItems = HomeStore.load(this, Cfg.DOCK_ITEMS);
    }

    private HomeStore.Entry probe(Intent i) {
        return Sys.resolve(this, i);
    }

    private void seedDefaults() {
        if (Cfg.bool(this, Cfg.SEEDED, false)) {
            return;
        }
        List<HomeStore.Entry> dock = new ArrayList<HomeStore.Entry>();
        Intent[] dockProbes = {
                new Intent(Intent.ACTION_DIAL),
                Sys.category(Intent.CATEGORY_APP_MESSAGING),
                Sys.category(Intent.CATEGORY_APP_BROWSER),
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)};
        for (Intent p : dockProbes) {
            HomeStore.Entry e = probe(p);
            if (e != null) {
                dock.add(e);
            }
        }
        List<HomeStore.Entry> home = new ArrayList<HomeStore.Entry>();
        Intent[] homeProbes = {
                new Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI),
                Sys.category(Intent.CATEGORY_APP_GALLERY),
                new Intent(AlarmClock.ACTION_SHOW_ALARMS),
                Sys.category(Intent.CATEGORY_APP_CALENDAR),
                Sys.category(Intent.CATEGORY_APP_EMAIL),
                Sys.category(Intent.CATEGORY_APP_MUSIC),
                Sys.category(Intent.CATEGORY_APP_CALCULATOR),
                new Intent(Settings.ACTION_SETTINGS)};
        for (Intent p : homeProbes) {
            HomeStore.Entry e = probe(p);
            if (e != null && !contains(dock, e) && !contains(home, e)) {
                home.add(e);
            }
        }
        home.add(new HomeStore.Entry("Lumen Store",
                HomeStore.launcherIntent(new ComponentName(this, AppStoreActivity.class))));
        home.add(new HomeStore.Entry("Lumen Settings",
                HomeStore.launcherIntent(new ComponentName(this, LauncherSettingsActivity.class))));
        HomeStore.save(this, Cfg.DOCK_ITEMS, dock);
        HomeStore.save(this, Cfg.HOME_ITEMS, home);
        Cfg.putBool(this, Cfg.SEEDED, true);
    }

    private static boolean contains(List<HomeStore.Entry> l, HomeStore.Entry e) {
        for (HomeStore.Entry x : l) {
            if (x.key().equals(e.key())) {
                return true;
            }
        }
        return false;
    }

    static volatile boolean appsDirty;

    private void loadAppsAsync() {
        final PackageManager pm = getPackageManager();
        new Thread(new Runnable() {
            @Override public void run() {
                Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> l = pm.queryIntentActivities(main, 0);
                final List<HomeStore.Entry> out = new ArrayList<HomeStore.Entry>();
                Set<String> hiddenPk = new java.util.HashSet<String>(Cfg.set(MainActivity.this, Cfg.HIDDEN_APPS));
                hiddenPk.addAll(AppRouting.hiddenPackages(MainActivity.this));
                hiddenPk.addAll(Cfg.set(MainActivity.this, Cfg.REMOVED_APPS));
                for (ResolveInfo ri : l) {
                    if (hiddenPk.contains(ri.activityInfo.packageName)) {
                        continue;
                    }
                    CharSequence label = ri.loadLabel(pm);
                    out.add(new HomeStore.Entry(label == null ? ri.activityInfo.packageName : label.toString(),
                            HomeStore.launcherIntent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name))));
                }
                Collections.sort(out, new Comparator<HomeStore.Entry>() {
                    @Override public int compare(HomeStore.Entry a, HomeStore.Entry b) {
                        char ba = bucket(a.label);
                        char bb = bucket(b.label);
                        if (ba != bb) {
                            return ba - bb;
                        }
                        return a.label.compareToIgnoreCase(b.label);
                    }
                });
                handler.post(new Runnable() {
                    @Override public void run() {
                        apps.clear();
                        apps.addAll(out);
                        pruneMissing();
                        rebuildDrawer();
                        populateHome();
                        populateDock();
                    }
                });
            }
        }, "lumen-apps").start();
    }

    private static char bucket(String label) {
        if (label == null || label.length() == 0) {
            return '#';
        }
        char c = Character.toUpperCase(label.charAt(0));
        return c >= 'A' && c <= 'Z' ? c : '#';
    }

    /** Drops home/dock entries whose app has been uninstalled. */
    private void pruneMissing() {
        PackageManager pm = getPackageManager();
        boolean changed = false;
        Set<String> gone = new java.util.HashSet<String>(Cfg.set(this, Cfg.HIDDEN_APPS));
        gone.addAll(Cfg.set(this, Cfg.REMOVED_APPS));
        gone.addAll(AppRouting.hiddenPackages(this));
        for (List<HomeStore.Entry> l : java.util.Arrays.asList(homeItems, dockItems)) {
            for (int i = l.size() - 1; i >= 0; i--) {
                ComponentName cn = l.get(i).component();
                if (cn == null) {
                    continue;
                }
                try {
                    pm.getActivityInfo(cn, 0);
                    if (gone.contains(cn.getPackageName())) {
                        l.remove(i);
                        changed = true;
                    }
                } catch (PackageManager.NameNotFoundException e) {
                    l.remove(i);
                    changed = true;
                }
            }
        }
        if (changed) {
            HomeStore.save(this, Cfg.HOME_ITEMS, homeItems);
            HomeStore.save(this, Cfg.DOCK_ITEMS, dockItems);
        }
    }

    // ------------------------------------------------------------------ building the views

    private void switchMode(int newMode) {
        uiMode = newMode;
        ios = newMode == 1;
        Cfg.setMode(this, newMode);
        icons.shutdown();
        icons = new IconLoader(this, ios);
        buildAll();
        populateHome();
        populateDock();
        rebuildDrawer();
    }

    private void buildAll() {
        root.removeAllViews();
        drawerOpen = false;
        boolean wallpaper = ios || Cfg.bool(this, Cfg.SHOW_WALLPAPER, false);
        root.setBackgroundColor(wallpaper ? (ios ? 0x26000000 : 0x66000000) : 0xFF000000);
        buildHome();
        buildDrawer();
        buildClarity();
        updateHeader();
    }

    private int dp(float v) {
        return Cfg.dp(this, v);
    }

    private void buildHome() {
        home = new SwipeLinear(this);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setPadding(0, Insets.statusBar(this), 0, Insets.navBar(this));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(18), dp(10), dp(18), 0);
        if (ios) {
            clockText = null;
            dateText = null;
            top.setPadding(dp(16), dp(8), dp(16), dp(6));
            widgets = new HomeWidgets(this);
            if (Cfg.bool(this, "widgets_on", true)) {
                LinearLayout wrap = new LinearLayout(this);
                wrap.setOrientation(LinearLayout.VERTICAL);
                final LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(Cfg.sp(this).getInt("widget_h", 138)));
                wrap.addView(widgets, wl);
                widgets.setOnLongClickListener(v -> {
                    widgetSizeMenu();
                    return true;
                });
                top.addView(wrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                widgets = null;
            }
        } else {
            clockText = null;
            dateText = null;
            top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        pill = Ui.text(this, "CLARITY", 11, 0xFFFFFFFF);
        pill.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable pg = new GradientDrawable();
        pg.setCornerRadius(dp(16));
        pg.setColor(ios ? 0x33FFFFFF : 0x22FFFFFF);
        pg.setStroke(1, 0x55FFFFFF);
        pill.setBackground(pg);
        pill.setOnClickListener(v -> toggleClarity());
        if (ios) {
            pill.setVisibility(View.GONE);
        }
        top.addView(pill);
        home.addView(top);

        homePager = new PagerLayout(this, ios);
        home.addView(homePager, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        homeDots = new DotsView(this);
        homeDots.setAccent(Cfg.accent(this));
        home.addView(homeDots, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(16)));
        homePager.setListener((page, count) -> homeDots.set(count, page));
        if (ios) {
            LinearLayout sp = new LinearLayout(this);
            sp.setGravity(Gravity.CENTER);
            LinearLayout pillRow = new LinearLayout(this);
            pillRow.setGravity(Gravity.CENTER);
            pillRow.setBackground(new GlassDrawable(this, pillRow, dp(15), 0x55000000));
            Sf.SymView mag = new Sf.SymView(this, "magnifyingglass", 0xFFFFFFFF);
            int ss = Cfg.sp(this).getInt("search_size", 4);
            pillRow.addView(mag, new LinearLayout.LayoutParams(dp(13 + ss), dp(13 + ss)));
            TextView st = Ui.text(this, "Search", 13 + ss / 2, 0xFFFFFFFF);
            st.setPadding(dp(5), 0, 0, 0);
            pillRow.addView(st);
            pillRow.setOnClickListener(v -> startActivity(new Intent(MainActivity.this, LumiActivity.class)));
            sp.addView(pillRow, new LinearLayout.LayoutParams(dp(96 + ss * 4), dp(30 + ss)));
            home.addView(sp, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36 + ss)));
        }

        dockBar = new LinearLayout(this);
        dockBar.setOrientation(LinearLayout.HORIZONTAL);
        dockBar.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ios ? 84 : 76));
        if (ios) {
            dockBar.setBackground(new GlassDrawable(this, dockBar, dp(30), 0x30FFFFFF));
            dlp.setMargins(dp(14), dp(4), dp(14), dp(12));
        } else {
            dockBar.setBackgroundColor(0x33000000);
        }
        home.addView(dockBar, dlp);

        home.setOnSwipeUp(() -> {
            if (!drawerOpen && !ClarityController.isOn(MainActivity.this)) {
                openDrawer();
            }
        });
        root.addView(home, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void buildDrawer() {
        drawer = new FrameLayout(this);
        if (ios) {
            drawer.setBackgroundColor(Ui.light ? 0xFAF2F2F7 : 0xFA000000);
        } else {
            drawer.setBackgroundColor(0xFA000000);
        }
        drawer.setVisibility(View.GONE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Insets.statusBar(this), 0, Insets.navBar(this));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(12), dp(18), dp(4));
        if (ios) {
            EditText search = new EditText(this);
            search.setHint("Search apps");
            search.setHintTextColor(Ui.light ? 0x99000000 : 0x99FFFFFF);
            search.setTextColor(Ui.FG);
            search.setSingleLine(true);
            search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            GradientDrawable sg = new GradientDrawable();
            sg.setCornerRadius(dp(14));
            sg.setColor(Ui.light ? 0x1F000000 : 0x33FFFFFF);
            search.setBackground(sg);
            search.setPadding(dp(14), dp(8), dp(14), dp(8));
            search.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {
                }

                @Override public void onTextChanged(CharSequence s, int a, int c, int d) {
                    drawerFilter = s.toString().toLowerCase(Locale.getDefault()).trim();
                    if ("#vault".equals(drawerFilter)) {
                        drawerFilter = "";
                        search.post(() -> search.setText(""));
                        startActivity(new Intent(MainActivity.this, HiddenAppsActivity.class));
                        return;
                    }
                    rebuildDrawer();
                }

                @Override public void afterTextChanged(Editable s) {
                }
            });
            header.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            TextView t = Ui.text(this, "APPS", 14, Cfg.accent(this));
            t.setTypeface(Typeface.DEFAULT_BOLD);
            header.addView(t);
        }
        col.addView(header);

        drawerPager = new PagerLayout(this, ios);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        plp.rightMargin = dp(20);
        boolean alphaOn = Cfg.bool(this, Cfg.ALPHA_INDEX, true);
        plp.rightMargin = alphaOn ? dp(20) : 0;
        col.addView(drawerPager, plp);
        drawerScroll = new ScrollView(this);
        drawerScroll.setVerticalScrollBarEnabled(false);
        drawerScroll.setVisibility(View.GONE);
        drawerList = new LinearLayout(this);
        drawerList.setOrientation(LinearLayout.VERTICAL);
        drawerList.setPadding(dp(6), 0, dp(alphaOn ? 24 : 6), dp(24));
        drawerScroll.addView(drawerList);
        LinearLayout.LayoutParams slp0 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        col.addView(drawerScroll, slp0);
        drawerDots = new DotsView(this);
        drawerDots.setAccent(Cfg.accent(this));
        col.addView(drawerDots, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24)));
        drawerPager.setListener((page, count) -> drawerDots.set(count, page));
        drawer.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Fast-scroll index.
        final LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < LETTERS.length(); i++) {
            TextView t = Ui.text(this, String.valueOf(LETTERS.charAt(i)), 9, Ui.light ? Ui.SUB : 0xCCFFFFFF);
            t.setGravity(Gravity.CENTER);
            strip.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(22), ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END);
        slp.topMargin = dp(84);
        slp.bottomMargin = dp(40);
        drawer.addView(strip, slp);
        drawerStrip = strip;
        strip.setVisibility(alphaOn ? View.VISIBLE : View.GONE);

        bubble = Ui.text(this, "", 44, 0xFFFFFFFF);
        bubble.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(0xCC000000);
        bubble.setBackground(bg);
        bubble.setVisibility(View.GONE);
        drawer.addView(bubble, new FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER));

        strip.setOnTouchListener((v, ev) -> {
            int a = ev.getAction() & MotionEvent.ACTION_MASK;
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                bubble.setVisibility(View.GONE);
                return true;
            }
            int n = LETTERS.length();
            int idx = (int) (ev.getY() / Math.max(1, v.getHeight()) * n);
            idx = Math.max(0, Math.min(n - 1, idx));
            char ch = LETTERS.charAt(idx);
            bubble.setText(String.valueOf(ch));
            bubble.setVisibility(View.VISIBLE);
            jumpToLetter(ch);
            return true;
        });
        root.addView(drawer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void buildClarity() {
        clarity = new ClarityView(this, new ClarityView.Host() {
            @Override public void exitClarity() {
                ClarityController.exit(MainActivity.this);
                showClarity(false);
            }

            @Override public void openSettings() {
                startActivity(new Intent(MainActivity.this, ClaritySettingsActivity.class));
            }

            @Override public void launch(Intent i, boolean needsNet) {
                // KitKat cannot exclude single apps from a VPN, so open the network while the app is in use;
                // onResume closes it again as soon as the user comes back to the launcher.
                if (needsNet && Build.VERSION.SDK_INT < 21) {
                    ClarityFirewallVpnService.pause(MainActivity.this);
                }
                ClarityView.safeLaunch(MainActivity.this, i);
            }
        });
        clarity.setVisibility(ClarityController.isOn(this) ? View.VISIBLE : View.GONE);
        root.addView(clarity, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ------------------------------------------------------------------ populate

    private final List<TextView> badgeViews = new ArrayList<TextView>();
    private final Runnable badgePoll = new Runnable() {
        @Override public void run() {
            refreshBadges();
            handler.postDelayed(this, 2500);
        }
    };

    /** The pkg a badge counts for, or null when the app can't have one. */
    private String badgePkg(HomeStore.Entry e) {
        android.content.ComponentName cn = e.component();
        if (cn == null) {
            return null;
        }
        if (cn.getPackageName().equals(getPackageName())) {
            return cn.getClassName().endsWith("LumenMessagesActivity") && !cn.getClassName().endsWith("CloudRoomActivity") ? getPackageName() : null;
        }
        return cn.getPackageName();
    }

    private TextView badgeFor(HomeStore.Entry e) {
        String pk = badgePkg(e);
        if (pk == null) {
            return null;
        }
        TextView t = Ui.text(this, "", 12, 0xFFFFFFFF);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(20));
        t.setPadding(dp(5), 0, dp(5), 0);
        t.setBackground(Ui.rounded(0xFFFF3B30, dp(10)));
        t.setTag(pk);
        t.setVisibility(View.GONE);
        badgeViews.add(t);
        setBadge(t);
        return t;
    }

    private void setBadge(TextView t) {
        int n = 0;
        try {
            n = LumenNotificationListener.countFor((String) t.getTag());
        } catch (Throwable ignored) {
            n = 0;
        }
        if (n <= 0) {
            t.setVisibility(View.GONE);
        } else {
            t.setText(n > 99 ? "99+" : String.valueOf(n));
            t.setVisibility(View.VISIBLE);
        }
    }

    private void refreshBadges() {
        for (int i = badgeViews.size() - 1; i >= 0; i--) {
            TextView t = badgeViews.get(i);
            if (!t.isAttachedToWindow()) {
                if (badgeViews.size() > 400) {
                    badgeViews.remove(i);
                }
                continue;
            }
            setBadge(t);
        }
    }

    private View makeCell(final HomeStore.Entry e, final int where) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setBackground(Ui.pressed(0x00000000, 0x22FFFFFF));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout iconBox = new FrameLayout(this);
        iconBox.addView(iv, new FrameLayout.LayoutParams(icons.sizePx(), icons.sizePx()));
        TextView bd = badgeFor(e);
        if (bd != null) {
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(20), Gravity.TOP | Gravity.END);
            bl.setMargins(0, -dp(4), -dp(6), 0);
            iconBox.setClipChildren(false);
            iconBox.addView(bd, bl);
        }
        cell.setClipChildren(false);
        cell.addView(iconBox, new LinearLayout.LayoutParams(icons.sizePx(), icons.sizePx()));
        if (where != WHERE_DOCK && Cfg.bool(this, Cfg.SHOW_LABELS, true)) {
            TextView t = Ui.text(this, e.label, ios ? 11 : 12, where == WHERE_DRAWER && ios ? Ui.FG : 0xFFFFFFFF);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(2), dp(5), dp(2), 0);
            if (!(where == WHERE_DRAWER && ios && Ui.light)) {
                t.setShadowLayer(3, 0, 1, 0xCC000000);
            }
            cell.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        icons.load(iv, e.component());
        cell.setOnClickListener(v -> launch(e.intent));
        if (where == WHERE_DRAWER) {
            cell.setOnLongClickListener(v -> {
                itemMenu(e, where);
                return true;
            });
        } else {
            cell.setOnTouchListener((v, ev) -> {
                lastRawX = ev.getRawX();
                lastRawY = ev.getRawY();
                return dragMove(v, ev);
            });
            cell.setOnLongClickListener(v -> {
                startDrag(v, e, where);
                return true;
            });
        }
        return cell;
    }

    // ------------------------------------------------------------------ drag and drop

    private float lastRawX, lastRawY, dragStartX, dragStartY;
    private ImageView ghost;
    private View dragCell;
    private HomeStore.Entry dragEntry;
    private int dragWhere;
    private final Runnable pageFlip = new Runnable() {
        @Override public void run() {
            if (ghost == null || homePager == null) {
                return;
            }
            int sw = Insets.screen(MainActivity.this).x;
            int pages = Math.max(1, (homeItems.size() + perPage - 1) / perPage);
            int pg = homePager.getPage();
            if (lastRawX < dp(28) && pg > 0) {
                homePager.goTo(pg - 1, true);
            } else if (lastRawX > sw - dp(28) && pg < pages - 1) {
                homePager.goTo(pg + 1, true);
            }
            handler.postDelayed(this, 700);
        }
    };

    private void startDrag(View cell, HomeStore.Entry e, int where) {
        dragCell = cell;
        dragEntry = e;
        dragWhere = where;
        dragStartX = lastRawX;
        dragStartY = lastRawY;
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(Math.max(1, cell.getWidth()), Math.max(1, cell.getHeight()),
                android.graphics.Bitmap.Config.ARGB_8888);
        cell.draw(new android.graphics.Canvas(bm));
        ghost = new ImageView(this);
        ghost.setImageBitmap(bm);
        ghost.setScaleX(1.15f);
        ghost.setScaleY(1.15f);
        ghost.setAlpha(0.92f);
        root.addView(ghost, new FrameLayout.LayoutParams(bm.getWidth(), bm.getHeight()));
        cell.setAlpha(0.25f);
        for (android.view.ViewParent p = cell.getParent(); p != null; p = p.getParent()) {
            p.requestDisallowInterceptTouchEvent(true);
        }
        cell.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        moveGhost();
        handler.postDelayed(pageFlip, 700);
    }

    private void moveGhost() {
        if (ghost == null) {
            return;
        }
        int[] o = new int[2];
        root.getLocationOnScreen(o);
        ghost.setTranslationX(lastRawX - o[0] - ghost.getWidth() / 2f);
        ghost.setTranslationY(lastRawY - o[1] - ghost.getHeight() / 2f);
    }

    private boolean dragMove(View v, MotionEvent ev) {
        if (ghost == null || v != dragCell) {
            return false;
        }
        int a = ev.getAction();
        if (a == MotionEvent.ACTION_MOVE) {
            moveGhost();
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            handler.removeCallbacks(pageFlip);
            root.removeView(ghost);
            ghost = null;
            dragCell.setAlpha(1f);
            boolean moved = Math.abs(lastRawX - dragStartX) > dp(14) || Math.abs(lastRawY - dragStartY) > dp(14);
            if (a == MotionEvent.ACTION_UP && moved) {
                dropEntry();
            } else if (a == MotionEvent.ACTION_UP) {
                itemMenu(dragEntry, dragWhere);
            }
            return true;
        }
        return true;
    }

    private void dropEntry() {
        List<HomeStore.Entry> from = dragWhere == WHERE_DOCK ? dockItems : homeItems;
        int[] dl = new int[2];
        dockBar.getLocationOnScreen(dl);
        boolean inDock = lastRawY >= dl[1] - dp(6) && lastRawY <= dl[1] + dockBar.getHeight() + dp(6);
        int idx;
        List<HomeStore.Entry> to;
        if (inDock) {
            to = dockItems;
            int n = Math.max(1, Math.min(4, dockItems.size() + (from == dockItems ? 0 : 1)));
            idx = Math.max(0, Math.min(n - 1, (int) ((lastRawX - dl[0]) / Math.max(1f, dockBar.getWidth() / (float) n))));
        } else {
            to = homeItems;
            int[] pl = new int[2];
            homePager.getLocationOnScreen(pl);
            float cw = (homePager.getWidth() - dp(12)) / (float) cols;
            float ch = (homePager.getHeight() - dp(12)) / (float) rows;
            int col = Math.max(0, Math.min(cols - 1, (int) ((lastRawX - pl[0] - dp(6)) / cw)));
            int row = Math.max(0, Math.min(rows - 1, (int) ((lastRawY - pl[1] - dp(8)) / ch)));
            idx = homePager.getPage() * perPage + row * cols + col;
        }
        from.remove(dragEntry);
        idx = Math.max(0, Math.min(idx, to.size()));
        to.add(idx, dragEntry);
        while (dockItems.size() > 4) {
            homeItems.add(dockItems.remove(dockItems.size() - 1));
        }
        HomeStore.save(this, Cfg.HOME_ITEMS, homeItems);
        HomeStore.save(this, Cfg.DOCK_ITEMS, dockItems);
        populateHome();
        populateDock();
    }

    private GridPage newPage(int where) {
        GridPage p = new GridPage(this, cols, rows);
        p.setPadding(dp(6), dp(8), dp(6), dp(4));
        if (where == WHERE_HOME) {
            p.setOnLongClickListener(v -> {
                homeMenu();
                return true;
            });
        }
        return p;
    }

    private void populateHome() {
        if (homePager == null) {
            return;
        }
        int keep = homePager.getPage();
        List<View> pages = new ArrayList<View>();
        int n = Math.max(1, (homeItems.size() + perPage - 1) / perPage);
        for (int p = 0; p < n; p++) {
            GridPage page = newPage(WHERE_HOME);
            for (int i = p * perPage; i < Math.min(homeItems.size(), (p + 1) * perPage); i++) {
                page.addView(makeCell(homeItems.get(i), WHERE_HOME));
            }
            pages.add(page);
        }
        homePager.setPages(pages, Math.min(keep, n - 1));
    }

    private void populateDock() {
        if (dockBar == null) {
            return;
        }
        dockBar.removeAllViews();
        List<View> views = new ArrayList<View>();
        for (int i = 0; i < Math.min(4, dockItems.size()); i++) {
            views.add(makeCell(dockItems.get(i), WHERE_DOCK));
        }
        if (!ios) {
            View appsBtn = new AppsGlyph(this);
            appsBtn.setOnClickListener(v -> openDrawer());
            views.add(Math.min(2, views.size()), appsBtn);
        }
        for (View v : views) {
            dockBar.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
    }

    private void rebuildDrawer() {
        if (drawerPager == null) {
            return;
        }
        drawerShown = new ArrayList<HomeStore.Entry>();
        for (HomeStore.Entry e : apps) {
            if (drawerFilter.length() == 0 || e.label.toLowerCase(Locale.getDefault()).contains(drawerFilter)) {
                drawerShown.add(e);
            }
        }
        int style = Cfg.sp(this).getInt(Cfg.DRAWER_STYLE, 0);
        boolean paged = style == 0;
        drawerPager.setVisibility(paged ? View.VISIBLE : View.GONE);
        drawerDots.setVisibility(paged ? View.VISIBLE : View.GONE);
        drawerScroll.setVisibility(paged ? View.GONE : View.VISIBLE);
        if (!paged) {
            buildVerticalDrawer(style);
            return;
        }
        List<View> pages = new ArrayList<View>();
        int n = Math.max(1, (drawerShown.size() + perPage - 1) / perPage);
        for (int p = 0; p < n; p++) {
            GridPage page = newPage(WHERE_DRAWER);
            for (int i = p * perPage; i < Math.min(drawerShown.size(), (p + 1) * perPage); i++) {
                page.addView(makeCell(drawerShown.get(i), WHERE_DRAWER));
            }
            pages.add(page);
        }
        drawerPager.setPages(pages, 0);
    }

    /** Vertical drawer: style 1 is a scrolling grid, style 2 a list; both with A to Z section headers. */
    private void buildVerticalDrawer(int style) {
        drawerList.removeAllViews();
        letterViews.clear();
        char last = 0;
        LinearLayout rowL = null;
        int inRow = 0;
        for (HomeStore.Entry e : drawerShown) {
            char bk = bucket(e.label);
            if (bk != last) {
                if (style == 1 && rowL != null) {
                    padRow(rowL, inRow);
                }
                rowL = null;
                inRow = 0;
                last = bk;
                TextView h = Ui.text(this, String.valueOf(bk), 15, Ui.light ? Ui.SUB : 0xCCFFFFFF);
                h.setTypeface(null, Typeface.BOLD);
                h.setPadding(dp(14), dp(14), 0, dp(6));
                drawerList.addView(h);
                letterViews.put(bk, h);
            }
            if (style == 1) {
                if (rowL == null || inRow == cols) {
                    rowL = new LinearLayout(this);
                    drawerList.addView(rowL, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)));
                    inRow = 0;
                }
                rowL.addView(makeCell(e, WHERE_DRAWER), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                inRow++;
            } else {
                drawerList.addView(listRow(e));
            }
        }
        if (style == 1 && rowL != null) {
            padRow(rowL, inRow);
        }
    }

    private void padRow(LinearLayout row, int have) {
        for (int i = have; i < cols; i++) {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }
    }

    private View listRow(final HomeStore.Entry e) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(7), dp(14), dp(7));
        r.setBackground(Ui.pressed(0x00000000, Ui.PRESS));
        ImageView iv = new ImageView(this);
        r.addView(iv, new LinearLayout.LayoutParams(icons.sizePx(), icons.sizePx()));
        TextView t = Ui.text(this, e.label, 17, ios ? Ui.FG : 0xFFFFFFFF);
        t.setPadding(dp(14), 0, 0, 0);
        r.addView(t);
        icons.load(iv, e.component());
        r.setOnClickListener(v -> launch(e.intent));
        r.setOnLongClickListener(v -> {
            itemMenu(e, WHERE_DRAWER);
            return true;
        });
        return r;
    }

    private void jumpToLetter(char ch) {
        if (Cfg.sp(this).getInt(Cfg.DRAWER_STYLE, 0) != 0) {
            java.util.Map.Entry<Character, View> en = letterViews.ceilingEntry(ch);
            if (en == null && !letterViews.isEmpty()) {
                en = letterViews.lastEntry();
            }
            if (en != null) {
                drawerScroll.scrollTo(0, en.getValue().getTop());
            }
            return;
        }
        int target = -1;
        for (int i = 0; i < drawerShown.size(); i++) {
            if (bucket(drawerShown.get(i).label) >= ch) {
                target = i;
                break;
            }
        }
        if (target < 0) {
            target = drawerShown.size() - 1;
        }
        if (target >= 0) {
            drawerPager.goTo(target / perPage, false);
        }
    }

    // ------------------------------------------------------------------ drawer open/close

    private void openDrawer() {
        if (drawerOpen) {
            return;
        }
        drawerOpen = true;
        drawerFilter = "";
        rebuildDrawer();
        drawer.setVisibility(View.VISIBLE);
        drawer.setAlpha(0f);
        if (ios) {
            drawer.setTranslationY(dp(48));
            drawer.animate().alpha(1f).translationY(0f).setDuration(240)
                    .setInterpolator(new DecelerateInterpolator(2f)).start();
        } else {
            drawer.setScaleX(1.05f);
            drawer.setScaleY(1.05f);
            drawer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(170).start();
        }
    }

    private void closeDrawer(boolean animate) {
        if (!drawerOpen) {
            return;
        }
        drawerOpen = false;
        if (animate) {
            drawer.animate().alpha(0f).setDuration(140).withEndAction(() -> {
                if (!drawerOpen) {
                    drawer.setVisibility(View.GONE);
                }
            }).start();
        } else {
            drawer.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------------------ actions

    private void launch(final Intent in) {
        ComponentName cn = in.getComponent();
        if (cn != null && Cfg.set(this, Cfg.GAMES).contains(cn.getPackageName())) {
            Ui.toast(this, "Game Mode: freeing memory...");
            DeepPurgeEngine.purgeAsync(this, msg -> handler.post(() -> doLaunch(in)));
            return;
        }
        doLaunch(in);
    }

    private void doLaunch(Intent in) {
        ComponentName tc = in.getComponent();
        if (tc != null && Cfg.bool(this, "replace_settings", true) && "com.android.settings".equals(tc.getPackageName())
                && tc.getClassName().endsWith("Settings") && !tc.getClassName().contains("$")) {
            startActivity(new Intent(this, SystemSettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        if (tc != null && tc.getPackageName().equals(getPackageName())) {
            Intent sys = AppRouting.systemIntent(this, tc.getClassName());
            if (sys != null) {
                in = sys;
            }
        }
        try {
            Intent i = new Intent(in);
            ComponentName own = i.getComponent();
            if (own != null && own.getPackageName().equals(getPackageName())) {
                // Built-in apps share this launcher's task affinity. NEW_TASK + RESET_TASK_IF_NEEDED on a task whose
                // root has clearTaskOnLaunch wipes the activity that was just started, so they open as plain children.
                i.setFlags(0);
                i.setAction(Intent.ACTION_MAIN);
            } else {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            }
            startActivity(i);
            if (drawerOpen) {
                closeDrawer(false);
            }
        } catch (ActivityNotFoundException e) {
            Ui.toast(this, "App not found");
        } catch (SecurityException e) {
            Ui.toast(this, "System locked");
        } catch (Throwable t) {
            Ui.toastLong(this, "Could not open: " + t);
        }
    }

    private void itemMenu(final HomeStore.Entry e, final int where) {
        final List<String> items = new ArrayList<String>();
        if (where == WHERE_DRAWER) {
            items.add("Add to home screen");
        } else {
            items.add("Remove from home");
            items.add("Move earlier");
            items.add("Move later");
        }
        ComponentName gcn = e.component();
        final String gpkg = gcn == null ? null : gcn.getPackageName();
        if (gpkg != null) {
            items.add(Cfg.set(this, Cfg.GAMES).contains(gpkg) ? "Unmark as game" : "Mark as game");
        }
        items.add("App info");
        items.add("Uninstall");
        new IosDialog.Builder(this).setTitle(e.label)
                .setItems(items.toArray(new CharSequence[0]), (d, which) -> {
                    String s = items.get(which);
                    ComponentName cn = e.component();
                    String pkg = cn == null ? null : cn.getPackageName();
                    if ("Add to home screen".equals(s)) {
                        boolean ok = HomeStore.addHome(this, e.label, e.intent);
                        reloadStores();
                        populateHome();
                        Ui.toast(this, ok ? "Added" : "Already on the home screen");
                    } else if ("Remove from home".equals(s)) {
                        List<HomeStore.Entry> l = where == WHERE_DOCK ? dockItems : homeItems;
                        l.remove(indexOf(l, e));
                        saveLists();
                    } else if ("Move earlier".equals(s) || "Move later".equals(s)) {
                        List<HomeStore.Entry> l = where == WHERE_DOCK ? dockItems : homeItems;
                        int i = indexOf(l, e);
                        int j = "Move earlier".equals(s) ? i - 1 : i + 1;
                        if (i >= 0 && j >= 0 && j < l.size()) {
                            Collections.swap(l, i, j);
                            saveLists();
                        }
                    } else if ("Mark as game".equals(s) || "Unmark as game".equals(s)) {
                        Set<String> g = Cfg.set(this, Cfg.GAMES);
                        if ("Mark as game".equals(s)) {
                            g.add(gpkg);
                        } else {
                            g.remove(gpkg);
                        }
                        Cfg.putSet(this, Cfg.GAMES, g);
                        Ui.toast(this, "Game Mode " + ("Mark as game".equals(s) ? "on" : "off") + " for " + e.label);
                    } else if ("App info".equals(s) && pkg != null) {
                        startActivity(new Intent(this, AppInfoActivity.class).putExtra(AppInfoActivity.EXTRA_PKG, pkg));
                    } else if ("Uninstall".equals(s) && pkg != null) {
                        startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    }
                }).show();
    }

    private static int indexOf(List<HomeStore.Entry> l, HomeStore.Entry e) {
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).key().equals(e.key())) {
                return i;
            }
        }
        return -1;
    }

    private void saveLists() {
        HomeStore.save(this, Cfg.HOME_ITEMS, homeItems);
        HomeStore.save(this, Cfg.DOCK_ITEMS, dockItems);
        populateHome();
        populateDock();
    }

    private void homeMenu() {
        final CharSequence[] items = {"Edit Home Screen", "Wallpaper", "Lumen Settings", "More"};
        new IosDialog.Builder(this).setItems(items, (d, which) -> {
            if (which == 0) {
                editHome();
            } else if (which == 1) {
                startActivity(new Intent(this, WallpaperStudioActivity.class));
            } else if (which == 2) {
                startActivity(new Intent(this, LauncherSettingsActivity.class));
            } else {
                moreMenu();
            }
        }).show();
    }

    private void editHome() {
        final boolean on = Cfg.bool(this, "widgets_on", true);
        final CharSequence[] items = {"Auto-arrange like iOS", on ? "Hide widgets" : "Show widgets", "Widget size"};
        new IosDialog.Builder(this).setTitle("Edit Home Screen").setItems(items, (d, which) -> {
            if (which == 0) {
                autoArrange();
            } else if (which == 1) {
                Cfg.putBool(this, "widgets_on", !on);
                recreate();
            } else {
                widgetSizeMenu();
            }
        }).show();
    }

    /** Apple-style widget sizes (long-press the widgets): Small, Medium or Large, never a free-form drag. */
    private void widgetSizeMenu() {
        final int[] hs = {124, 138, 184};
        int cur = Cfg.sp(this).getInt("widget_h", 138);
        int sel = cur <= 124 ? 0 : cur <= 138 ? 1 : 2;
        new IosDialog.Builder(this).setTitle("Widget size")
                .setSingleChoiceItems(new CharSequence[]{"Small", "Medium", "Large"}, sel, (d, which) -> {
                    Cfg.sp(this).edit().putInt("widget_h", hs[which]).putBoolean("widgets_on", true).apply();
                    d.dismiss();
                    recreate();
                }).show();
    }

    private void addHome(List<HomeStore.Entry> l, String label, Class<?> c) {
        l.add(new HomeStore.Entry(label, HomeStore.launcherIntent(new ComponentName(this, c))));
    }

    /** Rebuilds the home screen the way the iOS reference looks: widgets on top, a tidy app grid and a four-app dock. */
    private void autoArrange() {
        List<HomeStore.Entry> dock = new ArrayList<HomeStore.Entry>();
        addHome(dock, "Phone", LumenPhoneActivity.class);
        addHome(dock, "Browser", LumenBrowserActivity.class);
        addHome(dock, "Messages", LumenMessagesActivity.class);
        HomeStore.Entry music = probe(Sys.category(Intent.CATEGORY_APP_MUSIC));
        if (music != null) {
            dock.add(music);
        }
        List<HomeStore.Entry> home = new ArrayList<HomeStore.Entry>();
        Intent[] probes = {Sys.category(Intent.CATEGORY_APP_CALENDAR), Sys.category(Intent.CATEGORY_APP_GALLERY),
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), Sys.category(Intent.CATEGORY_APP_EMAIL)};
        for (Intent p : probes) {
            HomeStore.Entry e = probe(p);
            if (e != null && !contains(dock, e) && !contains(home, e)) {
                home.add(e);
            }
        }
        addHome(home, "Notes", NotesActivity.class);
        addHome(home, "Clock", ClockActivity.class);
        addHome(home, "Calculator", CalculatorActivity.class);
        addHome(home, "Files", FileManagerActivity.class);
        addHome(home, "Lumi", LumiActivity.class);
        addHome(home, "Games", GamesActivity.class);
        addHome(home, "Lumen Store", AppStoreActivity.class);
        addHome(home, "Google", GoogleServicesActivity.class);
        addHome(home, "Settings", SystemSettingsActivity.class);
        HomeStore.save(this, Cfg.DOCK_ITEMS, dock);
        HomeStore.save(this, Cfg.HOME_ITEMS, home);
        Cfg.sp(this).edit().putBoolean("widgets_on", true).putInt("widget_h", 138).apply();
        recreate();
    }

    private void moreMenu() {
        final List<String> items = new ArrayList<String>();
        items.add("Lumi");
        items.add(ClarityController.isOn(this) ? "Exit Clarity Mode" : "Clarity Mode");
        items.add("Switch look");
        items.add("Deep Purge now");
        items.add("Games");
        items.add("Battery and power");
        items.add("Lumen Store");
        items.add("Google and Gmail");
        items.add("Hidden Activity Explorer");
        items.add("Settings");
        new IosDialog.Builder(this).setItems(items.toArray(new CharSequence[0]), (d, which) -> {
            String s = items.get(which);
            if ("Google and Gmail".equals(s)) {
                startActivity(new Intent(this, GoogleServicesActivity.class));
            } else if ("Lumi".equals(s)) {
                startActivity(new Intent(this, LumiActivity.class));
            } else if (s.endsWith("Clarity Mode")) {
                toggleClarity();
            } else if (s.startsWith("Switch to")) {
                new IosDialog.Builder(this).setTitle("Switch look")
                        .setSingleChoiceItems(new CharSequence[]{"Classic Stock", "iOS Minimal", "Android 17"}, uiMode,
                                (dd, w) -> { dd.dismiss(); switchMode(w); }).show();
            } else if ("Deep Purge now".equals(s)) {
                Ui.toast(this, "Deep Purge running...");
                DeepPurgeEngine.purgeAsync(this, msg -> handler.post(() -> Ui.toastLong(MainActivity.this, msg)));
            } else if ("Games".equals(s)) {
                gamesDialog();
            } else if ("Battery and power".equals(s)) {
                startActivity(new Intent(this, BatteryActivity.class));
            } else if ("Lumen Store".equals(s)) {
                startActivity(new Intent(this, AppStoreActivity.class));
            } else if ("Settings".equals(s)) {
                startActivity(new Intent(this, SystemSettingsActivity.class));
            } else {
                startActivity(new Intent(this, HiddenActivityExplorer.class));
            }
        }).show();
    }

    /** Lists the apps marked as games; tapping one launches it with Game Mode (memory purge first). */
    private void gamesDialog() {
        Set<String> g = Cfg.set(this, Cfg.GAMES);
        final List<HomeStore.Entry> games = new ArrayList<HomeStore.Entry>();
        for (HomeStore.Entry e : apps) {
            ComponentName cn = e.component();
            if (cn != null && g.contains(cn.getPackageName())) {
                games.add(e);
            }
        }
        if (games.isEmpty()) {
            new IosDialog.Builder(this).setTitle("Games")
                    .setMessage("Long-press any app and choose Mark as game. Marked games get a memory purge before they start. The Store has a Games tab.")
                    .setPositiveButton("Open Store", (d, w) -> startActivity(new Intent(this, AppStoreActivity.class)))
                    .setNegativeButton("Close", null).show();
            return;
        }
        CharSequence[] names = new CharSequence[games.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = games.get(i).label;
        }
        new IosDialog.Builder(this).setTitle("Games").setItems(names, (d, w) -> launch(games.get(w).intent)).show();
    }

    // ------------------------------------------------------------------ clarity

    private void toggleClarity() {
        if (ClarityController.isOn(this)) {
            ClarityController.exit(this);
            showClarity(false);
            return;
        }
        String skipped = ClarityController.enter(this);
        showClarity(true);
        if (Cfg.bool(this, Cfg.FW_ENABLED, false)) {
            Intent vpn = ClarityFirewallVpnService.consentIntent(this);
            if (vpn != null) {
                startActivityForResult(vpn, REQ_VPN);
            }
        }
        if (skipped.length() > 0) {
            Ui.toastLong(this, "Clarity on. Not applied: " + skipped);
        }
    }

    private void showClarity(boolean on) {
        if (on) {
            closeDrawer(false);
        }
        clarity.setVisibility(on ? View.VISIBLE : View.GONE);
        home.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
        if (on) {
            clarity.refresh();
        }
    }

    // ------------------------------------------------------------------ header

    private void updateHeader() {
        if (pill != null) {
            pill.setText(ClarityController.isOn(this) ? "CLARITY ON" : "CLARITY");
        }
        if (widgets != null) {
            widgets.refresh(this);
        }
        if (clockText == null || dateText == null) {
            return;
        }
        Date now = new Date();
        clockText.setText(new SimpleDateFormat(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm",
                Locale.getDefault()).format(now));
        StringBuilder sb = new StringBuilder(new SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now));
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (level >= 0 && scale > 0) {
                sb.append("  ·  ").append(level * 100 / scale).append("%");
            }
        }
        dateText.setText(sb.toString());
    }

    // ------------------------------------------------------------------ small views

    /** Vertical LinearLayout that reports an upward fling without stealing touches from its children. */
    private static final class SwipeLinear extends LinearLayout {
        private final GestureDetector detector;
        private Runnable swipeUp;
        private Runnable swipeDown;

        void setOnSwipeDown(Runnable r) {
            swipeDown = r;
        }

        SwipeLinear(Context c) {
            super(c);
            detector = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                    if (a != null && b != null && vy > 900 && Math.abs(vy) > Math.abs(vx) * 1.5f
                            && b.getY() - a.getY() > 80 && swipeDown != null) {
                        swipeDown.run();
                    }
                    if (a != null && b != null && vy < -900 && Math.abs(vy) > Math.abs(vx) * 1.5f
                            && a.getY() - b.getY() > 80 && swipeUp != null) {
                        swipeUp.run();
                    }
                    return false;
                }
            });
        }

        void setOnSwipeUp(Runnable r) {
            swipeUp = r;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            detector.onTouchEvent(ev);
            return false;
        }
    }

    /** The classic 3x3 dot "All apps" button in the middle of the KitKat dock. */
    private static final class AppsGlyph extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        AppsGlyph(Context c) {
            super(c);
            setClickable(true);
            setBackground(Ui.pressed(0x00000000, 0x22FFFFFF));
            paint.setColor(0xFFFFFFFF);
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            for (int r = -1; r <= 1; r++) {
                for (int k = -1; k <= 1; k++) {
                    c.drawCircle(cx + k * 9 * d, cy + r * 9 * d, 2.6f * d, paint);
                }
            }
        }
    }
}
