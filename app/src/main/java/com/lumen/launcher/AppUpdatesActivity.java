package com.lumen.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** App Updates: lists installed apps that have a newer version in the downloaded store lists. */
public class AppUpdatesActivity extends Activity {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "App Updates");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        body.removeAllViews();
        TextView cur = Ui.text(this, BuildInfo.label(this), 20, Ui.FG);
        cur.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 8), 0, Cfg.dp(this, 2));
        body.addView(cur);
        TextView sub = Ui.text(this, "Your launcher is on this version.", 13, Ui.SUB);
        sub.setPadding(Cfg.dp(this, 6), 0, 0, Cfg.dp(this, 8));
        body.addView(sub);
        body.addView(Ui.header(this, "UPDATES AVAILABLE"));
        LinearLayout g = Ui.group(this);
        Set<String> seen = new HashSet<String>();
        int n = 0;
        String[] ids = {"fdroid", "izzy", "custom"};
        for (String id : ids) {
            List<StoreIndex.Entry> es = StoreIndex.loadCache(this, id);
            if (es == null) {
                continue;
            }
            for (StoreIndex.Entry e : es) {
                if (e.pkg == null || !seen.add(e.pkg) || e.versionCode <= 0) {
                    continue;
                }
                try {
                    PackageInfo pi = getPackageManager().getPackageInfo(e.pkg, 0);
                    if (pi.versionCode < e.versionCode) {
                        n++;
                        Ui.addTo(g, Ui.row(this, e.name, "v" + pi.versionName + "  to  v" + e.version, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                startActivity(new Intent(AppUpdatesActivity.this, AppStoreActivity.class));
                            }
                        }));
                    }
                } catch (Throwable ignored) {
                    // not installed
                }
            }
        }
        if (n == 0) {
            Ui.addTo(g, Ui.row(this, "Everything is up to date", "Open the App Store and refresh to check again", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startActivity(new Intent(AppUpdatesActivity.this, AppStoreActivity.class));
                }
            }));
        }
        body.addView(g);
    }
}
