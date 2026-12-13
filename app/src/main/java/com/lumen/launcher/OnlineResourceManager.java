package com.lumen.launcher;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.net.ssl.HttpsURLConnection;

/**
 * Everything that touches the network on demand: the debloat database, theme presets, icon packs and
 * wallpapers. Results are cached under filesDir so the launcher stays fully offline afterwards.
 * All requests go through open(), which enables TLS 1.2 plus the bundled ISRG roots on KitKat.
 */
final class OnlineResourceManager {
    private OnlineResourceManager() {}

    interface Callback {
        void done(boolean ok, String message);
    }

    static final class Preset {
        String name;
        String mode;
        Integer accent;
        String wallpaper;
        String iconpack;
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int MAX_JSON = 1024 * 1024;

    // ------------------------------------------------------------------ HTTP

    /** Opens a GET connection, following up to 5 redirects but never downgrading https to http. */
    static HttpURLConnection open(Context c, String url) throws IOException {
        String cur = url;
        boolean startedHttps = url.startsWith("https://");
        for (int i = 0; i < 6; i++) {
            URL u = new URL(cur);
            String proto = u.getProtocol();
            if (!"https".equals(proto) && !"http".equals(proto)) {
                throw new IOException("Unsupported URL scheme: " + proto);
            }
            if (startedHttps && !"https".equals(proto)) {
                throw new IOException("Refusing https to http redirect");
            }
            HttpURLConnection h = (HttpURLConnection) u.openConnection();
            if (h instanceof HttpsURLConnection) {
                try {
                    ((HttpsURLConnection) h).setSSLSocketFactory(Tls12SocketFactory.get(c));
                } catch (Exception e) {
                    throw new IOException("TLS setup failed: " + e.getMessage());
                }
            }
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            h.setRequestProperty("User-Agent", "LumenLauncher/1.0");
            int code = h.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = h.getHeaderField("Location");
                h.disconnect();
                if (loc == null) {
                    throw new IOException("Redirect without Location");
                }
                cur = new URL(u, loc).toString();
                continue;
            }
            if (code != 200) {
                h.disconnect();
                throw new IOException("HTTP " + code);
            }
            return h;
        }
        throw new IOException("Too many redirects");
    }

    static byte[] fetchBytes(Context c, String url, int maxBytes) throws IOException {
        HttpURLConnection h = open(c, url);
        try {
            InputStream in = h.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) {
                out.write(buf, 0, r);
                if (out.size() > maxBytes) {
                    throw new IOException("Response larger than " + (maxBytes / 1024) + " KB");
                }
            }
            return out.toByteArray();
        } finally {
            h.disconnect();
        }
    }

    static String fetchString(Context c, String url, int maxBytes) throws IOException {
        return new String(fetchBytes(c, url, maxBytes), "UTF-8");
    }

    private static void post(final Callback cb, final boolean ok, final String msg) {
        if (cb != null) {
            MAIN.post(new Runnable() {
                @Override public void run() {
                    cb.done(ok, msg);
                }
            });
        }
    }

    private static boolean validUrl(String url) {
        return url != null && (url.startsWith("https://") || url.startsWith("http://"));
    }

    // ------------------------------------------------------------------ bloat database

    static final String RAW = "https://raw.githubusercontent.com/PixAura-co/Lumen-Launcher/main/online/";
    static final String DEF_BLOAT = RAW + "bloat.json";
    static final String DEF_THEMES = RAW + "presets.json";
    static final String DEF_RELEASES = "https://api.github.com/repos/PixAura-co/Lumen-Launcher/releases/latest";

    static void syncBloat(final Context c, final Callback cb) {
        final String url = Cfg.str(c, Cfg.URL_BLOAT, DEF_BLOAT);
        if (!validUrl(url)) {
            post(cb, false, "Set the bloat database URL first (a raw GitHub JSON link)");
            return;
        }
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String json = fetchString(app, url, MAX_JSON);
                    Set<String> s = new HashSet<String>();
                    Set<String> ca = new HashSet<String>();
                    Set<String> n = new HashSet<String>();
                    BloatDatabase.parseOnline(json, s, ca, n);
                    writeFile(BloatDatabase.onlineFile(app), json.getBytes("UTF-8"));
                    BloatDatabase.reloadOnline(app);
                    post(cb, true, "Bloat database updated: " + s.size() + " safe, " + ca.size()
                            + " caution, " + n.size() + " protected");
                } catch (Throwable t) {
                    post(cb, false, "Sync failed: " + msg(t));
                }
            }
        }, "lumen-bloat-sync").start();
    }

    // ------------------------------------------------------------------ theme presets

    static File presetsFile(Context c) {
        return new File(c.getFilesDir(), "presets.json");
    }

    static List<Preset> cachedPresets(Context c) {
        File f = presetsFile(c);
        if (!f.isFile()) {
            return new ArrayList<Preset>();
        }
        try {
            return parsePresets(new String(readFile(f), "UTF-8"));
        } catch (Throwable t) {
            return new ArrayList<Preset>();
        }
    }

    static List<Preset> parsePresets(String json) throws Exception {
        List<Preset> out = new ArrayList<Preset>();
        JSONObject root = new JSONObject(json);
        JSONArray a = root.getJSONArray("presets");
        for (int i = 0; i < a.length() && i < 50; i++) {
            JSONObject o = a.getJSONObject(i);
            Preset p = new Preset();
            p.name = o.getString("name");
            p.mode = o.optString("mode", "");
            String acc = o.optString("accent", "");
            if (acc.matches("#[0-9A-Fa-f]{6}")) {
                p.accent = 0xFF000000 | Integer.parseInt(acc.substring(1), 16);
            }
            p.wallpaper = o.optString("wallpaper", "");
            p.iconpack = o.optString("iconpack", "");
            out.add(p);
        }
        return out;
    }

    static void syncPresets(final Context c, final Callback cb) {
        final String url = Cfg.str(c, Cfg.URL_THEMES, DEF_THEMES);
        if (!validUrl(url)) {
            post(cb, false, "Set the theme preset URL first");
            return;
        }
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String json = fetchString(app, url, MAX_JSON);
                    List<Preset> l = parsePresets(json);
                    writeFile(presetsFile(app), json.getBytes("UTF-8"));
                    post(cb, true, l.size() + " theme presets cached");
                } catch (Throwable t) {
                    post(cb, false, "Preset sync failed: " + msg(t));
                }
            }
        }, "lumen-preset-sync").start();
    }

    /** Applies the local parts immediately; wallpaper and icon pack download in the background. */
    static void applyPreset(final Context c, final Preset p, final Callback cb) {
        if ("ios".equalsIgnoreCase(p.mode)) {
            Cfg.setMode(c, 1);
        } else if ("stock".equalsIgnoreCase(p.mode) || "classic".equalsIgnoreCase(p.mode)) {
            Cfg.setMode(c, 0);
        }
        if (p.accent != null) {
            Cfg.sp(c).edit().putInt(Cfg.ACCENT, p.accent).apply();
        }
        if (validUrl(p.iconpack)) {
            downloadIconPack(c, p.iconpack, null);
        }
        if (validUrl(p.wallpaper)) {
            downloadWallpaper(c, p.wallpaper, cb);
        } else {
            post(cb, true, "Preset \"" + p.name + "\" applied");
        }
    }

    // ------------------------------------------------------------------ icon packs

    static List<String> installedIconPacks(Context c) {
        List<String> out = new ArrayList<String>();
        File[] dirs = new File(c.getFilesDir(), "iconpacks").listFiles();
        if (dirs != null) {
            for (File d : dirs) {
                if (d.isDirectory()) {
                    out.add(d.getName());
                }
            }
        }
        return out;
    }

    /**
     * Downloads a zip of PNGs named "&lt;package&gt;.png" into filesDir/iconpacks/&lt;name&gt;/.
     * Entry names are strictly validated (no paths, so no zip-slip) and size limits apply.
     */
    static void downloadIconPack(final Context c, final String url, final Callback cb) {
        if (!validUrl(url)) {
            post(cb, false, "Set the icon pack URL first (a .zip of PNG icons)");
            return;
        }
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                HttpURLConnection h = null;
                try {
                    String last = url.substring(url.lastIndexOf('/') + 1);
                    int q = last.indexOf('?');
                    if (q >= 0) {
                        last = last.substring(0, q);
                    }
                    String name = last.replaceAll("(?i)\\.zip$", "").replaceAll("[^A-Za-z0-9_-]", "");
                    if (name.length() == 0) {
                        name = "pack";
                    }
                    File dir = new File(new File(app.getFilesDir(), "iconpacks"), name);
                    dir.mkdirs();
                    h = open(app, url);
                    ZipInputStream zin = new ZipInputStream(h.getInputStream());
                    ZipEntry e;
                    int count = 0;
                    long total = 0;
                    byte[] buf = new byte[8192];
                    while ((e = zin.getNextEntry()) != null && count < 800) {
                        String en = e.getName();
                        if (e.isDirectory() || !en.matches("[A-Za-z0-9_.]{3,200}\\.png")) {
                            continue;
                        }
                        File out = new File(dir, en);
                        FileOutputStream fo = new FileOutputStream(out);
                        long size = 0;
                        int r;
                        try {
                            while ((r = zin.read(buf)) > 0) {
                                size += r;
                                total += r;
                                if (size > 256 * 1024 || total > 8 * 1024 * 1024) {
                                    throw new IOException("Icon pack exceeds size limits");
                                }
                                fo.write(buf, 0, r);
                            }
                        } finally {
                            fo.close();
                        }
                        count++;
                    }
                    if (count == 0) {
                        throw new IOException("No <package>.png files found in the zip");
                    }
                    Cfg.putStr(app, Cfg.ICON_PACK, name);
                    post(cb, true, "Icon pack \"" + name + "\" installed (" + count + " icons)");
                } catch (Throwable t) {
                    post(cb, false, "Icon pack failed: " + msg(t));
                } finally {
                    if (h != null) {
                        h.disconnect();
                    }
                }
            }
        }, "lumen-iconpack").start();
    }

    // ------------------------------------------------------------------ wallpaper

    static void downloadWallpaper(final Context c, final String url, final Callback cb) {
        if (!validUrl(url)) {
            post(cb, false, "Set the wallpaper URL first");
            return;
        }
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    byte[] data = fetchBytes(app, url, 6 * 1024 * 1024);
                    DisplayMetrics dm = app.getResources().getDisplayMetrics();
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    int s = 1;
                    while (o.outWidth / (s * 2) >= dm.widthPixels * 1.2f) {
                        s *= 2;
                    }
                    o = new BitmapFactory.Options();
                    o.inSampleSize = s;
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    if (b == null) {
                        throw new IOException("Not a decodable image");
                    }
                    writeFile(new File(app.getFilesDir(), "wallpaper.jpg"), data);
                    WallpaperManager.getInstance(app).setBitmap(b);
                    b.recycle();
                    post(cb, true, "Wallpaper applied");
                } catch (Throwable t) {
                    post(cb, false, "Wallpaper failed: " + msg(t));
                }
            }
        }, "lumen-wallpaper").start();
    }

    // ------------------------------------------------------------------ file helpers

    static void writeFile(File f, byte[] data) throws IOException {
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        FileOutputStream o = new FileOutputStream(tmp);
        try {
            o.write(data);
        } finally {
            o.close();
        }
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) {
                throw new IOException("Could not write " + f.getName());
            }
        }
    }

    static byte[] readFile(File f) throws IOException {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) {
                out.write(buf, 0, r);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    static String msg(Throwable t) {
        String m = t.getMessage();
        return m == null ? t.getClass().getSimpleName() : m;
    }
}
