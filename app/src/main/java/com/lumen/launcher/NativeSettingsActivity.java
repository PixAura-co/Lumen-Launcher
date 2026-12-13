package com.lumen.launcher;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.Activity;
import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.Formatter;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lumen's own settings pages that replace Android's: Wi-Fi, Bluetooth, Hotspot, Display, Sound, Date and time,
 * Apps, Accounts and About. Pick the page with the "page" extra.
 */
public class NativeSettingsActivity extends Activity {
    private static final int REQ_TONE = 71;
    private String page = "";
    private LinearLayout body;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WifiManager wifi;
    private BluetoothAdapter bt;
    private final List<BluetoothDevice> found = new ArrayList<BluetoothDevice>();
    private boolean scanning;
    private int toneType;
    private String appQuery = "";
    private int appFilter;
    private int eggTaps;
    private long eggLast;
    private boolean receiving;

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (BluetoothDevice.ACTION_FOUND.equals(a)) {
                BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (d != null && !found.contains(d) && d.getBondState() != BluetoothDevice.BOND_BONDED) {
                    found.add(d);
                }
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(a)) {
                scanning = false;
            }
            main.removeCallbacks(redraw);
            main.postDelayed(redraw, 400);
        }
    };
    private final Runnable redraw = new Runnable() {
        @Override public void run() {
            render();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        String p = getIntent().getStringExtra("page");
        page = p == null ? "" : p;
        wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        bt = BluetoothAdapter.getDefaultAdapter();
        body = Ui.page(this, titleFor(page));
    }

    private static String titleFor(String p) {
        if ("wifi".equals(p)) return "Wi-Fi";
        if ("bluetooth".equals(p)) return "Bluetooth";
        if ("hotspot".equals(p)) return "Personal Hotspot";
        if ("display".equals(p)) return "Display and brightness";
        if ("sound".equals(p)) return "Sounds and ringtones";
        if ("datetime".equals(p)) return "Date and time";
        if ("apps".equals(p)) return "Apps";
        if ("accounts".equals(p)) return "Accounts and sync";
        if ("about".equals(p)) return "About";
        if ("wireless".equals(p)) return "Airplane mode";
        return "Settings";
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter();
        f.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        f.addAction(BluetoothDevice.ACTION_FOUND);
        f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        try {
            registerReceiver(rx, f);
            receiving = true;
        } catch (Throwable ignored) {
            receiving = false;
        }
        if ("wifi".equals(page)) {
            try {
                wifi.startScan();
            } catch (Throwable ignored) {
                // scan refused
            }
        }
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacksAndMessages(null);
        if (receiving) {
            try {
                unregisterReceiver(rx);
            } catch (Throwable ignored) {
                // not registered
            }
            receiving = false;
        }
        try {
            if (bt != null && bt.isDiscovering()) {
                bt.cancelDiscovery();
            }
        } catch (Throwable ignored) {
            // no permission
        }
    }

    private void render() {
        if (body == null) {
            return;
        }
        body.removeAllViews();
        if ("wifi".equals(page)) {
            wifiPage();
        } else if ("bluetooth".equals(page)) {
            btPage();
        } else if ("hotspot".equals(page)) {
            hotspotPage();
        } else if ("display".equals(page)) {
            displayPage();
        } else if ("sound".equals(page)) {
            soundPage();
        } else if ("datetime".equals(page)) {
            dateTimePage();
        } else if ("apps".equals(page)) {
            appsPage();
        } else if ("accounts".equals(page)) {
            accountsPage();
        } else if ("about".equals(page)) {
            aboutPage();
        } else if ("wireless".equals(page)) {
            wirelessPage();
        }
    }

    private LinearLayout sw(String t, String sub, boolean on, CompoundButton.OnCheckedChangeListener l) {
        return Ui.switchRow(this, t, sub, on, l);
    }

    private boolean writeSystemInt(String key, int v) {
        try {
            return Settings.System.putInt(getContentResolver(), key, v);
        } catch (Throwable t) {
            Ui.toast(this, "This phone won't let Lumen change that");
            return false;
        }
    }

    private int readSystemInt(String key, int def) {
        try {
            return Settings.System.getInt(getContentResolver(), key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    private void openSystem(String action) {
        try {
            startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            Ui.toast(this, "That page isn't available on this phone");
        }
    }

    // ================================================================ Wi-Fi

    private void wifiPage() {
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, sw("Wi-Fi", null, wifi.isWifiEnabled(), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                try {
                    wifi.setWifiEnabled(on);
                } catch (Throwable t) {
                    Ui.toast(NativeSettingsActivity.this, "Could not change Wi-Fi");
                }
                main.postDelayed(redraw, 1500);
            }
        }));
        body.addView(g);
        if (!wifi.isWifiEnabled()) {
            return;
        }
        WifiInfo wi = null;
        try {
            wi = wifi.getConnectionInfo();
        } catch (Throwable ignored) {
            // no state permission
        }
        String cur = "";
        if (wi != null && wi.getSSID() != null && !"<unknown ssid>".equals(wi.getSSID()) && wi.getNetworkId() != -1) {
            cur = wi.getSSID().replace("\"", "");
            body.addView(Ui.header(this, "CONNECTED"));
            LinearLayout gc = Ui.group(this);
            int ip = wi.getIpAddress();
            String ips = (ip & 0xff) + "." + (ip >> 8 & 0xff) + "." + (ip >> 16 & 0xff) + "." + (ip >> 24 & 0xff);
            Ui.addTo(gc, Ui.row(this, cur, "IP " + ips + "  •  " + wi.getLinkSpeed() + " Mbps  •  signal " + WifiManager.calculateSignalLevel(wi.getRssi(), 100) + "%", null));
            Ui.addTo(gc, Ui.row(this, "Forget this network", null, forgetCurrent(wi.getNetworkId())));
            body.addView(gc);
        }
        body.addView(Ui.header(this, "NETWORKS"));
        LinearLayout gl = Ui.group(this);
        List<ScanResult> res = null;
        try {
            res = wifi.getScanResults();
        } catch (Throwable ignored) {
            // no results
        }
        List<ScanResult> uniq = new ArrayList<ScanResult>();
        if (res != null) {
            for (ScanResult r : res) {
                if (r.SSID == null || r.SSID.length() == 0 || r.SSID.equals(cur)) {
                    continue;
                }
                boolean dup = false;
                for (int i = 0; i < uniq.size(); i++) {
                    if (uniq.get(i).SSID.equals(r.SSID)) {
                        dup = true;
                        if (r.level > uniq.get(i).level) {
                            uniq.set(i, r);
                        }
                    }
                }
                if (!dup) {
                    uniq.add(r);
                }
            }
        }
        Collections.sort(uniq, new Comparator<ScanResult>() {
            @Override public int compare(ScanResult a, ScanResult b) {
                return b.level - a.level;
            }
        });
        for (final ScanResult r : uniq) {
            boolean open = !(r.capabilities.contains("WPA") || r.capabilities.contains("WEP") || r.capabilities.contains("PSK"));
            final boolean saved = savedId(r.SSID) >= 0;
            String sub = (open ? "Open" : "Secured") + (saved ? "  •  Saved" : "") + "  •  " + WifiManager.calculateSignalLevel(r.level, 100) + "%";
            LinearLayout row = Ui.row(this, r.SSID, sub, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    connect(r);
                }
            });
            if (saved) {
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        forget(savedId(r.SSID), r.SSID);
                        return true;
                    }
                });
            }
            Ui.addTo(gl, row);
        }
        if (uniq.isEmpty()) {
            Ui.addTo(gl, Ui.row(this, "Searching...", "Pull down to rescan", null));
        }
        Ui.addTo(gl, Ui.row(this, "Scan again", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    wifi.startScan();
                } catch (Throwable ignored) {
                    // refused
                }
                Ui.toast(NativeSettingsActivity.this, "Scanning...");
            }
        }));
        body.addView(gl);
        body.addView(Ui.header(this, "SAVED"));
        LinearLayout gs = Ui.group(this);
        List<WifiConfiguration> cfg = null;
        try {
            cfg = wifi.getConfiguredNetworks();
        } catch (Throwable ignored) {
            // none
        }
        int n = 0;
        if (cfg != null) {
            for (final WifiConfiguration c : cfg) {
                if (c.SSID == null) {
                    continue;
                }
                final String nm = c.SSID.replace("\"", "");
                Ui.addTo(gs, Ui.row(this, nm, "Tap to connect, hold to forget", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        wifi.enableNetwork(c.networkId, true);
                        wifi.reconnect();
                        Ui.toast(NativeSettingsActivity.this, "Connecting to " + nm);
                    }
                }));
                n++;
            }
        }
        if (n == 0) {
            Ui.addTo(gs, Ui.row(this, "No saved networks", null, null));
        }
        body.addView(gs);
    }

    private View.OnClickListener forgetCurrent(final int id) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                forget(id, "this network");
            }
        };
    }

    private int savedId(String ssid) {
        try {
            List<WifiConfiguration> cfg = wifi.getConfiguredNetworks();
            if (cfg != null) {
                for (WifiConfiguration c : cfg) {
                    if (c.SSID != null && c.SSID.equals("\"" + ssid + "\"")) {
                        return c.networkId;
                    }
                }
            }
        } catch (Throwable ignored) {
            // none
        }
        return -1;
    }

    private void forget(final int id, String name) {
        new IosDialog.Builder(this).setTitle("Forget " + name + "?").setPositiveButton("Forget", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                try {
                    wifi.removeNetwork(id);
                    wifi.saveConfiguration();
                } catch (Throwable t) {
                    Ui.toast(NativeSettingsActivity.this, "Could not forget it");
                }
                render();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void connect(final ScanResult r) {
        int id = savedId(r.SSID);
        if (id >= 0) {
            wifi.enableNetwork(id, true);
            wifi.reconnect();
            Ui.toast(this, "Connecting to " + r.SSID);
            return;
        }
        final boolean wep = r.capabilities.contains("WEP");
        final boolean secured = wep || r.capabilities.contains("WPA") || r.capabilities.contains("PSK");
        if (!secured) {
            add(r.SSID, null, false);
            return;
        }
        final EditText pw = MsgUi.field(this, "Password", "", false);
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new IosDialog.Builder(this).setTitle(r.SSID).setView(pw).setPositiveButton("Join", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                add(r.SSID, pw.getText().toString(), wep);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void add(String ssid, String pass, boolean wep) {
        try {
            WifiConfiguration c = new WifiConfiguration();
            c.SSID = "\"" + ssid + "\"";
            if (pass == null) {
                c.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
            } else if (wep) {
                c.wepKeys[0] = "\"" + pass + "\"";
                c.wepTxKeyIndex = 0;
                c.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
                c.allowedGroupCiphers.set(WifiConfiguration.GroupCipher.WEP40);
            } else {
                c.preSharedKey = "\"" + pass + "\"";
            }
            int id = wifi.addNetwork(c);
            if (id < 0) {
                Ui.toast(this, "Could not add that network");
                return;
            }
            wifi.saveConfiguration();
            wifi.enableNetwork(id, true);
            wifi.reconnect();
            Ui.toast(this, "Connecting to " + ssid);
            main.postDelayed(redraw, 2500);
        } catch (Throwable t) {
            Ui.toast(this, "Could not connect");
        }
    }

    // ================================================================ Bluetooth

    private void btPage() {
        if (bt == null) {
            LinearLayout g = Ui.group(this);
            Ui.addTo(g, Ui.row(this, "No Bluetooth on this phone", null, null));
            body.addView(g);
            return;
        }
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, sw("Bluetooth", null, bt.isEnabled(), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                try {
                    if (on) {
                        bt.enable();
                    } else {
                        bt.disable();
                    }
                } catch (Throwable t) {
                    Ui.toast(NativeSettingsActivity.this, "Could not change Bluetooth");
                }
                main.postDelayed(redraw, 1500);
            }
        }));
        if (bt.isEnabled()) {
            Ui.addTo(g, Ui.row(this, "Device name", bt.getName(), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    final EditText e = MsgUi.field(NativeSettingsActivity.this, "Name", bt.getName(), false);
                    new IosDialog.Builder(NativeSettingsActivity.this).setTitle("Device name").setView(e).setPositiveButton("Save", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            try {
                                bt.setName(e.getText().toString().trim());
                            } catch (Throwable t) {
                                Ui.toast(NativeSettingsActivity.this, "Could not rename");
                            }
                            render();
                        }
                    }).setNegativeButton("Cancel", null).show();
                }
            }));
            Ui.addTo(g, Ui.row(this, "Visible to nearby devices", "Makes this phone discoverable for 2 minutes", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120));
                    } catch (Throwable t) {
                        Ui.toast(NativeSettingsActivity.this, "Not available");
                    }
                }
            }));
        }
        body.addView(g);
        if (!bt.isEnabled()) {
            return;
        }
        body.addView(Ui.header(this, "PAIRED DEVICES"));
        LinearLayout gp = Ui.group(this);
        Set<BluetoothDevice> bonded = bt.getBondedDevices();
        if (bonded == null || bonded.isEmpty()) {
            Ui.addTo(gp, Ui.row(this, "No paired devices", null, null));
        } else {
            for (final BluetoothDevice d : bonded) {
                Ui.addTo(gp, Ui.row(this, d.getName() == null ? d.getAddress() : d.getName(), "Hold to unpair  •  " + d.getAddress(), longUnpair(d)));
            }
        }
        body.addView(gp);
        body.addView(Ui.header(this, "NEARBY"));
        LinearLayout gn = Ui.group(this);
        Ui.addTo(gn, Ui.row(this, scanning ? "Searching..." : "Search for devices", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                found.clear();
                try {
                    if (bt.isDiscovering()) {
                        bt.cancelDiscovery();
                    }
                    scanning = bt.startDiscovery();
                } catch (Throwable t) {
                    scanning = false;
                }
                render();
            }
        }));
        for (final BluetoothDevice d : found) {
            Ui.addTo(gn, Ui.row(this, d.getName() == null ? d.getAddress() : d.getName(), "Tap to pair", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        d.createBond();
                    } catch (Throwable t) {
                        Ui.toast(NativeSettingsActivity.this, "Could not pair");
                    }
                }
            }));
        }
        body.addView(gn);
    }

    private View.OnClickListener longUnpair(final BluetoothDevice d) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(NativeSettingsActivity.this).setTitle("Unpair " + d.getName() + "?").setPositiveButton("Unpair", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dd, int w) {
                        try {
                            Method m = d.getClass().getMethod("removeBond");
                            m.invoke(d);
                        } catch (Throwable t) {
                            Ui.toast(NativeSettingsActivity.this, "This phone won't let Lumen unpair it");
                        }
                        main.postDelayed(redraw, 800);
                    }
                }).setNegativeButton("Cancel", null).show();
            }
        };
    }

    // ================================================================ hotspot / wireless

    private void hotspotPage() {
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, sw("Personal Hotspot", "Shares this phone's mobile data over Wi-Fi", ClarityController.isHotspotEnabled(this), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                if (!ClarityController.setHotspot(NativeSettingsActivity.this, on)) {
                    Ui.toast(NativeSettingsActivity.this, "This phone won't let Lumen switch the hotspot");
                }
                main.postDelayed(redraw, 1500);
            }
        }));
        body.addView(g);
        body.addView(Ui.header(this, "NETWORK"));
        LinearLayout gn = Ui.group(this);
        String name = "";
        String pass = "";
        try {
            Method m = wifi.getClass().getMethod("getWifiApConfiguration");
            WifiConfiguration c = (WifiConfiguration) m.invoke(wifi);
            if (c != null) {
                name = c.SSID == null ? "" : c.SSID;
                pass = c.preSharedKey == null ? "" : c.preSharedKey;
            }
        } catch (Throwable ignored) {
            // reflection refused
        }
        final String fn = name;
        final String fp = pass;
        Ui.addTo(gn, Ui.row(this, "Network name", name.length() == 0 ? "Not readable on this phone" : name, new View.OnClickListener() {
            @Override public void onClick(View v) {
                editHotspot(fn, fp);
            }
        }));
        Ui.addTo(gn, Ui.row(this, "Password", pass.length() == 0 ? "Open or not readable" : "••••••••", new View.OnClickListener() {
            @Override public void onClick(View v) {
                editHotspot(fn, fp);
            }
        }));
        body.addView(gn);
    }

    private void editHotspot(String name, String pass) {
        final EditText n = MsgUi.field(this, "Network name", name, false);
        final EditText p = MsgUi.field(this, "Password (8+ characters)", pass.replace("\"", ""), false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(n);
        box.addView(p);
        new IosDialog.Builder(this).setTitle("Hotspot").setView(box).setPositiveButton("Save", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                try {
                    WifiConfiguration c = new WifiConfiguration();
                    c.SSID = n.getText().toString().trim();
                    String pw = p.getText().toString();
                    if (pw.length() >= 8) {
                        c.preSharedKey = pw;
                        c.allowedKeyManagement.set(4);
                    } else {
                        c.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
                    }
                    Method m = wifi.getClass().getMethod("setWifiApConfiguration", WifiConfiguration.class);
                    m.invoke(wifi, c);
                    Ui.toast(NativeSettingsActivity.this, "Saved");
                } catch (Throwable t) {
                    Ui.toast(NativeSettingsActivity.this, "This phone won't let Lumen change it");
                }
                render();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void wirelessPage() {
        LinearLayout g = Ui.group(this);
        boolean air = false;
        try {
            air = Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
        } catch (Throwable ignored) {
            // unreadable
        }
        Ui.addTo(g, Ui.row(this, "Airplane mode is " + (air ? "on" : "off"), "Android only lets its own Settings switch this", null));
        Ui.addTo(g, Ui.row(this, "Turn all wireless off", "Wi-Fi, Bluetooth and hotspot", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    wifi.setWifiEnabled(false);
                    if (bt != null) {
                        bt.disable();
                    }
                    ClarityController.setHotspot(NativeSettingsActivity.this, false);
                    Ui.toast(NativeSettingsActivity.this, "Wireless off");
                } catch (Throwable t) {
                    Ui.toast(NativeSettingsActivity.this, "Could not switch everything off");
                }
            }
        }));
        Ui.addTo(g, Ui.row(this, "Turn Wi-Fi and Bluetooth back on", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    wifi.setWifiEnabled(true);
                    if (bt != null) {
                        bt.enable();
                    }
                } catch (Throwable t) {
                    Ui.toast(NativeSettingsActivity.this, "Could not switch them on");
                }
            }
        }));
        body.addView(g);
    }

    // ================================================================ display

    private void displayPage() {
        LinearLayout g = Ui.group(this);
        int br = readSystemInt(Settings.System.SCREEN_BRIGHTNESS, 128);
        Ui.addTo(g, Ui.sliderRow(this, Glyph.SUN, 0xFFFF9F0A, "Brightness", br, 255, new IosSlider.Listener() {
            @Override public void onChange(int v, boolean user) {
                if (!user) {
                    return;
                }
                int val = Math.max(5, v);
                writeSystemInt(Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                writeSystemInt(Settings.System.SCREEN_BRIGHTNESS, val);
                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = val / 255f;
                getWindow().setAttributes(lp);
            }
        }));
        Ui.addTo(g, sw("Auto-brightness", "Uses the light sensor", readSystemInt(Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1, new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                writeSystemInt(Settings.System.SCREEN_BRIGHTNESS_MODE, on ? Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC : Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            }
        }));
        body.addView(g);

        LinearLayout g2 = Ui.group(this);
        final int[] to = {15000, 30000, 60000, 120000, 300000, 600000, 1800000};
        final String[] toName = {"15 seconds", "30 seconds", "1 minute", "2 minutes", "5 minutes", "10 minutes", "30 minutes"};
        int curTo = readSystemInt(Settings.System.SCREEN_OFF_TIMEOUT, 60000);
        String curName = curTo / 1000 + " seconds";
        for (int i = 0; i < to.length; i++) {
            if (to[i] == curTo) {
                curName = toName[i];
            }
        }
        Ui.addTo(g2, Ui.row(this, "Sleep", curName, new View.OnClickListener() {
            @Override public void onClick(View v) {
                CharSequence[] items = new CharSequence[toName.length];
                int sel = 0;
                for (int i = 0; i < items.length; i++) {
                    items[i] = toName[i];
                    if (to[i] == readSystemInt(Settings.System.SCREEN_OFF_TIMEOUT, 60000)) {
                        sel = i;
                    }
                }
                new IosDialog.Builder(NativeSettingsActivity.this).setTitle("Sleep after").setSingleChoiceItems(items, sel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        writeSystemInt(Settings.System.SCREEN_OFF_TIMEOUT, to[w]);
                        d.dismiss();
                        render();
                    }
                }).show();
            }
        }));
        final float[] fs = {0.85f, 1.0f, 1.15f, 1.3f};
        final String[] fsName = {"Small", "Default", "Large", "Largest"};
        float curFs = 1f;
        try {
            curFs = Settings.System.getFloat(getContentResolver(), Settings.System.FONT_SCALE, 1f);
        } catch (Throwable ignored) {
            // default
        }
        String fsCur = "Default";
        for (int i = 0; i < fs.length; i++) {
            if (Math.abs(fs[i] - curFs) < 0.04f) {
                fsCur = fsName[i];
            }
        }
        Ui.addTo(g2, Ui.row(this, "Text size", fsCur + ". Applies after the next app restart", new View.OnClickListener() {
            @Override public void onClick(View v) {
                CharSequence[] items = {"Small", "Default", "Large", "Largest"};
                new IosDialog.Builder(NativeSettingsActivity.this).setTitle("Text size").setSingleChoiceItems(items, 1, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            Settings.System.putFloat(getContentResolver(), Settings.System.FONT_SCALE, fs[w]);
                        } catch (Throwable t) {
                            Ui.toast(NativeSettingsActivity.this, "This phone won't let Lumen change it");
                        }
                        d.dismiss();
                        render();
                    }
                }).show();
            }
        }));
        Ui.addTo(g2, sw("Auto-rotate", null, readSystemInt(Settings.System.ACCELEROMETER_ROTATION, 1) == 1, new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                writeSystemInt(Settings.System.ACCELEROMETER_ROTATION, on ? 1 : 0);
            }
        }));
        body.addView(g2);

        body.addView(Ui.header(this, "LUMEN"));
        LinearLayout g3 = Ui.group(this);
        Ui.addTo(g3, Ui.row(this, Glyph.PHOTOS, 0xFFFF375F, "Wallpaper", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(NativeSettingsActivity.this, WallpaperStudioActivity.class));
            }
        }));
        Ui.addTo(g3, Ui.row(this, Glyph.BRUSH, 0xFF5E5CE6, "Home screen and App Library", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(NativeSettingsActivity.this, LauncherSettingsActivity.class));
            }
        }));
        body.addView(g3);
    }

    // ================================================================ sound

    private void soundPage() {
        final AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        LinearLayout g = Ui.group(this);
        addVol(g, am, "Media", AudioManager.STREAM_MUSIC, Glyph.VOLUME, 0xFFFF453A);
        addVol(g, am, "Ringtone", AudioManager.STREAM_RING, Glyph.BELL, 0xFFFF9F0A);
        addVol(g, am, "Notifications", AudioManager.STREAM_NOTIFICATION, Glyph.BELL, 0xFF5E5CE6);
        addVol(g, am, "Alarm", AudioManager.STREAM_ALARM, Glyph.CLOCK, 0xFFFF9F0A);
        addVol(g, am, "Calls", AudioManager.STREAM_VOICE_CALL, Glyph.PHONE, 0xFF34C759);
        body.addView(g);

        LinearLayout g2 = Ui.group(this);
        int rm = am.getRingerMode();
        Ui.addTo(g2, Ui.row(this, "Ring mode", rm == AudioManager.RINGER_MODE_NORMAL ? "Sound" : (rm == AudioManager.RINGER_MODE_VIBRATE ? "Vibrate" : "Silent"), new View.OnClickListener() {
            @Override public void onClick(View v) {
                CharSequence[] items = {"Sound", "Vibrate", "Silent"};
                new IosDialog.Builder(NativeSettingsActivity.this).setTitle("Ring mode").setSingleChoiceItems(items, 0, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            am.setRingerMode(w == 0 ? AudioManager.RINGER_MODE_NORMAL : (w == 1 ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_SILENT));
                        } catch (Throwable t) {
                            Ui.toast(NativeSettingsActivity.this, "Could not change it");
                        }
                        d.dismiss();
                        render();
                    }
                }).show();
            }
        }));
        body.addView(g2);

        body.addView(Ui.header(this, "TONES"));
        LinearLayout g3 = Ui.group(this);
        addTone(g3, "Phone ringtone", RingtoneManager.TYPE_RINGTONE);
        addTone(g3, "Notification sound", RingtoneManager.TYPE_NOTIFICATION);
        addTone(g3, "Alarm sound", RingtoneManager.TYPE_ALARM);
        body.addView(g3);

        body.addView(Ui.header(this, "FEEDBACK"));
        LinearLayout g4 = Ui.group(this);
        addFlag(g4, "Vibrate on touch", Settings.System.HAPTIC_FEEDBACK_ENABLED, 1);
        addFlag(g4, "Touch sounds", Settings.System.SOUND_EFFECTS_ENABLED, 1);
        addFlag(g4, "Dial pad tones", Settings.System.DTMF_TONE_WHEN_DIALING, 1);
        addFlag(g4, "Screen lock sound", "lockscreen_sounds_enabled", 1);
        addFlag(g4, "Vibrate when ringing", Settings.System.VIBRATE_WHEN_RINGING, 0);
        body.addView(g4);
    }

    private void addVol(LinearLayout g, final AudioManager am, String title, final int stream, int glyph, int color) {
        Ui.addTo(g, Ui.sliderRow(this, glyph, color, title, am.getStreamVolume(stream), am.getStreamMaxVolume(stream), new IosSlider.Listener() {
            @Override public void onChange(int v, boolean user) {
                if (user) {
                    try {
                        am.setStreamVolume(stream, v, 0);
                    } catch (Throwable ignored) {
                        // do-not-disturb or refused
                    }
                }
            }
        }));
    }

    private void addFlag(LinearLayout g, String title, final String key, int def) {
        Ui.addTo(g, sw(title, null, readSystemInt(key, def) == 1, new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                writeSystemInt(key, on ? 1 : 0);
            }
        }));
    }

    private void addTone(LinearLayout g, String title, final int type) {
        String cur = "Default";
        try {
            Uri u = RingtoneManager.getActualDefaultRingtoneUri(this, type);
            if (u != null) {
                Ringtone r = RingtoneManager.getRingtone(this, u);
                if (r != null) {
                    cur = r.getTitle(this);
                }
            } else {
                cur = "None";
            }
        } catch (Throwable ignored) {
            // keep default label
        }
        Ui.addTo(g, Ui.row(this, title, cur, new View.OnClickListener() {
            @Override public void onClick(View v) {
                toneType = type;
                Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, type);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, RingtoneManager.getActualDefaultRingtoneUri(NativeSettingsActivity.this, type));
                try {
                    startActivityForResult(i, REQ_TONE);
                } catch (Throwable t) {
                    Ui.toast(NativeSettingsActivity.this, "No sound picker found");
                }
            }
        }));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_TONE && res == RESULT_OK && data != null) {
            Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            try {
                RingtoneManager.setActualDefaultRingtoneUri(this, toneType, u);
            } catch (Throwable t) {
                Ui.toast(this, "This phone won't let Lumen change it");
            }
            render();
        }
    }

    // ================================================================ date and time

    private void dateTimePage() {
        LinearLayout g = Ui.group(this);
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.getDefault());
        Ui.addTo(g, Ui.row(this, f.format(new java.util.Date()), java.util.TimeZone.getDefault().getDisplayName() + " (" + java.util.TimeZone.getDefault().getID() + ")", null));
        boolean h24 = "24".equals(Settings.System.getString(getContentResolver(), Settings.System.TIME_12_24));
        Ui.addTo(g, sw("24-hour time", null, h24, new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                try {
                    Settings.System.putString(getContentResolver(), Settings.System.TIME_12_24, on ? "24" : "12");
                } catch (Throwable t) {
                    Ui.toast(NativeSettingsActivity.this, "This phone won't let Lumen change it");
                }
            }
        }));
        body.addView(g);
        body.addView(Ui.header(this, "SET BY ANDROID ONLY"));
        LinearLayout g2 = Ui.group(this);
        boolean auto = false;
        try {
            auto = Settings.Global.getInt(getContentResolver(), Settings.Global.AUTO_TIME, 0) == 1;
        } catch (Throwable ignored) {
            // unreadable
        }
        Ui.addTo(g2, Ui.row(this, "Automatic date and time is " + (auto ? "on" : "off"), "Apps can't change the date, time or zone. This opens Android's own page", new View.OnClickListener() {
            @Override public void onClick(View v) {
                openSystem(Settings.ACTION_DATE_SETTINGS);
            }
        }));
        body.addView(g2);
    }

    // ================================================================ apps

    private void appsPage() {
        final EditText q = MsgUi.field(this, "Search apps", appQuery, false);
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override public void afterTextChanged(android.text.Editable e) {
                appQuery = e.toString().trim();
                main.removeCallbacks(redraw);
                main.postDelayed(redraw, 350);
            }
        });
        body.addView(q);
        LinearLayout chips = new LinearLayout(this);
        String[] names = {"All", "Installed", "System"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            android.widget.TextView t = Ui.text(this, names[i], 14, i == appFilter ? 0xFFFFFFFF : Ui.FG);
            t.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 7), Cfg.dp(this, 14), Cfg.dp(this, 7));
            t.setBackground(Ui.rounded(i == appFilter ? Ui.BLUE : Ui.SURFACE, Cfg.dp(this, 16)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Cfg.dp(this, 16), Cfg.dp(this, 8), 0, Cfg.dp(this, 8));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    appFilter = idx;
                    render();
                }
            });
            chips.addView(t, lp);
        }
        body.addView(chips);
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> all = pm.getInstalledApplications(0);
        final List<String[]> rows = new ArrayList<String[]>();
        for (ApplicationInfo ai : all) {
            boolean sys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            if ((appFilter == 1 && sys) || (appFilter == 2 && !sys)) {
                continue;
            }
            String label = String.valueOf(pm.getApplicationLabel(ai));
            if (appQuery.length() > 0 && !label.toLowerCase(Locale.US).contains(appQuery.toLowerCase(Locale.US))) {
                continue;
            }
            rows.add(new String[]{label, ai.packageName});
        }
        Collections.sort(rows, new Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) {
                return a[0].compareToIgnoreCase(b[0]);
            }
        });
        LinearLayout g = Ui.group(this);
        int n = 0;
        for (final String[] r : rows) {
            if (n++ > 250) {
                break;
            }
            Ui.addTo(g, Ui.row(this, r[0], r[1], new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startActivity(new Intent(NativeSettingsActivity.this, AppInfoActivity.class).putExtra(AppInfoActivity.EXTRA_PKG, r[1]));
                }
            }));
        }
        body.addView(g);
    }

    // ================================================================ accounts

    private void accountsPage() {
        LinearLayout g = Ui.group(this);
        boolean sync = ContentResolver.getMasterSyncAutomatically();
        Ui.addTo(g, sw("Auto-sync data", "Lets apps refresh in the background", sync, new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                try {
                    ContentResolver.setMasterSyncAutomatically(on);
                } catch (Throwable t) {
                    Ui.toast(NativeSettingsActivity.this, "This phone won't let Lumen change it");
                }
            }
        }));
        body.addView(g);
        body.addView(Ui.header(this, "ACCOUNTS"));
        LinearLayout ga = Ui.group(this);
        try {
            Account[] acc = AccountManager.get(this).getAccounts();
            for (Account a : acc) {
                Ui.addTo(ga, Ui.row(this, a.name, a.type, null));
            }
            if (acc.length == 0) {
                Ui.addTo(ga, Ui.row(this, "No accounts on this phone", null, null));
            }
        } catch (Throwable t) {
            Ui.addTo(ga, Ui.row(this, "Accounts are hidden from apps on this phone", null, null));
        }
        Ui.addTo(ga, Ui.row(this, "Add account", "Android handles the sign-in itself", new View.OnClickListener() {
            @Override public void onClick(View v) {
                openSystem(Settings.ACTION_ADD_ACCOUNT);
            }
        }));
        body.addView(ga);
    }

    // ================================================================ about

    private void aboutPage() {
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.row(this, "Device", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL, null));
        Ui.addTo(g, Ui.row(this, "Android version", android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")", null));
        LinearLayout egg = Ui.row(this, "Lumen OS version", String.valueOf(BuildInfo.number(this)), new View.OnClickListener() {
            @Override public void onClick(View v) {
                long now = android.os.SystemClock.uptimeMillis();
                eggTaps = now - eggLast > 1200 ? 1 : eggTaps + 1;
                eggLast = now;
                if (eggTaps >= 7) {
                    eggTaps = 0;
                    startActivity(new Intent(NativeSettingsActivity.this, LumenEggActivity.class));
                } else if (eggTaps >= 3) {
                    Ui.toast(NativeSettingsActivity.this, (7 - eggTaps) + " more...");
                }
            }
        });
        Ui.addTo(g, egg);
        Ui.addTo(g, Ui.row(this, "Processor", android.os.Build.CPU_ABI, null));
        Ui.addTo(g, Ui.row(this, "Kernel", System.getProperty("os.version", "unknown"), null));
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
        Ui.addTo(g, Ui.row(this, "Memory", Formatter.formatFileSize(this, mi.availMem) + " free", null));
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            long total = (long) sf.getBlockCount() * sf.getBlockSize();
            long free = (long) sf.getAvailableBlocks() * sf.getBlockSize();
            Ui.addTo(g, Ui.row(this, "Storage", Formatter.formatFileSize(this, free) + " free of " + Formatter.formatFileSize(this, total), null));
        } catch (Throwable ignored) {
            // no stat
        }
        long up = android.os.SystemClock.elapsedRealtime() / 1000;
        Ui.addTo(g, Ui.row(this, "Uptime", (up / 3600) + "h " + (up / 60 % 60) + "m", null));
        body.addView(g);
    }
}
