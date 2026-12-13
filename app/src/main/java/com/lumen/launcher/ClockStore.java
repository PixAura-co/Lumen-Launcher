package com.lumen.launcher;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Alarms and timers: persistence in prefs and scheduling through AlarmManager. */
final class ClockStore {
    private ClockStore() {}

    static final String ACTION_FIRE = "com.lumen.launcher.CLOCK_FIRE";
    private static final String ALARMS = "clock_alarms";
    private static final String TIMERS = "clock_timers";

    static final class Alarm {
        String id;
        int hour;
        int min;
        int days;       // bit n set = day with Calendar.DAY_OF_WEEK == n + 1; 0 = one time
        String label = "";
        boolean on = true;
        boolean vib = true;
    }

    static final class Timer {
        String id;
        long endAt;
        long total;
        String label = "";
    }

    // ---------------------------------------------------------------- alarms

    static List<Alarm> alarms(Context c) {
        List<Alarm> out = new ArrayList<Alarm>();
        try {
            JSONArray a = new JSONArray(Cfg.str(c, ALARMS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Alarm x = new Alarm();
                x.id = o.getString("id");
                x.hour = o.optInt("h");
                x.min = o.optInt("m");
                x.days = o.optInt("d");
                x.label = o.optString("l", "");
                x.on = o.optBoolean("on", true);
                x.vib = o.optBoolean("v", true);
                out.add(x);
            }
        } catch (Throwable ignored) {
            // empty list
        }
        return out;
    }

    static void saveAlarms(Context c, List<Alarm> l) {
        JSONArray a = new JSONArray();
        try {
            for (Alarm x : l) {
                a.put(new JSONObject().put("id", x.id).put("h", x.hour).put("m", x.min).put("d", x.days).put("l", x.label)
                        .put("on", x.on).put("v", x.vib));
            }
        } catch (Throwable ignored) {
            // skip
        }
        Cfg.putStr(c, ALARMS, a.toString());
    }

    static String newId() {
        return Long.toHexString(System.nanoTime());
    }

    /** Next moment this alarm should ring, after now. */
    static long next(Alarm a) {
        Calendar now = Calendar.getInstance();
        for (int add = 0; add < 8; add++) {
            Calendar t = Calendar.getInstance();
            t.add(Calendar.DAY_OF_YEAR, add);
            t.set(Calendar.HOUR_OF_DAY, a.hour);
            t.set(Calendar.MINUTE, a.min);
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            if (t.getTimeInMillis() <= now.getTimeInMillis()) {
                continue;
            }
            if (a.days == 0 || (a.days & (1 << (t.get(Calendar.DAY_OF_WEEK) - 1))) != 0) {
                return t.getTimeInMillis();
            }
        }
        return now.getTimeInMillis() + 86400000L;
    }

    static PendingIntent pi(Context c, String id, String kind, String label) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(ACTION_FIRE).setData(Uri.parse("lumenclock://" + kind + "/" + id));
        i.putExtra("id", id).putExtra("kind", kind).putExtra("label", label == null ? "" : label);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void arm(Context c, String id, String kind, String label, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent p = pi(c, id, kind, label);
        try {
            am.setExact(AlarmManager.RTC_WAKEUP, at, p);
        } catch (Throwable t) {
            am.set(AlarmManager.RTC_WAKEUP, at, p);
        }
    }

    static void cancel(Context c, String id, String kind) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(pi(c, id, kind, ""));
    }

    static void schedule(Context c, Alarm a) {
        if (a.on) {
            arm(c, a.id, "alarm", a.label, next(a));
        } else {
            cancel(c, a.id, "alarm");
        }
    }

    static void rearmAll(Context c) {
        for (Alarm a : alarms(c)) {
            schedule(c, a);
        }
        long now = System.currentTimeMillis();
        for (Timer t : timers(c)) {
            if (t.endAt > now) {
                arm(c, t.id, "timer", t.label, t.endAt);
            }
        }
    }

    static String repeatText(int days) {
        if (days == 0) {
            return "Once";
        }
        if (days == 127) {
            return "Every day";
        }
        String[] n = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((days & (1 << i)) != 0) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(n[i]);
            }
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- timers

    static List<Timer> timers(Context c) {
        List<Timer> out = new ArrayList<Timer>();
        try {
            JSONArray a = new JSONArray(Cfg.str(c, TIMERS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Timer t = new Timer();
                t.id = o.getString("id");
                t.endAt = o.optLong("e");
                t.total = o.optLong("t");
                t.label = o.optString("l", "");
                out.add(t);
            }
        } catch (Throwable ignored) {
            // empty
        }
        return out;
    }

    static void saveTimers(Context c, List<Timer> l) {
        JSONArray a = new JSONArray();
        try {
            for (Timer t : l) {
                a.put(new JSONObject().put("id", t.id).put("e", t.endAt).put("t", t.total).put("l", t.label));
            }
        } catch (Throwable ignored) {
            // skip
        }
        Cfg.putStr(c, TIMERS, a.toString());
    }

    static void startTimer(Context c, long ms, String label) {
        Timer t = new Timer();
        t.id = newId();
        t.total = ms;
        t.endAt = System.currentTimeMillis() + ms;
        t.label = label;
        List<Timer> l = timers(c);
        l.add(t);
        saveTimers(c, l);
        arm(c, t.id, "timer", label, t.endAt);
    }

    static void removeTimer(Context c, String id) {
        List<Timer> l = timers(c);
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).id.equals(id)) {
                l.remove(i);
            }
        }
        saveTimers(c, l);
        cancel(c, id, "timer");
    }
}
