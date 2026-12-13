package com.lumen.launcher;

import android.content.Context;
import android.database.Cursor;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** The phone's music library and the favourites list. */
final class MusicStore {
    private MusicStore() {}

    static List<MusicTrack> library(Context c) {
        List<MusicTrack> out = new ArrayList<MusicTrack>();
        Cursor q = null;
        try {
            q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID},
                    MediaStore.Audio.Media.IS_MUSIC + "=1", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE");
            if (q == null) {
                return out;
            }
            int min = Integer.parseInt(Cfg.str(c, "mus_minsec", "20")) * 1000;
            while (q.moveToNext()) {
                MusicTrack t = new MusicTrack();
                t.id = "l_" + q.getLong(0);
                t.title = q.getString(1) == null ? "Unknown" : q.getString(1);
                String ar = q.getString(2);
                t.artist = ar == null || ar.equals("<unknown>") ? "" : ar;
                t.album = q.getString(3) == null ? "" : q.getString(3);
                t.path = q.getString(4);
                t.durationMs = q.getLong(5);
                t.albumId = q.getLong(6);
                if (t.path != null && t.durationMs >= min && new java.io.File(t.path).exists()) {
                    out.add(t);
                }
            }
        } catch (Throwable ignored) {
            // no permission or provider
        } finally {
            if (q != null) {
                q.close();
            }
        }
        return out;
    }

    static List<MusicTrack> favs(Context c) {
        List<MusicTrack> out = new ArrayList<MusicTrack>();
        try {
            JSONArray a = new JSONArray(Cfg.str(c, "mus_favs", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                MusicTrack t = new MusicTrack();
                t.id = o.getString("id");
                t.title = o.optString("t");
                t.artist = o.optString("a");
                t.album = o.optString("al");
                t.path = o.optString("p", null);
                t.url = o.optString("u", null);
                t.art = o.optString("art", null);
                t.durationMs = o.optLong("d");
                t.online = o.optBoolean("o");
                out.add(t);
            }
        } catch (Throwable ignored) {
            // empty
        }
        return out;
    }

    static boolean isFav(Context c, MusicTrack t) {
        for (MusicTrack f : favs(c)) {
            if (f.id.equals(t.id)) {
                return true;
            }
        }
        return false;
    }

    static void toggleFav(Context c, MusicTrack t) {
        List<MusicTrack> l = favs(c);
        boolean removed = false;
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).id.equals(t.id)) {
                l.remove(i);
                removed = true;
            }
        }
        if (!removed) {
            l.add(0, t);
        }
        try {
            JSONArray a = new JSONArray();
            for (MusicTrack x : l) {
                JSONObject o = new JSONObject();
                o.put("id", x.id);
                o.put("t", x.title);
                o.put("a", x.artist);
                o.put("al", x.album);
                o.put("p", x.path);
                o.put("u", x.url);
                o.put("art", x.art);
                o.put("d", x.durationMs);
                o.put("o", x.online);
                a.put(o);
            }
            Cfg.putStr(c, "mus_favs", a.toString());
        } catch (Throwable ignored) {
            // best effort
        }
    }

    static String time(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }
}
