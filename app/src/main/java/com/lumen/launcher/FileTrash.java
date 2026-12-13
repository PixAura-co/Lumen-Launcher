package com.lumen.launcher;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** In-app recycle bin: files are moved into a hidden .LumenTrash folder and tracked in preferences. */
final class FileTrash {
    private FileTrash() {}

    private static final String KEY = "files_trash_index";
    private static int seq = 0;

    static final class Entry {
        File file;          // where it lives now, inside the trash folder
        String original;    // where it came from
        long deleted;       // millis
    }

    static File dir() {
        return new File(Environment.getExternalStorageDirectory(), ".LumenTrash");
    }

    static boolean isInTrash(File f) {
        return FileOps.isInside(dir(), f);
    }

    private static String clean(String s) {
        return s.replace('\t', ' ').replace('\n', ' ');
    }

    private static void save(Context c, List<Entry> list) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : list) {
            sb.append(clean(e.file.getName())).append('\t').append(clean(e.original)).append('\t')
                    .append(e.deleted).append('\n');
        }
        Cfg.putStr(c, KEY, sb.toString());
    }

    static synchronized List<Entry> list(Context c) {
        ArrayList<Entry> out = new ArrayList<Entry>();
        String raw = Cfg.str(c, KEY, "");
        boolean changed = false;
        File d = dir();
        for (String line : raw.split("\n")) {
            if (line.length() == 0) {
                continue;
            }
            String[] p = line.split("\t", 3);
            if (p.length < 3) {
                changed = true;
                continue;
            }
            File f = new File(d, p[0]);
            if (!f.exists()) {
                changed = true;
                continue;
            }
            Entry e = new Entry();
            e.file = f;
            e.original = p[1];
            try {
                e.deleted = Long.parseLong(p[2].trim());
            } catch (NumberFormatException nfe) {
                e.deleted = f.lastModified();
            }
            out.add(e);
        }
        if (changed) {
            save(c, out);
        }
        return out;
    }

    static synchronized boolean trash(Context c, File f) {
        File d = dir();
        if (!d.exists() && !d.mkdirs()) {
            return false;
        }
        File nomedia = new File(d, ".nomedia");
        if (!nomedia.exists()) {
            try {
                nomedia.createNewFile();
            } catch (IOException ignored) {
                // not fatal
            }
        }
        long now = System.currentTimeMillis();
        File dest = new File(d, now + "_" + (seq++) + "_" + f.getName());
        boolean ok = f.renameTo(dest);
        if (!ok) {
            try {
                FileOps.copyTree(f, dest, new FileOps.Job(), new byte[65536]);
                ok = FileOps.deleteTree(f);
            } catch (IOException ioe) {
                FileOps.deleteTree(dest);
                return false;
            }
        }
        if (ok) {
            List<Entry> all = list(c);
            Entry e = new Entry();
            e.file = dest;
            e.original = f.getAbsolutePath();
            e.deleted = now;
            all.add(e);
            save(c, all);
        }
        return ok;
    }

    /** Moves the item back; returns the restored file or null on failure. */
    static synchronized File restore(Context c, Entry e) {
        File target = new File(e.original);
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        if (target.exists() && parent != null) {
            target = FileOps.uniqueFile(parent, target.getName());
        }
        boolean ok = e.file.renameTo(target);
        if (!ok) {
            try {
                FileOps.copyTree(e.file, target, new FileOps.Job(), new byte[65536]);
                ok = FileOps.deleteTree(e.file);
            } catch (IOException ioe) {
                FileOps.deleteTree(target);
                return null;
            }
        }
        if (ok) {
            remove(c, e);
            return target;
        }
        return null;
    }

    private static void remove(Context c, Entry gone) {
        List<Entry> all = list(c);
        ArrayList<Entry> keep = new ArrayList<Entry>();
        for (Entry x : all) {
            if (!x.file.equals(gone.file)) {
                keep.add(x);
            }
        }
        save(c, keep);
    }

    static synchronized void deleteForever(Context c, Entry e) {
        FileOps.deleteTree(e.file);
        remove(c, e);
    }

    static synchronized void empty(Context c) {
        List<Entry> all = list(c);
        for (Entry e : all) {
            FileOps.deleteTree(e.file);
        }
        File[] left = dir().listFiles();
        if (left != null) {
            for (File f : left) {
                if (!f.getName().equals(".nomedia")) {
                    FileOps.deleteTree(f);
                }
            }
        }
        Cfg.putStr(c, KEY, "");
    }

    /** Permanently removes items older than the given number of days. Returns how many were purged. */
    static synchronized int purge(Context c, int days) {
        if (days <= 0) {
            return 0;
        }
        long cutoff = System.currentTimeMillis() - days * 86400000L;
        List<Entry> all = list(c);
        ArrayList<Entry> keep = new ArrayList<Entry>();
        int n = 0;
        for (Entry e : all) {
            if (e.deleted < cutoff) {
                FileOps.deleteTree(e.file);
                n++;
            } else {
                keep.add(e);
            }
        }
        if (n > 0) {
            save(c, keep);
        }
        return n;
    }

    static synchronized long totalSize(Context c) {
        long s = 0;
        for (Entry e : list(c)) {
            s += FileOps.treeSize(e.file);
        }
        return s;
    }
}
