package com.lumen.launcher;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

/** Reminder storage (JSON in prefs) and alarm scheduling. */
class RemStore {
    static final String KEY = "rem_items";

    static JSONArray all(Context c) {
        try {
            return new JSONArray(Cfg.str(c, KEY, "[]"));
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    static void save(Context c, JSONArray a) {
        Cfg.putStr(c, KEY, a.toString());
    }

    static JSONObject add(Context c, String title, long when) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", System.currentTimeMillis());
            o.put("title", title);
            o.put("when", when);
            o.put("done", false);
            JSONArray a = all(c);
            a.put(o);
            save(c, a);
            arm(c, o);
        } catch (Throwable ignored) {
            // best effort
        }
        return o;
    }

    static void remove(Context c, long id) {
        JSONArray a = all(c);
        JSONArray n = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optLong("id") != id) {
                n.put(o);
            }
        }
        save(c, n);
        cancel(c, id);
    }

    static void setDone(Context c, long id, boolean done) {
        JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optLong("id") == id) {
                try {
                    o.put("done", done);
                } catch (Throwable ignored) {
                    // ignore
                }
                if (done) {
                    cancel(c, id);
                } else {
                    arm(c, o);
                }
            }
        }
        save(c, a);
    }

    private static PendingIntent pi(Context c, long id, String title, long when, int flag) {
        Intent i = new Intent(c, RemReceiver.class);
        i.setAction("com.lumen.launcher.REM_FIRE");
        i.setData(Uri.parse("lumenrem://" + id));
        i.putExtra("id", id);
        i.putExtra("title", title);
        i.putExtra("when", when);
        return PendingIntent.getBroadcast(c, 0, i, flag);
    }

    static void arm(Context c, JSONObject o) {
        try {
            long when = o.optLong("when");
            if (o.optBoolean("done") || when <= System.currentTimeMillis()) {
                return;
            }
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            am.setExact(AlarmManager.RTC_WAKEUP, when, pi(c, o.optLong("id"), o.optString("title"), when, PendingIntent.FLAG_UPDATE_CURRENT));
        } catch (Throwable ignored) {
            // best effort
        }
    }

    static void cancel(Context c, long id) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            am.cancel(pi(c, id, "", 0, PendingIntent.FLAG_UPDATE_CURRENT));
        } catch (Throwable ignored) {
            // best effort
        }
    }

    static void rearmAll(Context c) {
        JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) {
                arm(c, o);
            }
        }
    }
}
