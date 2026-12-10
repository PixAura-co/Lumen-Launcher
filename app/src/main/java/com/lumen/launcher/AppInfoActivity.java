package com.lumen.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Custom app info page: hero, Open / Disable / Uninstall actions, details and permissions. */
public class AppInfoActivity extends Activity {

    static final String EXTRA_PKG = "pkg";

    private LinearLayout body;
    private String pkg;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        pkg = getIntent().getStringExtra(EXTRA_PKG);
        body = Ui.page(this, "");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pkg != null) {
            render();
        }
    }

    private boolean enabled(PackageManager pm) {
        try {
            return pm.getApplicationInfo(pkg, 0).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void render() {
        body.removeAllViews();
        final PackageManager pm = getPackageManager();
        PackageInfo pi;
        try {
            pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS);
        } catch (PackageManager.NameNotFoundException e) {
            Ui.toast(this, "App not installed");
            finish();
            return;
        }
        final ApplicationInfo ai = pi.applicationInfo;
        final boolean isEnabled = ai.enabled;
        final boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;

        // hero
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 8), Cfg.dp(this, 20), Cfg.dp(this, 14));
        ImageView icon = new ImageView(this);
        Intent launch = pm.getLaunchIntentForPackage(pkg);
        IconLoader il = new IconLoader(this, true);
        if (pkg.equals(getPackageName())) {
            icon.setImageResource(R.mipmap.ic_launcher);
        } else if (launch != null && launch.getComponent() != null) {
            il.load(icon, launch.getComponent());
        } else {
            icon.setImageDrawable(pm.getApplicationIcon(ai));
        }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Cfg.dp(this, 84), Cfg.dp(this, 84));
        ilp.gravity = Gravity.CENTER_HORIZONTAL;
        hero.addView(icon, ilp);
        TextView name = Ui.text(this, pm.getApplicationLabel(ai), 26, Ui.FG);
        name.setTypeface(null, Typeface.BOLD);
        name.setPadding(0, Cfg.dp(this, 12), 0, 0);
        name.setGravity(Gravity.CENTER);
        hero.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView sub = Ui.text(this, pkg + (isEnabled ? "" : "  •  Disabled"), 13, Ui.SUB);
        sub.setGravity(Gravity.CENTER);
        hero.addView(sub, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(hero);

        // action pills
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(Cfg.dp(this, 12), 0, Cfg.dp(this, 12), 0);
        final Intent launchF = launch;
        actions.addView(pill(Glyph.HOME, "Open", launch != null && isEnabled, 0xFF0A84FF, new Runnable() {
            @Override public void run() {
                try {
                    startActivity(launchF);
                } catch (Throwable t) {
                    Ui.toast(AppInfoActivity.this, "Cannot open");
                }
            }
        }));
        final boolean removed = Cfg.set(this, Cfg.REMOVED_APPS).contains(pkg);
        actions.addView(pill(Glyph.POWER, removed ? "Restore" : "Disable", !pkg.equals(getPackageName()),
                removed ? 0xFF34C759 : 0xFFFF9F0A, new Runnable() {
                    @Override public void run() {
                        java.util.Set<String> rs = Cfg.set(AppInfoActivity.this, Cfg.REMOVED_APPS);
                        if (removed) {
                            rs.remove(pkg);
                            Ui.toast(AppInfoActivity.this, "Restored to your launcher");
                        } else {
                            rs.add(pkg);
                            Ui.toast(AppInfoActivity.this, "Removed from your launcher. Restore it from Restore Apps");
                        }
                        Cfg.putSet(AppInfoActivity.this, Cfg.REMOVED_APPS, rs);
                        MainActivity.appsDirty = true;
                        finish();
                    }
                }));
        actions.addView(pill(Glyph.TRASH, "Uninstall", !pkg.equals(getPackageName()), 0xFFFF453A, new Runnable() {
            @Override public void run() {
                startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)));
            }
        }));
        body.addView(actions);

        // details
        body.addView(Ui.header(this, "About"));
        LinearLayout g = Ui.group(this);
        DateFormat df = DateFormat.getDateInstance(DateFormat.MEDIUM);
        Ui.addTo(g, Ui.row(this, "Version", pi.versionName + " (" + pi.versionCode + ")", null));
        Ui.addTo(g, Ui.row(this, "Size", StorageCleaner.human(new File(ai.sourceDir).length()) + " (app package)", null));
        Ui.addTo(g, Ui.row(this, "Installed", df.format(new Date(pi.firstInstallTime)), null));
        Ui.addTo(g, Ui.row(this, "Updated", df.format(new Date(pi.lastUpdateTime)), null));
        Ui.addTo(g, Ui.row(this, "Runs on", "Android " + ai.targetSdkVersion + " target" + (system ? "  •  System app" : ""), null));
        body.addView(g);

        body.addView(Ui.header(this, "Manage"));
        LinearLayout m = Ui.group(this);
        Ui.addTo(m, Ui.row(this, Glyph.BOLT, 0xFFFF9F0A, "Force stop", "Stops it running in the background",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        forceStop();
                    }
                }));
        Ui.addTo(m, Ui.row(this, Glyph.POWER, 0xFFFF453A, isEnabled ? "Turn off in Android" : "Turn on in Android",
                "Also disables it in the phone itself (needs the Accessibility helper)", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        toggleEnabled(isEnabled);
                    }
                }));
        Ui.addTo(m, Ui.row(this, Glyph.GEAR, 0xFF8E8E93, "Storage, cache and notifications", "Open Android's own page for this app",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)));
                    }
                }));
        body.addView(m);

        List<String> perms = new ArrayList<String>();
        if (pi.requestedPermissions != null) {
            for (String p : pi.requestedPermissions) {
                perms.add(p.startsWith("android.permission.") ? p.substring(19) : p);
            }
        }
        body.addView(Ui.header(this, "Permissions (" + perms.size() + ")"));
        LinearLayout pg = Ui.group(this);
        int shown = 0;
        for (String p : perms) {
            if (shown++ >= 40) {
                break;
            }
            Ui.addTo(pg, Ui.row(this, p.replace('_', ' ').toLowerCase(java.util.Locale.US), null, null));
        }
        if (perms.isEmpty()) {
            Ui.addTo(pg, Ui.row(this, "None requested", null, null));
        }
        body.addView(pg);
    }

    private View pill(int glyph, String label, boolean on, int color, final Runnable action) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 16)));
        c.setPadding(0, Cfg.dp(this, 12), 0, Cfg.dp(this, 10));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Cfg.dp(this, 26), Cfg.dp(this, 26));
        gl.gravity = Gravity.CENTER_HORIZONTAL;
        c.addView(new Glyph(this, glyph, on ? color : Ui.SUB, 0), gl);
        TextView t = Ui.text(this, label, 12, on ? color : Ui.SUB);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Cfg.dp(this, 5), 0, 0);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c.addView(t, tl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Cfg.dp(this, 4), 0, Cfg.dp(this, 4), 0);
        c.setLayoutParams(lp);
        if (on) {
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    action.run();
                }
            });
        }
        return c;
    }

    private boolean needNeutralizer() {
        if (SystemNeutralizerService.isEnabled(this)) {
            return false;
        }
        new IosDialog.Builder(this).setTitle("Turn on Lumen Neutralizer")
                .setMessage("Android 4.4 only lets system apps disable other apps. Lumen does it for you by tapping the buttons in App Info, which needs its Accessibility service switched on once.")
                .setPositiveButton("Open Accessibility", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        startActivity(SystemNeutralizerService.settingsIntent());
                    }
                }).setNegativeButton("Not now", null).show();
        return true;
    }

    private void toggleEnabled(boolean currentlyEnabled) {
        if (needNeutralizer()) {
            return;
        }
        List<String> one = new ArrayList<String>();
        one.add(pkg);
        int n = SystemNeutralizerService.enqueue(this, one, currentlyEnabled ? SystemNeutralizerService.MODE_DISABLE
                : SystemNeutralizerService.MODE_ENABLE);
        if (n == 0) {
            Ui.toastLong(this, "This app is protected, the phone needs it");
        } else {
            Ui.toastLong(this, "Working on it. Keep the screen on for a few seconds");
            if (currentlyEnabled) {
                java.util.Set<String> s = Cfg.set(this, Cfg.DISABLED_BY_US);
                s.add(pkg);
                Cfg.putSet(this, Cfg.DISABLED_BY_US, s);
            }
        }
    }

    private void forceStop() {
        if (needNeutralizer()) {
            return;
        }
        List<String> one = new ArrayList<String>();
        one.add(pkg);
        int n = SystemNeutralizerService.enqueue(this, one, SystemNeutralizerService.MODE_FORCE_STOP);
        Ui.toast(this, n == 0 ? "Protected app" : "Force stopping...");
    }
}
