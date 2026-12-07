package com.lumen.launcher;

import android.content.Context;
import android.os.Environment;

import java.io.File;

/**
 * Real storage cleaner using only what KitKat allows: with the storage permission an app may delete files in any
 * other app's cache folder on shared storage (Android/data/*&#47;cache), plus thumbnail caches and temp files.
 * Private /data/data caches need a system permission, so those are left to the apps themselves.
 */
final class StorageCleaner {
    private StorageCleaner() {}

    static final class Result {
        long bytes;
        int files;
    }

    /** @param delete false to only measure. */
    static Result run(Context c, boolean delete) {
        Result r = new Result();
        File root = Environment.getExternalStorageDirectory();
        if (root == null) {
            return r;
        }
        File data = new File(root, "Android/data");
        File[] pkgs = data.listFiles();
        if (pkgs != null) {
            for (File p : pkgs) {
                walk(new File(p, "cache"), delete, r, true);
            }
        }
        walk(new File(root, "DCIM/.thumbnails"), delete, r, true);
        walk(c.getCacheDir(), delete, r, true);
        File ext = c.getExternalCacheDir();
        if (ext != null) {
            walk(ext, delete, r, true);
        }
        return r;
    }

    private static void walk(File f, boolean delete, Result r, boolean keepRoot) {
        if (f == null || !f.exists()) {
            return;
        }
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                walk(k, delete, r, false);
            }
        }
        if (f.isFile()) {
            r.bytes += f.length();
            r.files++;
            if (delete) {
                f.delete();
            }
        } else if (delete && !keepRoot) {
            f.delete();
        }
    }

    static String human(long b) {
        if (b < 1024) {
            return b + " B";
        }
        if (b < 1024 * 1024) {
            return (b / 1024) + " KB";
        }
        return String.format(java.util.Locale.US, "%.1f MB", b / 1048576f);
    }

    static long freeBytes() {
        File root = Environment.getExternalStorageDirectory();
        return root == null ? 0 : root.getUsableSpace();
    }

    static long totalBytes() {
        File root = Environment.getExternalStorageDirectory();
        return root == null ? 0 : root.getTotalSpace();
    }
}
