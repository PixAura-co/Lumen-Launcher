package com.lumen.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;

/** Online songs (Audius, free and full length), downloads and artwork over TLS 1.2 so it works on Android 4.4. */
final class MusicNet {
    private MusicNet() {}

    private static final String API = "https://api.audius.co/v1/";
    private static final String APP = "app_name=LumenOS";

    static HttpURLConnection open(Context c, String url) throws Exception {
        String u = url;
        for (int i = 0; i < 6; i++) {
            HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
            if (h instanceof HttpsURLConnection) {
                ((HttpsURLConnection) h).setSSLSocketFactory(Tls12SocketFactory.get(c));
            }
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            h.setRequestProperty("User-Agent", "LumenOS-Music/1.0");
            int code = h.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = h.getHeaderField("Location");
                h.disconnect();
                if (loc == null) {
                    throw new Exception("redirect");
                }
                u = new URL(new URL(u), loc).toString();
                continue;
            }
            if (code != 200) {
                h.disconnect();
                throw new Exception("HTTP " + code);
            }
            return h;
        }
        throw new Exception("too many redirects");
    }

    static String getText(Context c, String url) throws Exception {
        HttpURLConnection h = open(c, url);
        try {
            InputStream in = h.getInputStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                b.write(buf, 0, n);
            }
            return b.toString("UTF-8");
        } finally {
            h.disconnect();
        }
    }

    static List<MusicTrack> search(Context c, String q) throws Exception {
        String url = q == null || q.length() == 0 ? API + "tracks/trending?" + APP + "&limit=40"
                : API + "tracks/search?query=" + java.net.URLEncoder.encode(q, "UTF-8") + "&" + APP + "&limit=40";
        return parse(getText(c, url));
    }

    private static List<MusicTrack> parse(String json) throws Exception {
        List<MusicTrack> out = new ArrayList<MusicTrack>();
        JSONArray a = new JSONObject(json).getJSONArray("data");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            MusicTrack t = new MusicTrack();
            t.id = "au_" + o.getString("id");
            t.title = o.optString("title", "Untitled");
            JSONObject u = o.optJSONObject("user");
            t.artist = u == null ? "" : u.optString("name");
            t.durationMs = o.optLong("duration") * 1000L;
            JSONObject ar = o.optJSONObject("artwork");
            t.art = ar == null ? null : ar.optString("480x480", ar.optString("150x150", null));
            JSONObject st = o.optJSONObject("stream");
            String su = st == null ? null : st.optString("url", null);
            t.url = su != null && su.length() > 0 && !"null".equals(su) ? su : API + "tracks/" + o.getString("id") + "/stream?" + APP;
            t.online = true;
            out.add(t);
        }
        return out;
    }

    /** Local file for an online track: the cache copy (downloaded on demand). Calls back progress 0..100. */
    static File fetch(Context c, MusicTrack t, boolean keep, ProgressCb cb) throws Exception {
        File dir = keep ? new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC), "Lumen") : new File(c.getCacheDir(), "music");
        dir.mkdirs();
        String name = (keep ? t.title.replaceAll("[^\\p{L}\\p{N} ._-]", "") + " - " + t.artist.replaceAll("[^\\p{L}\\p{N} ._-]", "") : t.id) + ".mp3";
        File f = new File(dir, name);
        if (f.exists() && f.length() > 1024) {
            return f;
        }
        File part = new File(dir, name + ".part");
        HttpURLConnection h = open(c, t.url);
        try {
            long total = h.getContentLength();
            InputStream in = h.getInputStream();
            FileOutputStream out = new FileOutputStream(part);
            byte[] buf = new byte[16384];
            long got = 0;
            int n;
            int lastPct = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                got += n;
                if (cb != null && total > 0) {
                    int pct = (int) (got * 100 / total);
                    if (pct != lastPct) {
                        lastPct = pct;
                        cb.progress(pct);
                    }
                }
            }
            out.close();
        } finally {
            h.disconnect();
        }
        if (!part.renameTo(f)) {
            throw new Exception("rename failed");
        }
        if (keep) {
            android.media.MediaScannerConnection.scanFile(c, new String[]{f.getAbsolutePath()}, null, null);
        }
        return f;
    }

    interface ProgressCb {
        void progress(int pct);
    }

    static Bitmap bitmap(Context c, String url) {
        try {
            HttpURLConnection h = open(c, url);
            try {
                return BitmapFactory.decodeStream(h.getInputStream());
            } finally {
                h.disconnect();
            }
        } catch (Throwable t) {
            return null;
        }
    }
}
