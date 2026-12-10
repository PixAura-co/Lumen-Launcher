package com.lumen.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Vault for hiding ANY launcher app (user or system, including Vivo and Google apps) from the home screen,
 * dock, drawer and search. Opened by a two-finger pinch-out on the home screen or by typing #vault in the
 * drawer search, and protected by the lock PIN when one is set.
 */
public class HiddenAppsActivity extends Activity {

    private LinearLayout body;
    private boolean unlocked;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        body = Ui.page(this, "Hidden Apps");
        if (!LockState.hasPin(this)) {
            unlocked = true;
            build();
        } else {
            askPin();
        }
    }

    private void askPin() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint("PIN");
        new IosDialog.Builder(this).setTitle("Enter PIN").setView(e).setCancelable(false)
                .setPositiveButton("Open", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (LockState.checkPin(HiddenAppsActivity.this, e.getText().toString())) {
                            unlocked = true;
                            build();
                        } else {
                            Ui.toast(HiddenAppsActivity.this, "Wrong PIN");
                            finish();
                        }
                    }
                }).setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        finish();
                    }
                }).show();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (LockState.hasPin(this)) {
            finish(); // leaving the vault always re-asks for the PIN
        }
    }

    private void build() {
        body.removeAllViews();
        final PackageManager pm = getPackageManager();
        List<ResolveInfo> l = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(l, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo a, ResolveInfo b) {
                return a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString());
            }
        });
        final Set<String> hidden = Cfg.set(this, Cfg.HIDDEN_APPS);
        LinearLayout g = Ui.group(this);
        body.addView(Ui.text(this, "Hidden apps disappear from the home screen, dock, drawer and search.", 13, Ui.SUB));
        body.getChildAt(0).setPadding(Cfg.dp(this, 32), 0, Cfg.dp(this, 24), Cfg.dp(this, 10));
        body.addView(g);
        for (final ResolveInfo ri : l) {
            final String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) {
                continue;
            }
            final ComponentName cn = new ComponentName(pkg, ri.activityInfo.name);
            LinearLayout row = Ui.switchRow(this, ri.loadLabel(pm), pkg, hidden.contains(pkg),
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                            Set<String> s = Cfg.set(HiddenAppsActivity.this, Cfg.HIDDEN_APPS);
                            if (on) {
                                s.add(pkg);
                                dropFromHome(pkg);
                            } else {
                                s.remove(pkg);
                            }
                            Cfg.putSet(HiddenAppsActivity.this, Cfg.HIDDEN_APPS, s);
                        MainActivity.appsDirty = true;
                        }
                    });
            Ui.addTo(g, row);
        }
    }

    private void dropFromHome(String pkg) {
        String[] keys = {Cfg.HOME_ITEMS, Cfg.DOCK_ITEMS};
        for (String k : keys) {
            List<HomeStore.Entry> items = HomeStore.load(this, k);
            List<HomeStore.Entry> keep = new ArrayList<HomeStore.Entry>();
            for (HomeStore.Entry e : items) {
                ComponentName cn = e.component();
                if (cn == null || !pkg.equals(cn.getPackageName())) {
                    keep.add(e);
                }
            }
            if (keep.size() != items.size()) {
                HomeStore.save(this, k, keep);
            }
        }
    }
}
