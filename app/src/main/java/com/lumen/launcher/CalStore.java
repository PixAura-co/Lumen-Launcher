package com.lumen.launcher;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Lumen Calendar events (own store, plus optional read of the phone's calendar) and reminders. */
final class CalStore {
    private CalStore() {}

    static final String KEY = "cal_events";
    static final String ACTION = "com.lumen.launcher.CAL_FIRE";

    static final class Ev {
        long id;
        String title = "";
        String note = "";
        long start;
        long end;
        boolean allDay;
        int remind = -1; // minutes before, -1 none
        int color = 0xFF0A84FF;
        boolean system;
    }

    static List<Ev> all(Context c) {
        List<Ev> out = new ArrayList<Ev>();
        try {
            JSONArray a = new JSONArray(Cfg.str(c, KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Ev e = new Ev();
                e.id = o.getLong("id");
                e.title = o.optString("t");
                e.note = o.optString("n");
                e.start = o.getLong("s");
                e.end = o.optLong("e", e.start + 3600000L);
                e.allDay = o.optBoolean("d");
                e.remind = o.optInt("r", -1);
                e.color = o.optInt("c", 0xFF0A84FF);
                out.add(e);
            }
        } catch (Throwable ignored) {
            // empty
        }
        return out;
    }

    private static void save(Context c, List<Ev> l) {
        try {
            JSONArray a = new JSONArray();
            for (Ev e : l) {
                if (e.system) {
                    continue;
                }
                JSONObject o = new JSONObject();
                o.put("id", e.id);
                o.put("t", e.title);
                o.put("n", e.note);
                o.put("s", e.start);
                o.put("e", e.end);
                o.put("d", e.allDay);
                o.put("r", e.remind);
                o.put("c", e.color);
                a.put(o);
            }
            Cfg.putStr(c, KEY, a.toString());
        } catch (Throwable ignored) {
            // best effort
        }
    }

    static void put(Context c, Ev e) {
        List<Ev> l = all(c);
        boolean found = false;
        if (e.id == 0) {
            e.id = System.currentTimeMillis();
        }
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id == e.id) {
                l.set(i, e);
                found = true;
            }
        }
        if (!found) {
            l.add(e);
        }
        save(c, l);
        arm(c, e);
    }

    static void remove(Context c, Ev e) {
        List<Ev> l = all(c);
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).id == e.id) {
                l.remove(i);
            }
        }
        save(c, l);
        cancel(c, e);
    }

    static long dayStart(long t) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(t);
        k.set(Calendar.HOUR_OF_DAY, 0);
        k.set(Calendar.MINUTE, 0);
        k.set(Calendar.SECOND, 0);
        k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    /** Events touching the given day, own plus (optionally) the phone's calendar, sorted by start. */
    static List<Ev> forDay(Context c, long day) {
        long a = dayStart(day);
        long b = a + 86400000L;
        List<Ev> out = new ArrayList<Ev>();
        for (Ev e : all(c)) {
            if (e.start < b && Math.max(e.end, e.start + 1) > a) {
                out.add(e);
            }
        }
        if (Cfg.bool(c, "cal_system", true)) {
            out.addAll(system(c, a, b));
        }
        Collections.sort(out, new Comparator<Ev>() {
            @Override public int compare(Ev x, Ev y) {
                return x.start < y.start ? -1 : (x.start > y.start ? 1 : 0);
            }
        });
        return out;
    }

    static boolean[] busy(Context c, int year, int month) {
        Calendar k = Calendar.getInstance();
        k.set(year, month, 1, 0, 0, 0);
        int n = k.getActualMaximum(Calendar.DAY_OF_MONTH);
        boolean[] r = new boolean[n + 1];
        for (int d = 1; d <= n; d++) {
            k.set(year, month, d, 12, 0, 0);
            r[d] = !forDay(c, k.getTimeInMillis()).isEmpty();
        }
        return r;
    }

    private static List<Ev> system(Context c, long a, long b) {
        List<Ev> out = new ArrayList<Ev>();
        Cursor q = null;
        try {
            Uri.Builder u = Uri.parse("content://com.android.calendar/instances/when").buildUpon();
            u.appendPath(String.valueOf(a));
            u.appendPath(String.valueOf(b));
            q = c.getContentResolver().query(u.build(), new String[]{"title", "begin", "end", "allDay", "event_id"}, null, null, null);
            if (q == null) {
                return out;
            }
            while (q.moveToNext()) {
                Ev e = new Ev();
                e.title = q.getString(0) == null ? "(No title)" : q.getString(0);
                e.start = q.getLong(1);
                e.end = q.getLong(2);
                e.allDay = q.getInt(3) == 1;
                e.id = -q.getLong(4);
                e.color = 0xFF34C759;
                e.system = true;
                out.add(e);
            }
        } catch (Throwable ignored) {
            // no calendar provider or no permission
        } finally {
            if (q != null) {
                q.close();
            }
        }
        return out;
    }

    private static PendingIntent pi(Context c, Ev e) {
        Intent i = new Intent(c, CalReceiver.class).setAction(ACTION).setData(Uri.parse("lumencal://event/" + e.id));
        i.putExtra("title", e.title);
        i.putExtra("when", e.start);
        i.putExtra("id", e.id);
        return PendingIntent.getBroadcast(c, (int) (e.id % 100000), i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void arm(Context c, Ev e) {
        cancel(c, e);
        if (e.remind < 0) {
            return;
        }
        long t = e.start - e.remind * 60000L;
        if (t < System.currentTimeMillis()) {
            return;
        }
        try {
            ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).setExact(AlarmManager.RTC_WAKEUP, t, pi(c, e));
        } catch (Throwable ignored) {
            // alarm refused
        }
    }

    static void cancel(Context c, Ev e) {
        try {
            ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c, e));
        } catch (Throwable ignored) {
            // nothing armed
        }
    }

    static void rearmAll(Context c) {
        for (Ev e : all(c)) {
            arm(c, e);
        }
    }
}
