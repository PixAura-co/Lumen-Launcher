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
        int progress = -1;
        boolean ongoing;
        android.app.PendingIntent intent;
        boolean indeterminate;
        /** Album art or large icon of the notification, when the app provides one. */
        android.graphics.Bitmap art;
        boolean media;
        java.util.List<String> actionTitles = new java.util.ArrayList<String>();
        java.util.List<android.app.PendingIntent> actionIntents = new java.util.ArrayList<android.app.PendingIntent>();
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

    /**
     * The music app's now-playing notification. Media notifications are ongoing, so snapshot() never contains them;
     * this reads them directly and returns the newest one that looks like a player (title, artist, album art, transport actions).
     */
    static Item media() {
        LumenNotificationListener s = inst;
        if (s == null) {
            return null;
        }
        Item best = null;
        try {
            StatusBarNotification[] all = s.getActiveNotifications();
            PackageManager pm = s.getPackageManager();
            if (all != null) {
                for (StatusBarNotification n : all) {
                    if (n.getPackageName().equals(s.getPackageName())) {
                        continue;
                    }
                    Item it = toItem(pm, n);
                    if (!it.media || it.title.length() == 0) {
                        continue;
                    }
                    if (best == null || it.time > best.time) {
                        best = it;
                    }
                }
            }
        } catch (Throwable ignored) {
            // not bound yet
        }
        return best;
    }

    @SuppressWarnings("deprecation")
    private static boolean looksLikeMedia(Item it, Notification no) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                if ("transport".equals(no.category)) {
                    return true;
                }
                if (no.extras != null && no.extras.containsKey("android.mediaSession")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            // fall through to the name heuristic
        }
        if (!it.ongoing) {
            return false;
        }
        String k = (it.pkg + " " + it.label).toLowerCase(java.util.Locale.US);
        return k.contains("music") || k.contains("player") || k.contains("spotify") || k.contains("audio") || k.contains("youtube")
                || k.contains("deezer") || k.contains("soundcloud") || k.contains("boomplay") || k.contains("audiomack")
                || k.contains("mp3") || k.contains("radio") || k.contains("podcast") || k.contains("vlc") || k.contains("poweramp")
                || k.contains("jetaudio") || k.contains("bbkmusic") || k.contains("shazam") || k.contains("tidal");
    }

    private static Runnable liveHook;

    static void setLiveHook(Runnable r) {
        liveHook = r;
    }

    /** Ongoing notifications that behave like live activities: timers, navigation, calls, transfers and downloads. */
    static List<Item> live() {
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
                    Item it = toItem(pm, n);
                    String k = (it.pkg + " " + it.label).toLowerCase(java.util.Locale.US);
                    boolean timer = k.contains("clock") || k.contains("timer") || k.contains("stopwatch");
                    boolean nav = k.contains("maps") || k.contains("navigation") || k.contains("waze");
                    boolean call = k.contains("dialer") || k.contains("phone") || k.contains("incall");
                    boolean xfer = it.progress >= 0 || it.indeterminate
                            || k.contains("bluetooth") || k.contains("xender") || k.contains("shareit") || k.contains("nearby")
                            || k.contains("download") || k.contains("filemanager") || k.contains("sharing");
                    if (!it.ongoing || it.pkg.equals(s.getPackageName()) || it.title.length() == 0) {
                        continue;
                    }
                    if (timer || nav || call || xfer) {
                        out.add(it);
                    }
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
        it.ongoing = n.isOngoing() || (no.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        try {
            android.graphics.Bitmap art = no.largeIcon;
            if (art == null && no.extras != null) {
                Object o = no.extras.get(Notification.EXTRA_LARGE_ICON);
                if (o instanceof android.graphics.Bitmap) {
                    art = (android.graphics.Bitmap) o;
                }
            }
            it.art = art;
        } catch (Throwable ignored) {
            // no art
        }
        it.media = looksLikeMedia(it, no);
        try {
            if (no.actions != null) {
                for (Notification.Action ac : no.actions) {
                    if (ac != null && ac.title != null && ac.actionIntent != null && it.actionTitles.size() < 3) {
                        it.actionTitles.add(ac.title.toString());
                        it.actionIntents.add(ac.actionIntent);
                    }
                }
            }
        } catch (Throwable ignored) {
            // no actions
        }
        if (no.extras != null) {
            it.indeterminate = no.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
                    && no.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) >= 0
                    && no.extras.containsKey(Notification.EXTRA_PROGRESS_MAX);
            int mx = no.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
            if (mx > 0 && !no.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)) {
                it.progress = Math.max(0, Math.min(100, no.extras.getInt(Notification.EXTRA_PROGRESS, 0) * 100 / mx));
            }
        }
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
        fireLive();
        final PostedListener pl = postedListener;
        boolean ongoingNoise = false;
        if (pl != null && sbn.isOngoing()) {
            // ongoing notifications are only interesting when they are transfers or downloads
            Item probe = toItem(getPackageManager(), sbn);
            String k = (probe.pkg + " " + probe.label).toLowerCase(java.util.Locale.US);
            ongoingNoise = !(probe.progress >= 0 || probe.indeterminate || k.contains("bluetooth") || k.contains("xender")
                    || k.contains("shareit") || k.contains("nearby") || k.contains("download"));
        }
        if (pl != null && !ongoingNoise && !sbn.getPackageName().equals(getPackageName())) {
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
        fireLive();
    }

    private void fireLive() {
        final Runnable r = liveHook;
        if (r != null) {
            handler.post(r);
        }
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
