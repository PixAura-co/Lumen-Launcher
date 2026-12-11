package com.lumen.launcher;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.DialogInterface;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;

/**
 * Status: the quick controls (Wi-Fi, Bluetooth, brightness, volumes) and the status bar options, on a page of their own
 * instead of sitting at the top of Settings.
 */
public class StatusActivity extends Activity {

    private LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        list = Ui.page(this, "Status");
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (list != null) {
            build();
        }
    }

    private void build() {
        list.removeAllViews();

        list.addView(Ui.header(this, "Connections"));
        LinearLayout net = Ui.group(this);
        final WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        Ui.addTo(net, Ui.switchRow(this, Glyph.WIFI, 0xFF0A84FF, "Wi-Fi", null, wm != null && wm.isWifiEnabled(),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                        try {
                            wm.setWifiEnabled(on);
                        } catch (Throwable ignored) {
                            // refused
                        }
                    }
                }));
        boolean bt = false;
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            bt = a != null && a.isEnabled();
        } catch (Throwable ignored) {
            // no bluetooth
        }
        Ui.addTo(net, Ui.switchRow(this, Glyph.BLUETOOTH, 0xFF0A84FF, "Bluetooth", null, bt, new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                try {
                    BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
                    if (a != null) {
                        if (on) {
                            a.enable();
                        } else {
                            a.disable();
                        }
                    }
                } catch (Throwable ignored) {
                    // refused
                }
            }
        }));
        list.addView(net);

        list.addView(Ui.header(this, "Display and sound"));
        LinearLayout live = Ui.group(this);
        int br = 128;
        try {
            br = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
        } catch (Throwable ignored) {
            // default
        }
        Ui.addTo(live, Ui.sliderRow(this, Glyph.SUN, 0xFFFF9F0A, "Brightness", br, 255, new IosSlider.Listener() {
            @Override public void onChange(int v, boolean u) {
                try {
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(1, v));
                } catch (Throwable ignored) {
                    // WRITE_SETTINGS refused
                }
            }
        }));
        final AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        Ui.addTo(live, Ui.sliderRow(this, Glyph.VOLUME, 0xFFFF453A, "Media volume", am.getStreamVolume(AudioManager.STREAM_MUSIC),
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean u) {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    }
                }));
        Ui.addTo(live, Ui.sliderRow(this, Glyph.BELL, 0xFFFF9F0A, "Ringtone volume", am.getStreamVolume(AudioManager.STREAM_RING),
                am.getStreamMaxVolume(AudioManager.STREAM_RING), new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean u) {
                        am.setStreamVolume(AudioManager.STREAM_RING, v, 0);
                    }
                }));
        list.addView(live);

        list.addView(Ui.header(this, "Status bar"));
        LinearLayout sb = Ui.group(this);
        final String[] names = {"Same as phone setting", "Always show", "Hide"};
        final int cur = Math.max(0, Math.min(2, Cfg.sp(this).getInt(Cfg.BATT_PCT, 0)));
        String sub = names[cur];
        if (cur == 0) {
            Boolean ph = BatteryPct.read(this);
            sub = ph == null ? "Same as phone (showing)" : ph.booleanValue() ? "Same as phone (showing)" : "Same as phone (hidden)";
        }
        Ui.addTo(sb, Ui.row(this, Glyph.BATTERY, 0xFF34C759, "Battery percentage", sub, new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(StatusActivity.this).setTitle("Battery percentage")
                        .setSingleChoiceItems(names, Cfg.sp(StatusActivity.this).getInt(Cfg.BATT_PCT, 0),
                                new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        Cfg.sp(StatusActivity.this).edit().putInt(Cfg.BATT_PCT, which).apply();
                                        d.dismiss();
                                        SystemUiOverlayService.rebuildGestures();
                                        build();
                                    }
                                }).show();
            }
        }));
        list.addView(sb);
    }
}
