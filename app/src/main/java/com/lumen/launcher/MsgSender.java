package com.lumen.launcher;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** SIM discovery (Android 5.1+ only; older phones simply send on the default SIM). */
final class MsgSim {
    private MsgSim() {}

    static final class Sim {
        int subId;
        String label;
    }

    static List<Sim> list(Context c) {
        List<Sim> out = new ArrayList<Sim>();
        if (Build.VERSION.SDK_INT >= 22) {
            try {
                SubscriptionManager sm = SubscriptionManager.from(c);
                List<SubscriptionInfo> l = sm.getActiveSubscriptionInfoList();
                if (l != null) {
                    for (SubscriptionInfo i : l) {
                        Sim s = new Sim();
                        s.subId = i.getSubscriptionId();
                        CharSequence n = i.getDisplayName();
                        s.label = "SIM " + (i.getSimSlotIndex() + 1) + (n != null && n.length() > 0 ? " - " + n : "");
                        out.add(s);
                    }
                }
            } catch (Throwable ignored) {
                // no permission or no telephony
            }
        }
        return out;
    }

    static SmsManager manager(int subId) {
        if (subId >= 0 && Build.VERSION.SDK_INT >= 22) {
            try {
                return SmsManager.getSmsManagerForSubscriptionId(subId);
            } catch (Throwable ignored) {
                // fall back to the default SIM
            }
        }
        return SmsManager.getDefault();
    }
}

/** Sends texts and keeps the stored copy (provider when we are the default app, local store otherwise) up to date. */
final class MsgSender {
    private MsgSender() {}

    static void poke(Context c) {
        try {
            c.getContentResolver().notifyChange(MsgStore.SMS, null);
        } catch (Throwable ignored) {
            // nobody listening
        }
    }

    /** Sends one message (split into parts when long). Returns the stored id, or 0 when nothing could be recorded. */
    static long send(Context c, String address, String body, int subId) {
        String to = address == null ? "" : address.trim();
        if (to.length() == 0 || body == null || body.length() == 0) {
            return 0;
        }
        long now = System.currentTimeMillis();
        long mid = 0;
        if (MsgStore.isDefault(c)) {
            mid = MsgStore.insertOut(c, to, body, now, 4);
        }
        if (mid == 0) {
            long row = MsgLocalDb.get(c).insert(to, body, now, 4, 32);
            mid = row > 0 ? -row : 0;
        }
        try {
            SmsManager sm = MsgSim.manager(subId);
            ArrayList<String> parts = sm.divideMessage(body);
            ArrayList<PendingIntent> sent = new ArrayList<PendingIntent>();
            ArrayList<PendingIntent> dlv = MsgPrefs.dlr(c) ? new ArrayList<PendingIntent>() : null;
            for (int i = 0; i < parts.size(); i++) {
                sent.add(status(c, SmsStatusReceiver.ACTION_SENT, mid, i, parts.size()));
                if (dlv != null) {
                    dlv.add(status(c, SmsStatusReceiver.ACTION_DELIVERED, mid, i, parts.size()));
                }
            }
            sm.sendMultipartTextMessage(to, null, parts, sent, dlv);
        } catch (Throwable t) {
            MsgStore.setType(c, mid, 5);
            MsgStore.setStatus(c, mid, 64);
        }
        poke(c);
        return mid;
    }

    private static PendingIntent status(Context c, String action, long mid, int part, int parts) {
        Intent i = new Intent(c, SmsStatusReceiver.class);
        i.setAction(action);
        i.setData(Uri.parse("lumensms://" + (SmsStatusReceiver.ACTION_SENT.equals(action) ? "sent" : "dlv") + "/" + mid + "/" + part));
        i.putExtra("mid", mid);
        i.putExtra("part", part);
        i.putExtra("parts", parts);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }
}

/** Scheduled messages: a JSON list in preferences plus one AlarmManager alarm per entry. */
final class MsgSched {
    private MsgSched() {}

    static JSONArray list(Context c) {
        try {
            return new JSONArray(Cfg.str(c, MsgPrefs.SCHEDULED, "[]"));
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    private static void save(Context c, JSONArray a) {
        Cfg.putStr(c, MsgPrefs.SCHEDULED, a.toString());
    }

    static void add(Context c, String address, String body, int sub, long when) {
        JSONArray a = list(c);
        long id = System.currentTimeMillis();
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("a", address);
            o.put("b", body);
            o.put("s", sub);
            o.put("w", when);
            a.put(o);
        } catch (Throwable ignored) {
            return;
        }
        save(c, a);
        arm(c, id, when);
    }

    private static PendingIntent pi(Context c, long id) {
        Intent i = new Intent(c, SmsScheduleReceiver.class);
        i.setAction(SmsScheduleReceiver.ACTION);
        i.setData(Uri.parse("lumensms://sched/" + id));
        i.putExtra("id", id);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void arm(Context c, long id, long when) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        try {
            am.setExact(AlarmManager.RTC_WAKEUP, when, pi(c, id));
        } catch (Throwable t) {
            am.set(AlarmManager.RTC_WAKEUP, when, pi(c, id));
        }
    }

    static void cancel(Context c, long id) {
        JSONArray a = list(c);
        JSONArray keep = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optLong("id") != id) {
                keep.put(o);
            }
        }
        save(c, keep);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(pi(c, id));
        }
    }

    /** Sends the entry now and forgets it. */
    static void fire(Context c, long id) {
        JSONArray a = list(c);
        JSONObject hit = null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optLong("id") == id) {
                hit = o;
                break;
            }
        }
        if (hit == null) {
            return;
        }
        cancel(c, id);
        MsgSender.send(c, hit.optString("a"), hit.optString("b"), hit.optInt("s", -1));
    }

    static void rearmAll(Context c) {
        JSONArray a = list(c);
        long min = System.currentTimeMillis() + 5000L;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) {
                arm(c, o.optLong("id"), Math.max(o.optLong("w"), min));
            }
        }
    }
}

/** Builds the new-message notification, honouring the mute, spam and preview settings. */
final class MsgNotify {
    private MsgNotify() {}

    /** Set by MessageThreadActivity while it is on screen so we do not notify about the chat being read. */
    static volatile String visibleKey = "";

    private static int idFor(String address) {
        return 7000 + (MsgStore.norm(address).hashCode() & 0xFFFF);
    }

    static void cancel(Context c, String address) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.cancel(idFor(address));
        } catch (Throwable ignored) {
            // nothing to cancel
        }
    }

    static void incoming(Context c, String address, String body, long date) {
        if (!MsgPrefs.notif(c)) {
            return;
        }
        String nk = MsgStore.norm(address);
        if (nk.equals(visibleKey) || MsgPrefs.in(c, MsgPrefs.MUTED, "a" + nk)) {
            return;
        }
        String name = MsgContacts.lookup(c, address);
        if (MsgPrefs.spam(c) && MsgClassify.category(address, body, name != null) == 2) {
            return;
        }
        boolean prev = MsgPrefs.preview(c);
        boolean lockAware = Build.VERSION.SDK_INT >= 21;
        String text = (prev || lockAware) ? body : "New message";
        try {
            Notification.Builder b = new Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.stat_notify_chat);
            b.setContentTitle(name != null ? name : address);
            b.setContentText(text);
            b.setStyle(new Notification.BigTextStyle().bigText(text));
            b.setWhen(date);
            b.setAutoCancel(true);
            b.setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_LIGHTS);
            if (lockAware) {
                b.setVisibility(prev ? Notification.VISIBILITY_PUBLIC : Notification.VISIBILITY_PRIVATE);
                if (!prev) {
                    Notification.Builder pb = new Notification.Builder(c);
                    pb.setSmallIcon(android.R.drawable.stat_notify_chat);
                    pb.setContentTitle("Lumen Messages");
                    pb.setContentText("New message");
                    b.setPublicVersion(pb.build());
                }
            }
            Intent open = new Intent(c, MessageThreadActivity.class);
            open.putExtra("address", address);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            b.setContentIntent(PendingIntent.getActivity(c, idFor(address), open, PendingIntent.FLAG_UPDATE_CURRENT));
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(idFor(address), b.build());
        } catch (Throwable ignored) {
            // notifications are best effort
        }
    }

    static void mms(Context c) {
        if (!MsgPrefs.notif(c)) {
            return;
        }
        try {
            Notification.Builder b = new Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.stat_notify_chat);
            b.setContentTitle("Multimedia message");
            b.setContentText("Lumen Messages cannot open picture messages yet");
            b.setAutoCancel(true);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(6999, b.build());
        } catch (Throwable ignored) {
            // best effort
        }
    }
}
