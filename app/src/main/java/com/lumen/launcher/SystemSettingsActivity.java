package com.lumen.launcher;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lumen Settings: one iOS-style hub that replaces the phone's Settings app. Wi-Fi, Bluetooth, brightness and volume
 * are controlled right here; every other page opens the matching system screen, with search across all of them.
 */
public class SystemSettingsActivity extends Activity {

    private static final class Item {
        int glyph;
        int color;
        String title;
        String sub;
        Intent intent;
        Class<?> cls;
        String group;
    }

    private final List<Item> items = new ArrayList<Item>();
    private LinearLayout list;
    private LinearLayout results;
    private EditText search;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        list = Ui.page(this, "Settings");
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (list != null) {
            build();
        }
    }

    private void add(String group, int glyph, int color, String title, String sub, String action) {
        Item i = new Item();
        i.group = group;
        i.glyph = glyph;
        i.color = color;
        i.title = title;
        i.sub = sub;
        i.intent = action == null ? null : new Intent(action);
        items.add(i);
    }

    private void add(String group, int glyph, int color, String title, String sub, Class<?> cls) {
        Item i = new Item();
        i.group = group;
        i.glyph = glyph;
        i.color = color;
        i.title = title;
        i.sub = sub;
        i.cls = cls;
        items.add(i);
    }

    private void catalogue() {
        items.clear();
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        String ssid = "";
        try {
            WifiInfo wi = wm.getConnectionInfo();
            if (wm.isWifiEnabled() && wi != null && wi.getSSID() != null && !"<unknown ssid>".equals(wi.getSSID())) {
                ssid = wi.getSSID().replace("\"", "");
            }
        } catch (Throwable ignored) {
            // no wifi state permission
        }
        String g1 = "Connectivity";
        add(g1, Glyph.WIFI, 0xFF0A84FF, "Wi-Fi networks", ssid.length() > 0 ? ssid : "Choose a network", Settings.ACTION_WIFI_SETTINGS);
        add(g1, Glyph.BLUETOOTH, 0xFF0A84FF, "Bluetooth devices", "Pair and manage", Settings.ACTION_BLUETOOTH_SETTINGS);
        add(g1, Glyph.GLOBE, 0xFF34C759, "Mobile data and SIM", "Data, roaming, networks", Settings.ACTION_DATA_ROAMING_SETTINGS);
        add(g1, Glyph.WIFI, 0xFFFF9F0A, "Personal Hotspot", ClarityController.isHotspotEnabled(this) ? "On" : "Off", "android.settings.TETHER_SETTINGS");
        add(g1, Glyph.SPARK, 0xFFFF9F0A, "Airplane mode and more", "Wireless and networks", Settings.ACTION_WIRELESS_SETTINGS);
        add(g1, Glyph.GLOBE, 0xFF5E5CE6, "VPN", "Virtual private networks", "android.net.vpn.SETTINGS");
        add(g1, Glyph.SPARK, 0xFF8E8E93, "NFC", "Tap to share and pay", Settings.ACTION_NFC_SETTINGS);
        add(g1, Glyph.GLOBE, 0xFF30B0C7, "Data usage", "See what uses data", "android.settings.DATA_USAGE_SETTINGS");

        String g2 = "Display and sound";
        add(g2, Glyph.SUN, 0xFF0A84FF, "Display and brightness", "Sleep, font size, rotation", Settings.ACTION_DISPLAY_SETTINGS);
        add(g2, Glyph.VOLUME, 0xFFFF453A, "Sounds and ringtones", "Ringtone, notifications, vibrate", Settings.ACTION_SOUND_SETTINGS);
        add(g2, Glyph.PHOTOS, 0xFFFF375F, "Wallpaper", "Lumen wallpapers and your photos", WallpaperStudioActivity.class);
        add(g2, Glyph.BRUSH, 0xFF5E5CE6, "Home screen and App Library", "Grid, icons, drawer, blur", LauncherSettingsActivity.class);

        String g3 = "Device";
        add(g3, Glyph.BATTERY, 0xFF34C759, "Battery", "Saver, charging and health", BatteryActivity.class);
        add(g3, Glyph.FOLDER, 0xFF8E8E93, "Storage and cleaner", "Files, cache and junk", FileManagerActivity.class);
        add(g3, Glyph.GRID, 0xFF0A84FF, "Apps", "Installed, running, permissions", Settings.ACTION_APPLICATION_SETTINGS);
        add(g3, Glyph.EYEOFF, 0xFFFF9F0A, "Disabled apps", "Turn apps back on", DisabledAppsActivity.class);
        add(g3, Glyph.EYEOFF, 0xFF5E5CE6, "Hidden apps", "Apps in the vault", HiddenAppsActivity.class);
        add(g3, Glyph.CLOCK, 0xFFFF9F0A, "Date and time", "Zone, 24-hour clock", Settings.ACTION_DATE_SETTINGS);
        add(g3, Glyph.GLOBE, 0xFF0A84FF, "Language and keyboard", "Language, input method", Settings.ACTION_LOCALE_SETTINGS);
        add(g3, Glyph.NOTE, 0xFF8E8E93, "Keyboards", "Choose and set up", Settings.ACTION_INPUT_METHOD_SETTINGS);

        String g4 = "Privacy and security";
        add(g4, Glyph.LOCK, 0xFF8E8E93, "Screen lock and security", "Passcode, device admin", Settings.ACTION_SECURITY_SETTINGS);
        add(g4, Glyph.SHIELD, 0xFF0A84FF, "Location", "Location services", Settings.ACTION_LOCATION_SOURCE_SETTINGS);
        add(g4, Glyph.INFO, 0xFF34C759, "Privacy", "Backup and reset", Settings.ACTION_PRIVACY_SETTINGS);
        add(g4, Glyph.BELL, 0xFFFF453A, "Notification access", "Let Lumen read notifications", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        add(g4, Glyph.CHECK, 0xFF5E5CE6, "Accessibility", "Lumen needs this to disable apps", Settings.ACTION_ACCESSIBILITY_SETTINGS);
        add(g4, Glyph.SHIELD, 0xFFFF9F0A, "Draw over other apps", "Needed for the status bar and gestures", "android.settings.action.MANAGE_OVERLAY_PERMISSION");
        add(g4, Glyph.GEAR, 0xFFFF453A, "Accounts and sync", "Google and other accounts", Settings.ACTION_SYNC_SETTINGS);

        String g5 = "Lumen";
        add(g5, Glyph.SPARK, 0xFF0A84FF, "Lumi", "Your assistant", LumiActivity.class);
        add(g5, Glyph.SPARK, 0xFF34C759, "Lumen Store", "Apps from F-Droid and GitHub", AppStoreActivity.class);
        add(g5, Glyph.WRENCH, 0xFF8E8E93, "Hidden Activity Explorer", "Open hidden system screens", HiddenActivityExplorer.class);
        add(g5, Glyph.DOWNLOAD, 0xFFFF9F0A, "Send Lumen to a phone", "Quick Share, Bluetooth, any share option", (String) null);
        add(g5, Glyph.GEAR, 0xFF8E8E93, "Developer options", "USB debugging and more", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        add(g5, Glyph.INFO, 0xFF8E8E93, "About phone", Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE, Settings.ACTION_DEVICE_INFO_SETTINGS);
    }

    private void open(Item it) {
        try {
            if (it.cls != null) {
                startActivity(new Intent(this, it.cls));
            } else if (it.intent != null) {
                startActivity(it.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else {
                ShareApp.send(this);
            }
        } catch (Throwable t) {
            Ui.toast(this, "This page isn't available on this phone");
        }
    }

    private void build() {
        list.removeAllViews();
        catalogue();
        int p = Cfg.dp(this, 16);

        // Search field.
        search = new EditText(this);
        search.setHint("Search");
        search.setHintTextColor(Ui.SUB);
        search.setTextColor(Ui.FG);
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 12)));
        search.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 9), Cfg.dp(this, 14), Cfg.dp(this, 9));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.setMargins(p, 0, p, Cfg.dp(this, 12));
        list.addView(search, sl);

        // Device card.
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 14)));
        card.setPadding(p, Cfg.dp(this, 14), p, Cfg.dp(this, 14));
        android.widget.ImageView logo = new android.widget.ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        card.addView(logo, new LinearLayout.LayoutParams(Cfg.dp(this, 56), Cfg.dp(this, 56)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(Cfg.dp(this, 14), 0, 0, 0);
        TextView name = Ui.text(this, Build.MANUFACTURER.substring(0, 1).toUpperCase(Locale.US) + Build.MANUFACTURER.substring(1) + " " + Build.MODEL, 19, Ui.FG);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        tx.addView(name);
        tx.addView(Ui.text(this, "Lumen Launcher  •  Android " + Build.VERSION.RELEASE, 13, Ui.SUB));
        card.addView(tx);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.setMargins(p, 0, p, Cfg.dp(this, 16));
        list.addView(card, cl);

        // Live controls.
        final LinearLayout live = Ui.group(this);
        final WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        Ui.addTo(live, Ui.switchRow(this, Glyph.WIFI, 0xFF0A84FF, "Wi-Fi", null, wm != null && wm.isWifiEnabled(),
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
        Ui.addTo(live, Ui.switchRow(this, Glyph.BLUETOOTH, 0xFF0A84FF, "Bluetooth", null, bt, new CompoundButton.OnCheckedChangeListener() {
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

        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        list.addView(results);
        fill("");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {
            }

            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {
                boolean q = s.length() > 0;
                live.setVisibility(q ? View.GONE : View.VISIBLE);
                fill(s.toString());
            }

            @Override public void afterTextChanged(Editable s) {
            }
        });
    }

    private void fill(String q) {
        results.removeAllViews();
        String needle = q.trim().toLowerCase(Locale.US);
        String cur = null;
        LinearLayout g = null;
        for (final Item it : items) {
            if (needle.length() > 0 && !(it.title.toLowerCase(Locale.US).contains(needle) || it.sub.toLowerCase(Locale.US).contains(needle))) {
                continue;
            }
            if (needle.length() == 0 && !it.group.equals(cur)) {
                cur = it.group;
                results.addView(Ui.header(this, it.group));
                g = Ui.group(this);
                results.addView(g);
            } else if (needle.length() > 0 && g == null) {
                g = Ui.group(this);
                results.addView(g);
            }
            Ui.addTo(g, Ui.row(this, it.glyph, it.color, it.title, it.sub, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    open(it);
                }
            }));
        }
        if (needle.length() > 0 && g == null) {
            TextView none = Ui.text(this, "No results for \"" + q + "\"", 14, Ui.SUB);
            none.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 20), 0, 0);
            results.addView(none);
        }
    }
}
