package com.lumen.launcher;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Photo and video queries for Lumen Gallery, plus favourites. */
final class GalleryStore {
    private GalleryStore() {}

    static final class Pic {
        long id;
        String path;
        String album;
        long taken;
        long size;
        int w;
        int h;
        boolean video;
    }

    static List<Pic> load(Context c, boolean videos) {
        List<Pic> out = new ArrayList<Pic>();
        query(c.getContentResolver(), MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, out);
        if (videos) {
            query(c.getContentResolver(), MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, out);
        }
        final boolean newest = !Cfg.str(c, "gal_sort", "new").equals("old");
        java.util.Collections.sort(out, new java.util.Comparator<Pic>() {
            @Override public int compare(Pic a, Pic b) {
                int r = a.taken < b.taken ? -1 : (a.taken > b.taken ? 1 : 0);
                return newest ? -r : r;
            }
        });
        return out;
    }

    private static void query(ContentResolver cr, Uri uri, boolean video, List<Pic> out) {
        Cursor q = null;
        try {
            String[] cols = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_ADDED, video ? MediaStore.Video.Media.BUCKET_DISPLAY_NAME : MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                    video ? MediaStore.Video.Media.DATE_TAKEN : MediaStore.Images.Media.DATE_TAKEN};
            q = cr.query(uri, cols, null, null, null);
            if (q == null) {
                return;
            }
            while (q.moveToNext()) {
                Pic p = new Pic();
                p.id = q.getLong(0);
                p.path = q.getString(1);
                p.size = q.getLong(2);
                p.album = q.getString(4) == null ? "Other" : q.getString(4);
                long taken = q.getLong(5);
                p.taken = taken > 0 ? taken : q.getLong(3) * 1000L;
                p.video = video;
                if (p.path != null && new java.io.File(p.path).exists()) {
                    out.add(p);
                }
            }
        } catch (Throwable ignored) {
            // no storage permission or no media provider
        } finally {
            if (q != null) {
                q.close();
            }
        }
    }

    static Set<String> favs(Context c) {
        return new HashSet<String>(Cfg.set(c, "gal_fav"));
    }

    static boolean isFav(Context c, Pic p) {
        return favs(c).contains(p.path);
    }

    static void toggleFav(Context c, Pic p) {
        Set<String> f = favs(c);
        if (!f.remove(p.path)) {
            f.add(p.path);
        }
        Cfg.putSet(c, "gal_fav", f);
    }

    static boolean delete(Context c, Pic p) {
        try {
            boolean ok = new java.io.File(p.path).delete();
            Uri base = p.video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            c.getContentResolver().delete(base, MediaStore.MediaColumns._ID + "=?", new String[]{String.valueOf(p.id)});
            Set<String> f = favs(c);
            if (f.remove(p.path)) {
                Cfg.putSet(c, "gal_fav", f);
            }
            return ok;
        } catch (Throwable t) {
            return false;
        }
    }
}
