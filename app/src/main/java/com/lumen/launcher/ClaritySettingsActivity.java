package com.lumen.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Make Clarity Mode yours: look, shortcuts, and what it switches off. */
public class ClaritySettingsActivity extends Activity {

    private LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        list = Ui.page(this, "Clarity Mode");
        build();
    }

    private CompoundButton.OnCheckedChangeListener sw(final String key) {
        return new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                Cfg.putBool(ClaritySettingsActivity.this, key, on);
            }
        };
    }

    private void build() {
        list.removeAllViews();
        list.addView(Ui.header(this, "Look"));
        LinearLayout g = Ui.group(this);
        list.addView(g);
        final String[] styles = {"List", "Tiles"};
        Ui.addTo(g, Ui.row(this, Glyph.GRID, 0xFF0A84FF, "Layout", styles[Cfg.sp(this).getInt(ClarityPrefs.STYLE, 0)], pick("Layout", styles, ClarityPrefs.STYLE)));
        Ui.addTo(g, Ui.row(this, Glyph.BRUSH, ClarityPrefs.accent(this), "Accent colour",
                ClarityPrefs.ACCENT_NAMES[Cfg.sp(this).getInt(ClarityPrefs.ACCENT, 1)], pick("Accent colour", ClarityPrefs.ACCENT_NAMES, ClarityPrefs.ACCENT)));
        String[] clocks = {"Large", "Small", "Hidden"};
        Ui.addTo(g, Ui.row(this, Glyph.CLOCK, 0xFFFF9F0A, "Clock", clocks[Cfg.sp(this).getInt(ClarityPrefs.CLOCK, 0)], pick("Clock", clocks, ClarityPrefs.CLOCK)));
        String[] bgs = {"Pure black (saves OLED power)", "Graphite"};
        Ui.addTo(g, Ui.row(this, Glyph.MOON, 0xFF5E5CE6, "Background", Cfg.sp(this).getInt(ClarityPrefs.BG, 0) == 0 ? "Pure black" : "Graphite",
                pick("Background", bgs, ClarityPrefs.BG)));
        Ui.addTo(g, Ui.switchRow(this, Glyph.SPARK, 0xFF34C759, "Icons", "Symbols next to each shortcut",
                Cfg.bool(this, ClarityPrefs.ICONS, true), sw(ClarityPrefs.ICONS)));

        list.addView(Ui.header(this, "Shortcuts"));
        LinearLayout s = Ui.group(this);
        list.addView(s);
        Ui.addTo(s, Ui.switchRow(this, Glyph.PHONE, 0xFF34C759, "Phone", null, Cfg.bool(this, ClarityPrefs.B_PHONE, true), sw(ClarityPrefs.B_PHONE)));
        Ui.addTo(s, Ui.switchRow(this, Glyph.CHAT, 0xFF34C759, "Messages", null, Cfg.bool(this, ClarityPrefs.B_MSG, true), sw(ClarityPrefs.B_MSG)));
        Ui.addTo(s, Ui.switchRow(this, Glyph.GLOBE, 0xFF0A84FF, "Internet", null, Cfg.bool(this, ClarityPrefs.B_NET, true), sw(ClarityPrefs.B_NET)));
        Ui.addTo(s, Ui.switchRow(this, Glyph.WIFI, 0xFFFF9F0A, "Hotspot", "Tap to toggle, hold for settings", Cfg.bool(this, ClarityPrefs.B_HOT, true), sw(ClarityPrefs.B_HOT)));
        Ui.addTo(s, Ui.switchRow(this, Glyph.CLOCK, 0xFFFF9F0A, "Clock", null, Cfg.bool(this, ClarityPrefs.B_CLOCK, true), sw(ClarityPrefs.B_CLOCK)));
        Ui.addTo(s, Ui.row(this, Glyph.GRID, 0xFF5E5CE6, "Add apps", Cfg.set(this, ClarityPrefs.APPS).size() + " added", new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickApps();
            }
        }));
        Ui.addTo(s, Ui.switchRow(this, Glyph.GLOBE, 0xFF8E8E93, "Allow internet for added apps", "Opens the network while they are in use",
                Cfg.bool(this, ClarityPrefs.NET, true), sw(ClarityPrefs.NET)));

        list.addView(Ui.header(this, "When Clarity turns on"));
        LinearLayout o = Ui.group(this);
        list.addView(o);
        Ui.addTo(o, Ui.switchRow(this, Glyph.WIFI, 0xFF0A84FF, "Turn Wi-Fi off", "Unless the hotspot is running", Cfg.bool(this, ClarityPrefs.O_WIFI, true), sw(ClarityPrefs.O_WIFI)));
        Ui.addTo(o, Ui.switchRow(this, Glyph.BLUETOOTH, 0xFF0A84FF, "Turn Bluetooth off", null, Cfg.bool(this, ClarityPrefs.O_BT, true), sw(ClarityPrefs.O_BT)));
        Ui.addTo(o, Ui.switchRow(this, Glyph.DOWNLOAD, 0xFF30B0C7, "Pause background sync", null, Cfg.bool(this, ClarityPrefs.O_SYNC, true), sw(ClarityPrefs.O_SYNC)));
        Ui.addTo(o, Ui.switchRow(this, Glyph.VOLUME, 0xFFFF453A, "Mute media and UI sounds", null, Cfg.bool(this, ClarityPrefs.O_MUTE, true), sw(ClarityPrefs.O_MUTE)));
        Ui.addTo(o, Ui.switchRow(this, Glyph.BOLT, 0xFFFF9F0A, "Run Deep Purge", "Closes background apps", Cfg.bool(this, ClarityPrefs.O_PURGE, true), sw(ClarityPrefs.O_PURGE)));
        Ui.addTo(o, Ui.switchRow(this, Glyph.SUN, 0xFFFF9F0A, "Dim the screen", "Uses the level below", Cfg.bool(this, ClarityPrefs.O_BRIGHT, true), sw(ClarityPrefs.O_BRIGHT)));
        Ui.addTo(o, Ui.sliderRow(this, Glyph.SUN, 0xFFFF9F0A, "Brightness in Clarity", Cfg.sp(this).getInt(ClarityPrefs.LEVEL, 3), 100, new IosSlider.Listener() {
            @Override public void onChange(int v, boolean u) {
                Cfg.sp(ClaritySettingsActivity.this).edit().putInt(ClarityPrefs.LEVEL, Math.max(1, v)).apply();
            }
        }));
    }

    private View.OnClickListener pick(final String title, final CharSequence[] names, final String key) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(ClaritySettingsActivity.this).setTitle(title).setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        Cfg.sp(ClaritySettingsActivity.this).edit().putInt(key, which).apply();
                        build();
                    }
                }).show();
            }
        };
    }

    private void pickApps() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> all = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        final List<ResolveInfo> apps = new ArrayList<ResolveInfo>();
        for (ResolveInfo r : all) {
            if (!r.activityInfo.packageName.equals(getPackageName())) {
                apps.add(r);
            }
        }
        final PackageManager fpm = pm;
        Collections.sort(apps, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo a, ResolveInfo b) {
                return String.valueOf(a.loadLabel(fpm)).compareToIgnoreCase(String.valueOf(b.loadLabel(fpm)));
            }
        });
        Set<String> cur = Cfg.set(this, ClarityPrefs.APPS);
        final CharSequence[] labels = new CharSequence[apps.size()];
        final boolean[] checked = new boolean[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            ResolveInfo r = apps.get(i);
            labels[i] = r.loadLabel(pm);
            checked[i] = cur.contains(r.activityInfo.packageName + "/" + r.activityInfo.name);
        }
        new IosDialog.Builder(this).setTitle("Apps in Clarity").setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
            @Override public void onClick(DialogInterface d, int which, boolean isChecked) {
                checked[which] = isChecked;
            }
        }).setPositiveButton("Save", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                Set<String> out = new HashSet<String>();
                for (int i = 0; i < checked.length; i++) {
                    if (checked[i]) {
                        out.add(apps.get(i).activityInfo.packageName + "/" + apps.get(i).activityInfo.name);
                    }
                }
                Cfg.putSet(ClaritySettingsActivity.this, ClarityPrefs.APPS, out);
                build();
            }
        }).setNegativeButton("Cancel", null).show();
    }
}
