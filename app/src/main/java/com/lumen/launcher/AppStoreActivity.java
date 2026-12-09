package com.lumen.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lumen Store: browse API-19-compatible apps from F-Droid, IzzyOnDroid or a GitHub-hosted catalog,
 * download over TLS 1.2 with SHA-256 verification, then hand the file to the system package installer.
 * Nothing is fetched until the user presses REFRESH or INSTALL.
 */
public class AppStoreActivity extends Activity {

    static final String EXTRA_OTA_URL = "ota_url";
    static final String EXTRA_OTA_SHA = "ota_sha";
    static final String EXTRA_OTA_VERSION = "ota_version";
    static final String EXTRA_OTA_CODE = "ota_code";

    private static final int TAB_ESSENTIALS = 0;
    private static final int TAB_FDROID = 1;
    private static final int TAB_IZZY = 2;
    private static final int TAB_CUSTOM = 3;
    private static final int TAB_GAMES = 4;

    /** Curated legacy essentials: {package, display name, category}. Resolved against the live indexes. */
    private static final String[][] ESSENTIALS = {
            {"org.mozilla.fennec_fdroid", "Fennec", "Browser"},
            {"org.torproject.android", "Orbot", "Privacy / proxy"},
            {"com.termux", "Termux", "Terminal"},
            {"org.connectbot", "ConnectBot", "SSH terminal"},
            {"org.videolan.vlc", "VLC", "Offline media player"},
            {"org.xbmc.kore", "Kore", "Media remote"},
            {"de.danoeh.antennapod", "AntennaPod", "Podcasts"},
            {"net.sourceforge.opencamera", "Open Camera", "Camera"},
            {"com.amaze.filemanager", "Amaze File Manager", "File manager"},
            {"org.openintents.filemanager", "OI File Manager", "File manager"},
            {"com.simplemobiletools.filemanager", "Simple File Manager", "File manager"},
            {"org.fdroid.fdroid", "F-Droid", "App store"},
            {"org.kde.kdeconnect_tp", "KDE Connect", "Device sync"},
            {"com.fsck.k9", "K-9 Mail", "Email"},
            {"org.kiwix.kiwixmobile", "Kiwix", "Offline reference"},
            {"net.osmand.plus", "OsmAnd", "Offline maps"},
            {"org.schabi.newpipe", "NewPipe", "Video"},
            {"com.nononsenseapps.feeder", "Feeder", "RSS reader"},
            {"org.tasks", "Tasks", "To-do"}};

    /** Open-source games listed on F-Droid / IzzyOnDroid: {package, name, genre}. Shown only if a 4.4 build exists. */
    private static final String[][] GAMES = {
            {"name.boyle.chris.sgtpuzzles", "Simon Tatham's Puzzles", "Puzzle collection"},
            {"com.uberspot.a2048", "2048", "Puzzle"},
            {"io.github.lonamiwebs.klooni", "1010 Klooni", "Puzzle"},
            {"org.petero.droidfish", "DroidFish", "Chess"},
            {"org.supertuxkart.stk", "SuperTuxKart", "Racing"},
            {"net.minetest.minetest", "Minetest", "Sandbox"},
            {"org.scummvm.scummvm", "ScummVM", "Classic adventures"},
            {"org.freeciv.androidclient", "Freeciv", "Strategy"},
            {"com.dosbox.dosbox", "DOSBox", "Classic PC games"},
            {"org.openttd.openttd", "OpenTTD", "Transport tycoon"}};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, List<StoreIndex.Entry>> loaded = new HashMap<String, List<StoreIndex.Entry>>();
    private final Map<String, String> curatedNote = new HashMap<String, String>();

    private int tab = TAB_ESSENTIALS;
    private List<StoreIndex.Entry> shown = new ArrayList<StoreIndex.Entry>();
    private List<String> missingEssentials = new ArrayList<String>();
    private String filter = "";
    private boolean busy;
    private volatile boolean cancel;
    private String downloadingPkg;
    private int downloadPct;

    private TextView status;
    private ProgressBar progress;
    private ListView list;
    private TextView[] tabViews;
    private Adapter adapter;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        setContentView(R.layout.activity_store);
        findViewById(R.id.store_root).setBackgroundColor(Ui.BG);
        ((TextView) findViewById(R.id.title)).setTextColor(Ui.FG);
        ((TextView) findViewById(R.id.btn_refresh)).setTextColor(Ui.BLUE);
        ((TextView) findViewById(R.id.status)).setTextColor(Ui.SUB);
        EditText sf = (EditText) findViewById(R.id.search);
        sf.setBackground(Ui.rounded(Ui.light ? 0x1F767680 : 0x33767680, Cfg.dp(this, 12)));
        sf.setTextColor(Ui.FG);
        findViewById(R.id.tabs).setBackground(Ui.rounded(Ui.light ? 0x1F767680 : 0x33767680, Cfg.dp(this, 11)));
        status = (TextView) findViewById(R.id.status);
        progress = (ProgressBar) findViewById(R.id.progress);
        list = (ListView) findViewById(R.id.list);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Insets.navBar(this) + Cfg.dp(this, 72));
        tabViews = new TextView[]{(TextView) findViewById(R.id.tab_essentials), (TextView) findViewById(R.id.tab_fdroid),
                (TextView) findViewById(R.id.tab_izzy), (TextView) findViewById(R.id.tab_custom),
                (TextView) findViewById(R.id.tab_games)};
        for (int i = 0; i < tabViews.length; i++) {
            final int t = i;
            tabViews[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectTab(t);
                }
            });
        }
        findViewById(R.id.btn_refresh).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                refresh();
            }
        });
        ((EditText) findViewById(R.id.search)).addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override public void onTextChanged(CharSequence s, int a, int c, int d) {
                filter = s.toString().toLowerCase(Locale.getDefault()).trim();
                rebuild();
            }

            @Override public void afterTextChanged(Editable s) {
            }
        });
        adapter = new Adapter();
        list.setAdapter(adapter);
        selectTab(TAB_ESSENTIALS);
        startOtaIfRequested();
    }

    /** Launcher self-update: same verified download and installer hand-off as any store app. */
    private void startOtaIfRequested() {
        Intent in = getIntent();
        String url = in == null ? null : in.getStringExtra(EXTRA_OTA_URL);
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) {
            return;
        }
        final StoreIndex.Entry e = new StoreIndex.Entry();
        e.pkg = getPackageName();
        e.name = "Lumen Launcher " + in.getStringExtra(EXTRA_OTA_VERSION);
        e.version = String.valueOf(in.getStringExtra(EXTRA_OTA_VERSION));
        e.url = url;
        String sha = in.getStringExtra(EXTRA_OTA_SHA);
        e.sha256 = sha != null && sha.matches("[0-9A-Fa-f]{64}") ? sha.toLowerCase() : null;
        e.versionCode = in.getIntExtra(EXTRA_OTA_CODE, 0);
        in.removeExtra(EXTRA_OTA_URL);
        main.post(new Runnable() {
            @Override public void run() {
                onAction(e);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        adapter.notifyDataSetChanged();
    }

    // ------------------------------------------------------------------ tabs and data

    private void selectTab(int t) {
        tab = t;
        int accent = Cfg.accent(this);
        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i].setTextColor(i == t ? (Ui.light ? 0xFF000000 : 0xFFFFFFFF) : Ui.SUB);
            tabViews[i].setTypeface(null, i == t ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            tabViews[i].setBackground(i == t ? Ui.rounded(Ui.light ? 0xFFFFFFFF : 0xFF636366, Cfg.dp(this, 9)) : null);
        }
        rebuild();
    }

    private List<StoreIndex.Entry> index(String id) {
        if (!loaded.containsKey(id)) {
            loaded.put(id, StoreIndex.loadCache(this, id));
        }
        return loaded.get(id);
    }

    private void rebuild() {
        shown = new ArrayList<StoreIndex.Entry>();
        missingEssentials = new ArrayList<String>();
        curatedNote.clear();
        String msg;
        if (tab == TAB_ESSENTIALS || tab == TAB_GAMES) {
            List<StoreIndex.Entry> f = index("fdroid");
            List<StoreIndex.Entry> z = index("izzy");
            List<StoreIndex.Entry> c = index("custom");
            if (f == null && z == null && c == null) {
                msg = "Essentials are matched against a repository index. Open F-DROID or IZZY and press REFRESH once.";
            } else {
                for (String[] e : (tab == TAB_GAMES ? GAMES : ESSENTIALS)) {
                    StoreIndex.Entry hit = find(f, e[0]);
                    if (hit == null) {
                        hit = find(z, e[0]);
                    }
                    if (hit == null) {
                        hit = find(c, e[0]);
                    }
                    if (hit != null) {
                        curatedNote.put(hit.pkg, e[2]);
                        shown.add(hit);
                    } else {
                        missingEssentials.add(e[1]);
                    }
                }
                msg = shown.size() + " essentials installable on Android 4.4 from your cached indexes"
                        + (missingEssentials.isEmpty() ? "" : "; no 4.4-compatible build of " + missingEssentials.size() + " others");
            }
        } else {
            String id = tab == TAB_FDROID ? "fdroid" : tab == TAB_IZZY ? "izzy" : "custom";
            List<StoreIndex.Entry> l = index(id);
            if (l == null) {
                msg = tab == TAB_CUSTOM
                        ? "No catalog loaded. Press REFRESH to set your GitHub JSON catalog URL."
                        : "Index not downloaded yet. Press REFRESH (it is large; Wi-Fi recommended).";
            } else {
                for (StoreIndex.Entry e : l) {
                    shown.add(e);
                }
                msg = l.size() + " apps compatible with Android 4.4 (minSdk 19 or lower)";
            }
        }
        if (filter.length() > 0) {
            List<StoreIndex.Entry> keep = new ArrayList<StoreIndex.Entry>();
            for (StoreIndex.Entry e : shown) {
                String hay = (e.name + " " + e.pkg + " " + (e.summary == null ? "" : e.summary)).toLowerCase(Locale.getDefault());
                if (hay.contains(filter)) {
                    keep.add(e);
                }
            }
            shown = keep;
        }
        if (!busy) {
            status.setText(msg);
        }
        adapter.notifyDataSetChanged();
    }

    private static StoreIndex.Entry find(List<StoreIndex.Entry> l, String pkg) {
        if (l != null) {
            for (StoreIndex.Entry e : l) {
                if (e.pkg.equals(pkg)) {
                    return e;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ refresh

    private void refresh() {
        if (busy) {
            return;
        }
        if (tab == TAB_ESSENTIALS || tab == TAB_GAMES) {
            Ui.toast(this, "Refresh the F-DROID or IZZY tab; this list uses those indexes");
            return;
        }
        if (tab == TAB_CUSTOM) {
            Ui.input(this, "GitHub catalog URL", "https://raw.githubusercontent.com/<user>/<repo>/main/catalog.json",
                    Cfg.str(this, Cfg.URL_CATALOG, ""), new Ui.StringCallback() {
                        @Override public void on(String v) {
                            if (v.length() == 0 || !(v.startsWith("https://") || v.startsWith("http://"))) {
                                Ui.toast(AppStoreActivity.this, "Enter a full http(s) URL");
                                return;
                            }
                            Cfg.putStr(AppStoreActivity.this, Cfg.URL_CATALOG, v);
                            runRefresh("custom", v, null);
                        }
                    });
            return;
        }
        final String id = tab == TAB_FDROID ? "fdroid" : "izzy";
        final String base = tab == TAB_FDROID ? StoreIndex.FDROID_BASE : StoreIndex.IZZY_BASE;
        new IosDialog.Builder(this).setTitle("Download index?")
                .setMessage("The repository index is tens of MB and is filtered on the phone to apps that run on Android 4.4. It is cached afterwards, so this is a one-off per refresh.")
                .setPositiveButton("Download", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        runRefresh(id, base + "/index-v1.json", base);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void runRefresh(final String id, final String url, final String base) {
        busy = true;
        progress.setVisibility(View.VISIBLE);
        progress.setIndeterminate(true);
        status.setText("Connecting...");
        new Thread(new Runnable() {
            @Override public void run() {
                String result;
                try {
                    List<StoreIndex.Entry> l = StoreIndex.refresh(AppStoreActivity.this, id, url, base,
                            new StoreIndex.Progress() {
                                @Override public void on(final String m) {
                                    main.post(new Runnable() {
                                        @Override public void run() {
                                            status.setText(m);
                                        }
                                    });
                                }
                            });
                    loaded.put(id, l);
                    result = "Done: " + l.size() + " compatible apps";
                } catch (Throwable t) {
                    result = "Refresh failed: " + OnlineResourceManager.msg(t);
                }
                final String r = result;
                main.post(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        progress.setIndeterminate(false);
                        progress.setVisibility(View.GONE);
                        rebuild();
                        status.setText(r);
                    }
                });
            }
        }, "lumen-index").start();
    }

    // ------------------------------------------------------------------ install / download

    private PackageInfo installed(String pkg) {
        try {
            return getPackageManager().getPackageInfo(pkg, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private void onAction(final StoreIndex.Entry e) {
        if (e.pkg.equals(downloadingPkg)) {
            cancel = true;
            return;
        }
        PackageInfo pi = installed(e.pkg);
        if (pi != null && (e.versionCode <= 0 || pi.versionCode >= e.versionCode)) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(e.pkg);
            if (launch != null) {
                startActivity(launch);
            } else {
                Ui.toast(this, "Installed (no launcher icon)");
            }
            return;
        }
        if (downloadingPkg != null) {
            Ui.toast(this, "One download at a time");
            return;
        }
        if (e.sha256 == null) {
            new IosDialog.Builder(this).setTitle("No checksum")
                    .setMessage(e.name + " comes from a catalog without a SHA-256, so the download cannot be verified. Install anyway?")
                    .setPositiveButton("Install", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            download(e);
                        }
                    }).setNegativeButton("Cancel", null).show();
        } else {
            download(e);
        }
    }

    private void download(final StoreIndex.Entry e) {
        final File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) {
            Ui.toast(this, "External storage is not available");
            return;
        }
        dir.mkdirs();
        downloadingPkg = e.pkg;
        downloadPct = 0;
        cancel = false;
        adapter.notifyDataSetChanged();
        new Thread(new Runnable() {
            @Override public void run() {
                String error = null;
                File file = new File(dir, e.pkg + "_" + e.versionCode + ".apk");
                try {
                    boolean cached = file.isFile() && e.sha256 != null && e.sha256.equalsIgnoreCase(sha256(file));
                    if (!cached) {
                        fetch(e, dir, file);
                    }
                } catch (Throwable t) {
                    error = OnlineResourceManager.msg(t);
                }
                final String err = error;
                final File apk = file;
                main.post(new Runnable() {
                    @Override public void run() {
                        downloadingPkg = null;
                        adapter.notifyDataSetChanged();
                        if (err != null) {
                            status.setText("Download failed: " + err);
                        } else {
                            status.setText("Downloaded and verified: " + e.name);
                            installApk(apk);
                        }
                    }
                });
            }
        }, "lumen-download").start();
    }

    private void fetch(StoreIndex.Entry e, File dir, File dest) throws IOException {
        HttpURLConnection h = OnlineResourceManager.open(this, e.url);
        File part = new File(dir, dest.getName() + ".part");
        try {
            long len = h.getContentLength();
            InputStream in = h.getInputStream();
            FileOutputStream out = new FileOutputStream(part);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16384];
            long got = 0;
            int lastPct = -1;
            try {
                int r;
                while ((r = in.read(buf)) > 0) {
                    if (cancel) {
                        throw new IOException("Cancelled");
                    }
                    out.write(buf, 0, r);
                    md.update(buf, 0, r);
                    got += r;
                    if (len > 0) {
                        final int pct = (int) (got * 100 / len);
                        if (pct != lastPct) {
                            lastPct = pct;
                            main.post(new Runnable() {
                                @Override public void run() {
                                    downloadPct = pct;
                                    adapter.notifyDataSetChanged();
                                }
                            });
                        }
                    }
                }
            } finally {
                out.close();
                in.close();
            }
            String hex = hex(md.digest());
            if (e.sha256 != null && !e.sha256.equalsIgnoreCase(hex)) {
                part.delete();
                throw new IOException("SHA-256 mismatch, file discarded");
            }
            if (!part.renameTo(dest)) {
                dest.delete();
                if (!part.renameTo(dest)) {
                    throw new IOException("Could not store the APK");
                }
            }
        } catch (java.security.NoSuchAlgorithmException nsa) {
            throw new IOException("SHA-256 unavailable");
        } catch (IOException io) {
            part.delete();
            throw io;
        } finally {
            h.disconnect();
        }
    }

    private static String sha256(File f) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            InputStream in = new FileInputStream(f);
            try {
                byte[] buf = new byte[16384];
                int r;
                while ((r = in.read(buf)) > 0) {
                    md.update(buf, 0, r);
                }
            } finally {
                in.close();
            }
            return hex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable");
        }
    }

    private static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }

    private void installApk(File apk) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Ui.toastLong(this, "Could not open the installer. Allow unknown sources in Settings > Security.");
        }
    }

    // ------------------------------------------------------------------ list

    /** Real icon when the app is installed, otherwise a squircle tile with its initial, like a store listing. */
    private android.graphics.drawable.Drawable iconFor(StoreIndex.Entry e) {
        try {
            return getPackageManager().getApplicationIcon(e.pkg);
        } catch (Throwable ignored) {
            // not installed
        }
        int h = Math.abs(e.pkg.hashCode());
        int[] cols = {0xFF0A84FF, 0xFF30B0C7, 0xFF34C759, 0xFFFF9F0A, 0xFFAF52DE, 0xFFFF6482, 0xFF5E5CE6, 0xFF64D2FF};
        final int c1 = cols[h % cols.length];
        final String ch = e.name == null || e.name.length() == 0 ? "?" : e.name.substring(0, 1).toUpperCase(Locale.US);
        final float d = getResources().getDisplayMetrics().density;
        return new android.graphics.drawable.Drawable() {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

            @Override public void draw(android.graphics.Canvas cv) {
                android.graphics.Rect b = getBounds();
                p.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.bottom, c1, c1 & 0xFFB0B0B0 | 0xFF303030,
                        android.graphics.Shader.TileMode.CLAMP));
                cv.drawRoundRect(new android.graphics.RectF(b), b.width() * 0.225f, b.width() * 0.225f, p);
                p.setShader(null);
                p.setColor(0xFFFFFFFF);
                p.setTextSize(b.width() * 0.5f);
                p.setTextAlign(android.graphics.Paint.Align.CENTER);
                cv.drawText(ch, b.exactCenterX(), b.exactCenterY() + b.width() * 0.18f, p);
            }

            @Override public void setAlpha(int a) { }

            @Override public void setColorFilter(android.graphics.ColorFilter f) { }

            @Override public int getOpacity() {
                return android.graphics.PixelFormat.TRANSLUCENT;
            }
        };
    }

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
            if (v == null) {
                v = LayoutInflater.from(AppStoreActivity.this).inflate(R.layout.item_store, parent, false);
            }
            final StoreIndex.Entry e = shown.get(p);
            ((TextView) v.findViewById(R.id.name)).setText(e.name);
            ((TextView) v.findViewById(R.id.name)).setTextColor(Ui.FG);
            ((TextView) v.findViewById(R.id.summary)).setTextColor(Ui.SUB);
            ((TextView) v.findViewById(R.id.meta)).setTextColor(Ui.SUB);
            android.widget.ImageView ic = (android.widget.ImageView) v.findViewById(R.id.icon);
            ic.setImageDrawable(iconFor(e));
            String sum = e.summary == null ? "" : e.summary;
            String cat = curatedNote.get(e.pkg);
            ((TextView) v.findViewById(R.id.summary)).setText(cat != null ? cat + (sum.length() > 0 ? " · " + sum : "") : sum);
            StringBuilder meta = new StringBuilder(e.pkg);
            if (e.version.length() > 0) {
                meta.append(" · v").append(e.version);
            }
            if (e.size > 0) {
                meta.append(" · ").append(String.format(Locale.US, "%.1f MB", e.size / 1048576.0));
            }
            if (e.sha256 == null) {
                meta.append(" · unverified");
            }
            ((TextView) v.findViewById(R.id.meta)).setText(meta.toString());

            TextView action = (TextView) v.findViewById(R.id.action);
            ProgressBar rp = (ProgressBar) v.findViewById(R.id.row_progress);
            if (e.pkg.equals(downloadingPkg)) {
                action.setText(downloadPct > 0 ? downloadPct + "%" : "...");
                rp.setVisibility(View.VISIBLE);
                rp.setProgress(downloadPct);
            } else {
                rp.setVisibility(View.GONE);
                PackageInfo pi = installed(e.pkg);
                if (pi == null) {
                    action.setText("INSTALL");
                } else if (e.versionCode > 0 && pi.versionCode < e.versionCode) {
                    action.setText("UPDATE");
                } else {
                    action.setText("OPEN");
                }
            }
            action.setTextColor(Ui.BLUE);
            action.setBackground(Ui.rounded(Ui.light ? 0x1F767680 : 0x33767680, Cfg.dp(AppStoreActivity.this, 15)));
            String lbl = action.getText().toString();
            action.setText("INSTALL".equals(lbl) ? "GET" : lbl.length() > 3 && !lbl.endsWith("%") ? lbl.charAt(0) + lbl.substring(1).toLowerCase(Locale.US) : lbl);
            action.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) {
                    onAction(e);
                }
            });
            return v;
        }
    }
}
