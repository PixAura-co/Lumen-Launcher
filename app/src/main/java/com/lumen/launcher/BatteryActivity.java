package com.lumen.launcher;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** iOS-style Battery screen: live BatteryManager telemetry, memory hogs, Deep Purge and the three power modes. */
public class BatteryActivity extends Activity {

    private LinearLayout body;
    private RingView ring;
    private LinearLayout stats;
    private LinearLayout hogs;
    private Intent last;
    private BroadcastReceiver rx;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        body = Ui.page(this, "Battery");
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        rx = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                last = i;
                refresh();
            }
        };
        last = registerReceiver(rx, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        refresh();
        loadHogs();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (rx != null) {
            unregisterReceiver(rx);
            rx = null;
        }
    }

    private void build() {
        LinearLayout hero = Ui.group(this);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(0, Cfg.dp(this, 18), 0, Cfg.dp(this, 12));
        ring = new RingView(this);
        hero.addView(ring, new LinearLayout.LayoutParams(Cfg.dp(this, 190), Cfg.dp(this, 190)));
        body.addView(hero);

        body.addView(Ui.header(this, "Health"));
        stats = Ui.group(this);
        body.addView(stats);

        body.addView(Ui.header(this, "Power modes"));
        LinearLayout modes = Ui.group(this);
        body.addView(modes);
        Ui.addTo(modes, Ui.switchRow(this, Glyph.BOLT, 0xFF34C759, "Fast Charge mode",
                "On plug-in: purge apps, pause sync, dim screen, open the charging display",
                Cfg.bool(this, PowerModes.FAST_AUTO, false), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                        Cfg.putBool(BatteryActivity.this, PowerModes.FAST_AUTO, on);
                    }
                }));
        Ui.addTo(modes, Ui.row(this, Glyph.BATTERY, 0xFF34C759, "Open charging display now", null,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(BatteryActivity.this, ChargingActivity.class));
                    }
                }));
        Ui.addTo(modes, Ui.switchRow(this, Glyph.BATTERY, 0xFFFF9F0A, "Battery Saver",
                "Lower brightness, sync off, purge on screen off, lighter blur",
                Cfg.bool(this, PowerModes.SAVER, false), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                        Cfg.putBool(BatteryActivity.this, PowerModes.SAVER_BY_AUTO, false);
                        PowerModes.setSaver(BatteryActivity.this, on);
                    }
                }));
        Ui.addTo(modes, Ui.switchRow(this, "Turn on automatically", "Below the level chosen next",
                Cfg.bool(this, PowerModes.SAVER_AUTO, false), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                        Cfg.putBool(BatteryActivity.this, PowerModes.SAVER_AUTO, on);
                    }
                }));
        Ui.addTo(modes, Ui.row(this, "Auto-enable level", Cfg.sp(this).getInt(PowerModes.SAVER_AT, 20) + "%",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        final int[] v2 = {15, 20, 30, 50};
                        new IosDialog.Builder(BatteryActivity.this).setTitle("Auto-enable at")
                                .setItems(new CharSequence[]{"15%", "20%", "30%", "50%"}, new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        Cfg.sp(BatteryActivity.this).edit().putInt(PowerModes.SAVER_AT, v2[w]).apply();
                                        recreate();
                                    }
                                }).show();
                    }
                }));
        Ui.addTo(modes, Ui.switchRow(this, Glyph.MOON, 0xFFFF453A, "Super Battery Saver",
                "Clarity shell, radios off, firewall, hibernate Vivo apps, minimum brightness",
                Cfg.bool(this, PowerModes.SUPER, false), new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                        if (on == Cfg.bool(BatteryActivity.this, PowerModes.SUPER, false)) {
                            return;
                        }
                        String r = PowerModes.setSuper(BatteryActivity.this, on);
                        if (r != null && r.length() > 0) {
                            Ui.toastLong(BatteryActivity.this, "Not applied: " + r);
                        }
                    }
                }));

        final String[] cl = {"Off", "80%", "90%", "100%"};
        final int[] cv = {0, 80, 90, 100};
        int curLim = Integer.parseInt(Cfg.str(this, "charge_alert", "0"));
        Ui.addTo(modes, Ui.row(this, "Charge alert", curLim == 0 ? "Off" : "At " + curLim + "% on the charging display",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        new IosDialog.Builder(BatteryActivity.this).setTitle("Alert when charged to")
                                .setItems(cl, new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        Cfg.putStr(BatteryActivity.this, "charge_alert", "" + cv[w]);
                                        recreate();
                                    }
                                }).show();
                    }
                }));

        body.addView(Ui.header(this, "Actions"));
        LinearLayout act = Ui.group(this);
        body.addView(act);
        Ui.addTo(act, Ui.row(this, Glyph.BOLT, 0xFF0A84FF, "Deep Purge now", "Kill background apps and clear recents",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Ui.toast(BatteryActivity.this, "Deep Purge running...");
                        DeepPurgeEngine.purgeAsync(BatteryActivity.this, new Ui.StringCallback() {
                            @Override public void on(final String m) {
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        Ui.toastLong(BatteryActivity.this, m);
                                        loadHogs();
                                    }
                                });
                            }
                        });
                    }
                }));
        Ui.addTo(act, Ui.row(this, Glyph.SHIELD, 0xFF5E5CE6, "Hibernate Vivo and BBK apps",
                "Batch Force Stop and Disable com.vivo.* and com.bbk.* (needs the Neutralizer service)",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!SystemNeutralizerService.isEnabled(BatteryActivity.this)) {
                            Ui.toastLong(BatteryActivity.this, "Turn on Lumen Neutralizer in Accessibility first");
                            startActivity(SystemNeutralizerService.settingsIntent());
                            return;
                        }
                        List<String> t = Hibernate.targets(BatteryActivity.this);
                        int n = SystemNeutralizerService.enqueue(BatteryActivity.this, t,
                                SystemNeutralizerService.MODE_DISABLE);
                        Ui.toastLong(BatteryActivity.this, n + " apps queued; keep the screen on until it finishes");
                    }
                }));

        body.addView(Ui.header(this, "Using memory now"));
        hogs = Ui.group(this);
        body.addView(hogs);
    }

    private static String health(int h) {
        switch (h) {
            case BatteryManager.BATTERY_HEALTH_GOOD: return "Good";
            case BatteryManager.BATTERY_HEALTH_OVERHEAT: return "Overheating";
            case BatteryManager.BATTERY_HEALTH_DEAD: return "Dead";
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: return "Over voltage";
            case BatteryManager.BATTERY_HEALTH_COLD: return "Cold";
            case BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE: return "Failure";
            default: return "Unknown";
        }
    }

    private static String status(int s) {
        switch (s) {
            case BatteryManager.BATTERY_STATUS_CHARGING: return "Charging";
            case BatteryManager.BATTERY_STATUS_DISCHARGING: return "On battery";
            case BatteryManager.BATTERY_STATUS_FULL: return "Full";
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING: return "Not charging";
            default: return "Unknown";
        }
    }

    private static String plug(int p) {
        if (p == BatteryManager.BATTERY_PLUGGED_AC) return "AC charger";
        if (p == BatteryManager.BATTERY_PLUGGED_USB) return "USB";
        if (p != 0) return "Wireless";
        return "Not plugged in";
    }

    private void refresh() {
        if (last == null || stats == null) {
            return;
        }
        int pct = PowerModes.percent(last);
        int st = last.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
        boolean charging = st == BatteryManager.BATTERY_STATUS_CHARGING;
        int color = charging ? 0xFF34C759 : (pct <= 20 ? 0xFFFF453A : Ui.FG);
        ring.set(pct, color, pct + "%", status(st));
        stats.removeAllViews();
        float temp = last.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        Ui.addTo(stats, Ui.row(this, "Health", health(last.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)), null));
        Ui.addTo(stats, Ui.row(this, "Temperature", String.format(java.util.Locale.US, "%.1f °C", temp)
                + (temp >= 42f ? "  (hot, unplug or stop heavy use)" : ""), null));
        Ui.addTo(stats, Ui.row(this, "Voltage", last.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) + " mV", null));
        Ui.addTo(stats, Ui.row(this, "Power source", plug(last.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)), null));
        String tech = last.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY);
        if (tech != null) {
            Ui.addTo(stats, Ui.row(this, "Technology", tech, null));
        }
    }

    private void loadHogs() {
        if (hogs == null) {
            return;
        }
        final Context c = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final List<String> pk = DeepPurgeEngine.runningUserPackages(c);
                final PackageManager pm = getPackageManager();
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        hogs.removeAllViews();
                        int n = 0;
                        for (String p : pk) {
                            if (n++ >= 8) {
                                break;
                            }
                            String label = p;
                            try {
                                label = pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString();
                            } catch (Throwable ignored) {
                                // keep package name
                            }
                            Ui.addTo(hogs, Ui.row(BatteryActivity.this, label, p, null));
                        }
                        if (n == 0) {
                            Ui.addTo(hogs, Ui.row(BatteryActivity.this, "Nothing heavy is running", null, null));
                        }
                    }
                });
            }
        }).start();
    }
}
