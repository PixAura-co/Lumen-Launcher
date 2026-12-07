package com.lumen.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Replaces external "Activity Launcher" apps. Pre-indexes the hidden AOSP 4.4 Settings screens, then scans
 * Settings, the phone/system UI packages and every Vivo/BBK/iQOO package for activities. Each row is marked
 * Accessible (exported and not guarded by a permission we lack) or System Locked, and any launch that the
 * system refuses with a SecurityException is re-marked as locked.
 */
public class HiddenActivityExplorer extends Activity {

    private static final String SETTINGS = "com.android.settings";

    private static final class Row {
        String title;
        String sub;
        List<Intent> candidates = new ArrayList<Intent>();
        boolean curated;
        boolean locked;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Row> all = new ArrayList<Row>();
    private List<Row> shown = new ArrayList<Row>();
    private Adapter adapter;
    private TextView status;
    private String filter = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        TextView title = Ui.text(this, "Hidden Activity Explorer", 22, Ui.FG);
        title.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 14), Cfg.dp(this, 14), Cfg.dp(this, 6));
        root.addView(title);
        EditText search = new EditText(this);
        search.setHint("Search screens and packages");
        search.setHintTextColor(0xFF777777);
        search.setTextColor(Ui.FG);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Cfg.dp(this, 12), 0, Cfg.dp(this, 12), 0);
        root.addView(search, lp);
        status = Ui.text(this, "Scanning...", 12, Ui.SUB);
        status.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 6), Cfg.dp(this, 14), Cfg.dp(this, 6));
        root.addView(status);
        ListView lv = new ListView(this);
        lv.setDivider(new android.graphics.drawable.ColorDrawable(Ui.DIV));
        lv.setDividerHeight(1);
        adapter = new Adapter();
        lv.setAdapter(adapter);
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.setPadding(0, 0, 0, Insets.navBar(this) + Cfg.dp(this, 24));
        setContentView(root);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override public void onTextChanged(CharSequence s, int a, int c, int d) {
                filter = s.toString().toLowerCase(Locale.getDefault()).trim();
                applyFilter();
            }

            @Override public void afterTextChanged(Editable s) {
            }
        });

        new Thread(new Runnable() {
            @Override public void run() {
                final List<Row> rows = new ArrayList<Row>();
                rows.addAll(curatedRows());
                rows.addAll(scanPackages());
                main.post(new Runnable() {
                    @Override public void run() {
                        all.clear();
                        all.addAll(rows);
                        applyFilter();
                    }
                });
            }
        }, "lumen-explorer").start();
    }

    private void applyFilter() {
        shown = new ArrayList<Row>();
        for (Row r : all) {
            if (filter.length() == 0 || (r.title + " " + r.sub).toLowerCase(Locale.getDefault()).contains(filter)) {
                shown.add(r);
            }
        }
        status.setText(shown.size() + " screens (" + countCurated() + " pre-indexed)");
        adapter.notifyDataSetChanged();
    }

    private int countCurated() {
        int n = 0;
        for (Row r : all) {
            if (r.curated) {
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ data

    private static Intent comp(String pkg, String cls) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(new ComponentName(pkg, cls));
        return i;
    }

    /** Opens a Settings fragment through the exported Settings activity (works for fragment-only screens). */
    private static Intent fragment(String frag) {
        Intent i = comp(SETTINGS, SETTINGS + ".Settings");
        i.putExtra(":android:show_fragment", frag);
        i.putExtra(":android:no_headers", true);
        return i;
    }

    private Row curated(String title, String sub, Intent... cands) {
        Row r = new Row();
        r.title = title;
        r.sub = sub;
        r.curated = true;
        for (Intent i : cands) {
            r.candidates.add(i);
        }
        r.locked = firstResolvable(r) == null;
        return r;
    }

    private List<Row> curatedRows() {
        List<Row> l = new ArrayList<Row>();
        l.add(curated("App Ops / Permission Manager", "Settings$AppOpsSummaryActivity",
                comp(SETTINGS, SETTINGS + ".Settings$AppOpsSummaryActivity"),
                fragment("com.android.settings.applications.AppOpsSummary")));
        l.add(curated("Battery Stats", "fuelgauge.PowerUsageSummary",
                comp(SETTINGS, SETTINGS + ".Settings$PowerUsageSummaryActivity"),
                comp(SETTINGS, SETTINGS + ".fuelgauge.PowerUsageSummary"),
                fragment("com.android.settings.fuelgauge.PowerUsageSummary")));
        l.add(curated("Testing / Radio Info (*#*#4636#*#*)", "TestingSettings, RadioInfo",
                comp(SETTINGS, SETTINGS + ".TestingSettings"),
                comp(SETTINGS, SETTINGS + ".RadioInfo"),
                new Intent("android.provider.Telephony.SECRET_CODE", Uri.parse("android_secret_code://4636"))));
        l.add(curated("Manage Applications", "Settings$ManageApplicationsActivity",
                comp(SETTINGS, SETTINGS + ".Settings$ManageApplicationsActivity")));
        l.add(curated("Running Services", "Settings$RunningServicesActivity",
                comp(SETTINGS, SETTINGS + ".Settings$RunningServicesActivity")));
        l.add(curated("Data Usage", "Settings$DataUsageSummaryActivity",
                comp(SETTINGS, SETTINGS + ".Settings$DataUsageSummaryActivity"),
                fragment("com.android.settings.DataUsageSummary")));
        l.add(curated("Developer Options", "Settings$DevelopmentSettingsActivity",
                comp(SETTINGS, SETTINGS + ".Settings$DevelopmentSettingsActivity"),
                new Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)));
        l.add(curated("Tethering / Hotspot", "TetherSettings",
                comp(SETTINGS, SETTINGS + ".TetherSettings"),
                comp(SETTINGS, SETTINGS + ".Settings$TetherSettingsActivity")));
        return l;
    }

    private boolean wanted(String pkg) {
        return "android".equals(pkg) || SETTINGS.equals(pkg) || "com.android.phone".equals(pkg)
                || "com.android.systemui".equals(pkg) || BloatDatabase.isVendor(pkg);
    }

    private List<Row> scanPackages() {
        PackageManager pm = getPackageManager();
        List<Row> out = new ArrayList<Row>();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        for (ApplicationInfo ai : apps) {
            if (!wanted(ai.packageName)) {
                continue;
            }
            try {
                PackageInfo pi = pm.getPackageInfo(ai.packageName, PackageManager.GET_ACTIVITIES);
                if (pi.activities == null) {
                    continue;
                }
                for (ActivityInfo a : pi.activities) {
                    Row r = new Row();
                    CharSequence lbl = a.loadLabel(pm);
                    String shortName = a.name.startsWith(a.packageName) ? a.name.substring(a.packageName.length()) : a.name;
                    r.title = lbl == null || lbl.toString().equals(a.packageName) ? shortName : lbl.toString();
                    r.sub = a.packageName + "/" + shortName;
                    r.candidates.add(comp(a.packageName, a.name));
                    r.locked = !accessible(pm, a);
                    out.add(r);
                }
            } catch (Throwable ignored) {
                // oversized or unreadable package: skip it
            }
        }
        Collections.sort(out, new Comparator<Row>() {
            @Override public int compare(Row a, Row b) {
                if (a.locked != b.locked) {
                    return a.locked ? 1 : -1;
                }
                return a.sub.compareToIgnoreCase(b.sub);
            }
        });
        return out;
    }

    private boolean accessible(PackageManager pm, ActivityInfo a) {
        if (!a.exported) {
            return false;
        }
        return a.permission == null
                || pm.checkPermission(a.permission, getPackageName()) == PackageManager.PERMISSION_GRANTED;
    }

    private Intent firstResolvable(Row r) {
        PackageManager pm = getPackageManager();
        for (Intent i : r.candidates) {
            if (i.getComponent() != null) {
                try {
                    ActivityInfo a = pm.getActivityInfo(i.getComponent(), 0);
                    if (a.exported) {
                        return i;
                    }
                } catch (PackageManager.NameNotFoundException ignored) {
                    // try the next candidate
                }
            } else if (pm.resolveActivity(i, 0) != null) {
                return i;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ actions

    private void launch(Row r) {
        for (Intent i : r.candidates) {
            try {
                if (i.getComponent() == null && "android.provider.Telephony.SECRET_CODE".equals(i.getAction())) {
                    sendBroadcast(i);
                    return;
                }
                Intent go = new Intent(i);
                go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(go);
                r.locked = false;
                adapter.notifyDataSetChanged();
                return;
            } catch (SecurityException e) {
                r.locked = true;
            } catch (ActivityNotFoundException e) {
                // try next candidate
            }
        }
        r.locked = true;
        adapter.notifyDataSetChanged();
        Ui.toast(this, "System locked: this build refuses third-party launches of that screen");
    }

    private void pin(Row r) {
        Intent target = firstResolvable(r);
        if (target == null) {
            target = r.candidates.get(0);
        }
        Intent shortcut = new Intent(target);
        shortcut.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        boolean added = HomeStore.addHome(this, r.title, shortcut);
        Ui.toast(this, added ? "Pinned to home screen" : "Already on the home screen");
    }

    private void menu(final Row r) {
        new AlertDialog.Builder(this).setTitle(r.title)
                .setItems(new CharSequence[]{"Launch", "Pin to Home Screen"}, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            launch(r);
                        } else {
                            pin(r);
                        }
                    }
                }).show();
    }

    // ------------------------------------------------------------------ list

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() {
            return shown.size();
        }

        @Override public Object getItem(int p) {
            return shown.get(p);
        }

        @Override public long getItemId(int p) {
            return p;
        }

        @Override public View getView(int p, View v, ViewGroup parent) {
            final Row r = shown.get(p);
            LinearLayout row = Ui.row(HiddenActivityExplorer.this, r.title, r.sub, new View.OnClickListener() {
                @Override public void onClick(View x) {
                    launch(r);
                }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View x) {
                    menu(r);
                    return true;
                }
            });
            TextView chip = Ui.text(HiddenActivityExplorer.this, r.locked ? "System Locked" : "Accessible", 11,
                    r.locked ? 0xFFFF8A65 : 0xFF81C784);
            chip.setPadding(Cfg.dp(HiddenActivityExplorer.this, 8), 0, Cfg.dp(HiddenActivityExplorer.this, 8), 0);
            row.addView(chip);
            TextView pin = Ui.text(HiddenActivityExplorer.this, "PIN", 12, Cfg.accent(HiddenActivityExplorer.this));
            pin.setPadding(Cfg.dp(HiddenActivityExplorer.this, 8), Cfg.dp(HiddenActivityExplorer.this, 8),
                    Cfg.dp(HiddenActivityExplorer.this, 4), Cfg.dp(HiddenActivityExplorer.this, 8));
            pin.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) {
                    pin(r);
                }
            });
            row.addView(pin);
            return row;
        }
    }
}
