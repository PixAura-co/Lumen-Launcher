package com.lumen.launcher;

import android.app.Notification;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Optional: once the user grants Notification access, the iOS lock screen shows a translucent summary of how
 * many notifications are waiting and from which apps. Only app names and counts are read, never the text,
 * because the lock screen can be seen without unlocking.
 */
public class LumenNotificationListener extends NotificationListenerService {

    interface Listener {
        void onChanged(String summary);
    }

    /** One visible notification, kept as plain data so the stacked notification screens never touch the system object. */
    static final class Item {
        String pkg;
        String label;
        String title;
        String text;
        String tag;
        int id;
        long time;
        android.app.PendingIntent intent;
    }

    interface PostedListener {
        void onPosted(Item item);
    }

    private static LumenNotificationListener inst;
    private static PostedListener postedListener;

    static void setPostedListener(PostedListener l) {
        postedListener = l;
    }

    /** Newest first, ongoing notifications (music, downloads) left out. Empty when access is not granted. */
    static List<Item> snapshot() {
        List<Item> out = new ArrayList<Item>();
        LumenNotificationListener s = inst;
        if (s == null) {
            return out;
        }
        try {
            StatusBarNotification[] all = s.getActiveNotifications();
            PackageManager pm = s.getPackageManager();
            if (all != null) {
                for (StatusBarNotification n : all) {
                    if (n.isOngoing() || (n.getNotification().flags & Notification.FLAG_ONGOING_EVENT) != 0) {
                        continue;
                    }
                    out.add(toItem(pm, n));
                }
            }
        } catch (Throwable ignored) {
            // not bound yet
        }
        java.util.Collections.sort(out, new java.util.Comparator<Item>() {
            @Override public int compare(Item a, Item b) {
                return a.time < b.time ? 1 : (a.time > b.time ? -1 : 0);
            }
        });
        return out;
    }

    private static Item toItem(PackageManager pm, StatusBarNotification n) {
        Item it = new Item();
        it.pkg = n.getPackageName();
        try {
            it.label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(it.pkg, 0)));
        } catch (Throwable t) {
            it.label = it.pkg;
        }
        Notification no = n.getNotification();
        CharSequence t = no.extras == null ? null : no.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence x = no.extras == null ? null : no.extras.getCharSequence(Notification.EXTRA_TEXT);
        it.title = t == null ? "" : t.toString();
        it.text = x == null ? "" : x.toString();
        it.tag = n.getTag();
        it.id = n.getId();
        it.time = n.getPostTime();
        it.intent = no.contentIntent;
        return it;
    }

    @SuppressWarnings("deprecation")
    static void dismiss(Item it) {
        LumenNotificationListener s = inst;
        if (s != null) {
            try {
                s.cancelNotification(it.pkg, it.tag, it.id);
            } catch (Throwable ignored) {
                // already gone
            }
        }
    }

    static void dismissAll() {
        LumenNotificationListener s = inst;
        if (s != null) {
            try {
                s.cancelAllNotifications();
            } catch (Throwable ignored) {
                // not bound
            }
        }
    }

    private static volatile String summary = "";
    private static volatile boolean connected;
    private static Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    static void setListener(Listener l) {
        listener = l;
    }

    static String summary() {
        return summary;
    }

    static boolean isConnected() {
        return connected;
    }

    static boolean isEnabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(c.getPackageName());
    }

    static Intent settingsIntent() {
        return new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override
    public IBinder onBind(Intent intent) {
        IBinder b = super.onBind(intent);
        connected = true;
        inst = this;
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                refresh();
            }
        }, 600);
        return b;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        connected = false;
        inst = null;
        summary = "";
        return super.onUnbind(intent);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        refresh();
        final PostedListener pl = postedListener;
        if (pl != null && !sbn.isOngoing()) {
            final Item it = toItem(getPackageManager(), sbn);
            handler.post(new Runnable() {
                @Override public void run() {
                    pl.onPosted(it);
                }
            });
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        refresh();
    }

    private void refresh() {
        String s = "";
        try {
            StatusBarNotification[] all = getActiveNotifications();
            int count = 0;
            Set<String> apps = new LinkedHashSet<String>();
            PackageManager pm = getPackageManager();
            if (all != null) {
                for (StatusBarNotification n : all) {
                    if (n.isOngoing() || (n.getNotification().flags & Notification.FLAG_ONGOING_EVENT) != 0) {
                        continue;
                    }
                    count++;
                    try {
                        apps.add(String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(n.getPackageName(), 0))));
                    } catch (PackageManager.NameNotFoundException e) {
                        apps.add(n.getPackageName());
                    }
                }
            }
            if (count > 0) {
                List<String> names = new ArrayList<String>(apps);
                String shown = names.size() > 3 ? names.get(0) + ", " + names.get(1) + ", " + names.get(2)
                        + " +" + (names.size() - 3) : join(names);
                s = count + (count == 1 ? " notification" : " notifications") + " · " + shown;
            }
        } catch (Throwable ignored) {
            // listener not fully bound yet
        }
        summary = s;
        final Listener l = listener;
        if (l != null) {
            final String out = s;
            handler.post(new Runnable() {
                @Override public void run() {
                    l.onChanged(out);
                }
            });
        }
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(l.get(i));
        }
        return sb.toString();
    }
}
