package com.lumen.launcher;

import android.content.Context;
import android.os.Build;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Streams F-Droid style index-v1.json (tens of MB) with android.util.JsonReader so the whole document is
 * never held in memory, and keeps only the best API-19-compatible APK per package. The same reader also
 * understands the small Lumen catalog format used for GitHub-hosted catalogs:
 *   {"apps":[{"package":"..","name":"..","summary":"..","version":"..","versionCode":1,
 *             "url":"https://..apk","sha256":"hex","minSdk":19,"size":123}]}
 * Filtering is applied while parsing: minSdkVersion above 19, a maxSdkVersion below 19, and native code that
 * this CPU cannot run are all dropped, so every listed app is installable on Android 4.4.4.
 */
final class StoreIndex {
    private StoreIndex() {}

    static final int TARGET_SDK = 19;
    static final String FDROID_BASE = "https://f-droid.org/repo";
    static final String IZZY_BASE = "https://apt.izzysoft.de/fdroid/repo";

    static final class Entry {
        String pkg;
        String name;
        String summary;
        String version = "";
        String url;
        String sha256;
        long versionCode;
        long size;
        int minSdk = 1;
    }

    interface Progress {
        void on(String message);
    }

    static File cacheFile(Context c, String id) {
        return new File(c.getFilesDir(), "store_" + id + ".json");
    }

    static List<Entry> loadCache(Context c, String id) {
        File f = cacheFile(c, id);
        if (!f.isFile()) {
            return null;
        }
        try {
            InputStream in = new FileInputStream(f);
            try {
                return parse(in, null, null);
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** Downloads, filters and caches an index. Call from a worker thread. */
    static List<Entry> refresh(Context c, String id, String indexUrl, String repoBase, Progress p) throws IOException {
        HttpURLConnection h = OnlineResourceManager.open(c, indexUrl);
        List<Entry> list;
        try {
            list = parse(h.getInputStream(), repoBase, p);
        } finally {
            h.disconnect();
        }
        writeCache(cacheFile(c, id), list);
        return list;
    }

    private static final class Counting extends FilterInputStream {
        long count;

        Counting(InputStream in) {
            super(in);
        }

        @Override public int read() throws IOException {
            int b = super.read();
            if (b >= 0) {
                count++;
            }
            return b;
        }

        @Override public int read(byte[] buf, int off, int len) throws IOException {
            int n = super.read(buf, off, len);
            if (n > 0) {
                count += n;
            }
            return n;
        }
    }

    static List<Entry> parse(InputStream raw, String repoBase, Progress p) throws IOException {
        Counting counting = new Counting(raw);
        JsonReader r = new JsonReader(new InputStreamReader(counting, "UTF-8"));
        Map<String, String[]> meta = new HashMap<String, String[]>();
        List<Entry> out = new ArrayList<Entry>();
        Set<String> abis = supportedAbis();
        try {
            if (r.peek() == JsonToken.BEGIN_ARRAY) {
                readApps(r, meta, out, p, counting);
            } else {
                r.beginObject();
                while (r.hasNext()) {
                    String n = r.nextName();
                    if ("apps".equals(n)) {
                        readApps(r, meta, out, p, counting);
                    } else if ("packages".equals(n) && repoBase != null) {
                        readPackages(r, meta, repoBase, out, abis, p, counting);
                    } else {
                        r.skipValue();
                    }
                }
                r.endObject();
            }
        } catch (IllegalStateException e) {
            throw new IOException("Unexpected index format: " + e.getMessage());
        } finally {
            r.close();
        }
        Collections.sort(out, new Comparator<Entry>() {
            @Override public int compare(Entry a, Entry b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return out;
    }

    private static Set<String> supportedAbis() {
        Set<String> s = new HashSet<String>();
        if (Build.CPU_ABI != null) {
            s.add(Build.CPU_ABI);
        }
        if (Build.CPU_ABI2 != null && Build.CPU_ABI2.length() > 0) {
            s.add(Build.CPU_ABI2);
        }
        return s;
    }

    private static String str(JsonReader r) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.STRING || t == JsonToken.NUMBER) {
            return r.nextString();
        }
        r.skipValue();
        return null;
    }

    private static long lng(JsonReader r) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.NUMBER) {
            return r.nextLong();
        }
        if (t == JsonToken.STRING) {
            try {
                return Long.parseLong(r.nextString().trim());
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        r.skipValue();
        return 0;
    }

    private static String clip(String s, int max) {
        if (s == null) {
            return null;
        }
        s = s.replace('\n', ' ').trim();
        return s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }

    private static boolean httpUrl(String u) {
        return u != null && (u.startsWith("https://") || u.startsWith("http://"));
    }

    private static boolean safeApkName(String n) {
        return n != null && n.matches("[A-Za-z0-9_.+\\-]{1,200}\\.apk");
    }

    private static boolean safePkg(String p) {
        return p != null && p.matches("[A-Za-z0-9_.]{1,200}");
    }

    private static void readApps(JsonReader r, Map<String, String[]> meta, List<Entry> out, Progress p, Counting c)
            throws IOException {
        r.beginArray();
        int n = 0;
        while (r.hasNext()) {
            String pkg = null;
            String name = null;
            String summary = null;
            String url = null;
            String sha = null;
            String version = null;
            long vc = 0;
            long size = 0;
            long minSdk = 1;
            r.beginObject();
            while (r.hasNext()) {
                String k = r.nextName();
                if ("packageName".equals(k) || "package".equals(k)) {
                    pkg = str(r);
                } else if ("name".equals(k)) {
                    name = str(r);
                } else if ("summary".equals(k)) {
                    summary = str(r);
                } else if ("url".equals(k)) {
                    url = str(r);
                } else if ("sha256".equals(k)) {
                    sha = str(r);
                } else if ("version".equals(k) || "versionName".equals(k)) {
                    version = str(r);
                } else if ("versionCode".equals(k)) {
                    vc = lng(r);
                } else if ("minSdk".equals(k) || "minSdkVersion".equals(k)) {
                    minSdk = lng(r);
                } else if ("size".equals(k)) {
                    size = lng(r);
                } else {
                    r.skipValue();
                }
            }
            r.endObject();
            if (!safePkg(pkg)) {
                continue;
            }
            if (url == null) {
                meta.put(pkg, new String[]{clip(name, 80), clip(summary, 140)});
            } else if (httpUrl(url) && minSdk <= TARGET_SDK) {
                Entry e = new Entry();
                e.pkg = pkg;
                e.name = name == null ? pkg : clip(name, 80);
                e.summary = clip(summary, 140);
                e.version = version == null ? "" : version;
                e.versionCode = vc;
                e.url = url;
                e.sha256 = sha != null && sha.matches("[0-9A-Fa-f]{64}") ? sha.toLowerCase() : null;
                e.minSdk = (int) minSdk;
                e.size = size;
                out.add(e);
            }
            if (p != null && ++n % 400 == 0) {
                p.on("Reading app list: " + n + " apps, " + (c.count / 1048576) + " MB");
            }
        }
        r.endArray();
    }

    private static void readPackages(JsonReader r, Map<String, String[]> meta, String base, List<Entry> out,
                                     Set<String> abis, Progress p, Counting c) throws IOException {
        r.beginObject();
        int n = 0;
        int kept = 0;
        while (r.hasNext()) {
            String pkg = r.nextName();
            Entry best = null;
            if (r.peek() != JsonToken.BEGIN_ARRAY) {
                r.skipValue();
                continue;
            }
            r.beginArray();
            while (r.hasNext()) {
                String apk = null;
                String hash = null;
                String hashType = null;
                String vn = null;
                long vc = 0;
                long size = 0;
                long min = 1;
                long max = 0;
                List<String> nat = null;
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if ("apkName".equals(k)) {
                        apk = str(r);
                    } else if ("versionCode".equals(k)) {
                        vc = lng(r);
                    } else if ("versionName".equals(k)) {
                        vn = str(r);
                    } else if ("hash".equals(k)) {
                        hash = str(r);
                    } else if ("hashType".equals(k)) {
                        hashType = str(r);
                    } else if ("minSdkVersion".equals(k)) {
                        min = lng(r);
                    } else if ("maxSdkVersion".equals(k)) {
                        max = lng(r);
                    } else if ("size".equals(k)) {
                        size = lng(r);
                    } else if ("nativecode".equals(k) && r.peek() == JsonToken.BEGIN_ARRAY) {
                        nat = new ArrayList<String>();
                        r.beginArray();
                        while (r.hasNext()) {
                            String a = str(r);
                            if (a != null) {
                                nat.add(a);
                            }
                        }
                        r.endArray();
                    } else {
                        r.skipValue();
                    }
                }
                r.endObject();

                if (!safeApkName(apk) || min > TARGET_SDK || (max != 0 && max < TARGET_SDK)) {
                    continue;
                }
                if (!abiOk(nat, abis)) {
                    continue;
                }
                // Only verifiable downloads are offered from index repositories.
                if (hash == null || !"sha256".equalsIgnoreCase(hashType) || !hash.matches("[0-9A-Fa-f]{64}")) {
                    continue;
                }
                if (best == null || vc > best.versionCode) {
                    Entry e = new Entry();
                    e.url = base + "/" + apk;
                    e.sha256 = hash.toLowerCase();
                    e.versionCode = vc;
                    e.version = vn == null ? "" : vn;
                    e.size = size;
                    e.minSdk = (int) min;
                    best = e;
                }
            }
            r.endArray();
            if (best != null && safePkg(pkg)) {
                String[] m = meta.get(pkg);
                best.pkg = pkg;
                best.name = m != null && m[0] != null ? m[0] : pkg;
                best.summary = m != null ? m[1] : null;
                out.add(best);
                kept++;
            }
            if (p != null && ++n % 300 == 0) {
                p.on("Filtering for Android 4.4: " + kept + " compatible of " + n + " apps, "
                        + (c.count / 1048576) + " MB read");
            }
        }
        r.endObject();
    }

    private static boolean abiOk(List<String> nat, Set<String> abis) {
        if (nat == null || nat.isEmpty()) {
            return true;
        }
        for (String a : nat) {
            if (abis.contains(a)) {
                return true;
            }
        }
        return false;
    }

    private static void writeCache(File f, List<Entry> list) throws IOException {
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        JsonWriter w = new JsonWriter(new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8"));
        try {
            w.beginObject();
            w.name("apps");
            w.beginArray();
            for (Entry e : list) {
                w.beginObject();
                w.name("package").value(e.pkg);
                w.name("name").value(e.name);
                if (e.summary != null) {
                    w.name("summary").value(e.summary);
                }
                w.name("version").value(e.version);
                w.name("versionCode").value(e.versionCode);
                w.name("url").value(e.url);
                if (e.sha256 != null) {
                    w.name("sha256").value(e.sha256);
                }
                w.name("minSdk").value((long) e.minSdk);
                w.name("size").value(e.size);
                w.endObject();
            }
            w.endArray();
            w.endObject();
        } finally {
            w.close();
        }
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) {
                throw new IOException("Could not write the store cache");
            }
        }
    }
}
