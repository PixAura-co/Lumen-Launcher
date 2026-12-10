package com.lumen.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Every disabled app on the phone, system ones included, with a one-tap Enable. */
public class DisabledAppsActivity extends Activity {

    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        body = Ui.page(this, "Restore Apps");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        body.removeAllViews();
        final PackageManager pm = getPackageManager();
        final java.util.Set<String> removedSet = Cfg.set(this, Cfg.REMOVED_APPS);
        body.addView(Ui.header(this, "Removed from Lumen"));
        LinearLayout rg = Ui.group(this);
        int rn = 0;
        for (final String rp : new ArrayList<String>(removedSet)) {
            ApplicationInfo rai;
            try {
                rai = pm.getApplicationInfo(rp, 0);
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
            rn++;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 10), Cfg.dp(this, 12), Cfg.dp(this, 10));
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(pm.getApplicationIcon(rai));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Cfg.dp(this, 40), Cfg.dp(this, 40));
            ip.rightMargin = Cfg.dp(this, 12);
            row.addView(iv, ip);
            row.addView(Ui.text(this, pm.getApplicationLabel(rai), 16, Ui.FG), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView rb = Ui.text(this, "Restore", 14, 0xFFFFFFFF);
            rb.setBackground(Ui.rounded(0xFF34C759, Cfg.dp(this, 16)));
            rb.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 7), Cfg.dp(this, 16), Cfg.dp(this, 7));
            rb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    java.util.Set<String> s2 = Cfg.set(DisabledAppsActivity.this, Cfg.REMOVED_APPS);
                    s2.remove(rp);
                    Cfg.putSet(DisabledAppsActivity.this, Cfg.REMOVED_APPS, s2);
                        MainActivity.appsDirty = true;
                    render();
                }
            });
            row.addView(rb);
            Ui.addTo(rg, row);
        }
        if (rn == 0) {
            Ui.addTo(rg, Ui.row(this, "Nothing removed", "Apps you Disable in App Info show up here", null));
        }
        body.addView(rg);
        body.addView(Ui.header(this, "Turned off in Android"));
        final List<ApplicationInfo> off = new ArrayList<ApplicationInfo>();
        for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
            if (!ai.enabled) {
                off.add(ai);
            }
        }
        Collections.sort(off, new Comparator<ApplicationInfo>() {
            @Override public int compare(ApplicationInfo a, ApplicationInfo b) {
                return pm.getApplicationLabel(a).toString().compareToIgnoreCase(pm.getApplicationLabel(b).toString());
            }
        });
        TextView note = Ui.text(this, SystemNeutralizerService.isEnabled(this)
                ? "Tap Enable to bring an app back. Lumen taps through Android's App Info screen for you, so keep the screen on."
                : "Turn on Lumen Neutralizer in Accessibility so Lumen can enable apps for you.", 13, Ui.SUB);
        note.setPadding(Cfg.dp(this, 32), 0, Cfg.dp(this, 24), Cfg.dp(this, 12));
        body.addView(note);
        if (!SystemNeutralizerService.isEnabled(this)) {
            LinearLayout g0 = Ui.group(this);
            Ui.addTo(g0, Ui.row(this, Glyph.SHIELD, 0xFF5E5CE6, "Open Accessibility settings", null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startActivity(SystemNeutralizerService.settingsIntent());
                }
            }));
            body.addView(g0);
        }
        if (off.isEmpty()) {
            LinearLayout g = Ui.group(this);
            Ui.addTo(g, Ui.row(this, "Nothing is disabled", "Every app on this phone is enabled", null));
            body.addView(g);
            return;
        }
        LinearLayout all = Ui.group(this);
        Ui.addTo(all, Ui.row(this, Glyph.POWER, 0xFF34C759, "Enable all (" + off.size() + ")", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                List<String> pk = new ArrayList<String>();
                for (ApplicationInfo a : off) {
                    pk.add(a.packageName);
                }
                enable(pk);
            }
        }));
        ((LinearLayout.LayoutParams) all.getLayoutParams()).bottomMargin = Cfg.dp(this, 12);
        body.addView(all);
        LinearLayout g = Ui.group(this);
        for (final ApplicationInfo ai : off) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 10), Cfg.dp(this, 12), Cfg.dp(this, 10));
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(pm.getApplicationIcon(ai));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Cfg.dp(this, 40), Cfg.dp(this, 40));
            ip.rightMargin = Cfg.dp(this, 12);
            row.addView(iv, ip);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(Ui.text(this, pm.getApplicationLabel(ai), 16, Ui.FG));
            col.addView(Ui.text(this, ai.packageName + (((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) ? "  •  System" : ""), 11, Ui.SUB));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView en = Ui.text(this, "Enable", 14, 0xFFFFFFFF);
            en.setBackground(Ui.rounded(Ui.BLUE, Cfg.dp(this, 16)));
            en.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 7), Cfg.dp(this, 16), Cfg.dp(this, 7));
            en.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<String> one = new ArrayList<String>();
                    one.add(ai.packageName);
                    enable(one);
                }
            });
            row.addView(en);
            Ui.addTo(g, row);
        }
        body.addView(g);
    }

    private void enable(List<String> pkgs) {
        if (!SystemNeutralizerService.isEnabled(this)) {
            startActivity(SystemNeutralizerService.settingsIntent());
            return;
        }
        int n = SystemNeutralizerService.enqueue(this, pkgs, SystemNeutralizerService.MODE_ENABLE);
        Ui.toastLong(this, n == 0 ? "Nothing to enable" : "Enabling " + n + " app(s). Keep the screen on");
    }
}
