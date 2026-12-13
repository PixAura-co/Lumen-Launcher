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

    /** Unread count for an app icon badge. Own package: only Lumen Messages' notifications (non-ongoing). */
    static int countFor(String pkg) {
        int n = 0;
        for (Item it : snapshot()) {
            if (!it.ongoing && !it.media && pkg.equals(it.pkg)) {
                n++;
            }
        }
        return n;
    }

    /** Lumen's own background-service notifications are noise; its Messages notifications are real ones. */
    static boolean skipOwn(StatusBarNotification n, String self) {
        return n.getPackageName().equals(self) && (n.isOngoing() || !n.isClearable());
    }

    /** Newest first, every notification the system shows (ongoing ones included). Empty when access is not granted. */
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
                    if (skipOwn(n, s.getPackageName())) {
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
                    if (!it.media) {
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
        if (k.contains("bluetooth") || k.contains("xender") || k.contains("shareit") || k.contains("download")
                || k.contains("nearby") || k.contains("android.system") || k.contains("usb")) {
            return false;
        }
        try {
            LumenNotificationListener s = inst;
            if (s != null && it.actionTitles.size() >= 2 && ((android.media.AudioManager) s.getSystemService(AUDIO_SERVICE)).isMusicActive()) {
                return true;
            }
        } catch (Throwable ignored) {
            // fall back to names
        }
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
                    if (!it.ongoing || it.pkg.equals(s.getPackageName())) {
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

    private static final java.util.HashMap<String, String[]> rvCache = new java.util.HashMap<String, String[]>();
    private static final java.util.HashMap<String, android.graphics.Bitmap> rvArt = new java.util.HashMap<String, android.graphics.Bitmap>();

    /**
     * Many apps on old Android (music players, Bluetooth, Xender) post a custom layout and leave the normal title/text empty.
     * This inflates that layout once and reads the texts and the biggest picture out of it. Results are cached per post.
     */
    @SuppressWarnings("deprecation")
    private static synchronized void readRemoteViews(StatusBarNotification n, Notification no, Item it) {
        LumenNotificationListener s = inst;
        if (s == null) {
            return;
        }
        String key = n.getPackageName() + "/" + n.getId() + "/" + n.getTag() + "/" + n.getPostTime();
        String[] got = rvCache.get(key);
        android.graphics.Bitmap art = rvArt.get(key);
        if (got == null) {
            got = new String[]{"", ""};
            try {
                android.widget.RemoteViews rv = no.bigContentView != null ? no.bigContentView : no.contentView;
                if (rv != null) {
                    android.widget.FrameLayout host = new android.widget.FrameLayout(s);
                    android.view.View v = rv.apply(s, host);
                    List<String> texts = new ArrayList<String>();
                    android.graphics.Bitmap[] best = new android.graphics.Bitmap[1];
                    walk(v, texts, best);
                    if (texts.size() > 0) {
                        got[0] = texts.get(0);
                    }
                    if (texts.size() > 1) {
                        got[1] = texts.get(1);
                    }
                    art = best[0];
                }
            } catch (Throwable ignored) {
                // layout could not be inflated; keep the plain fields
            }
            if (rvCache.size() > 120) {
                rvCache.clear();
                rvArt.clear();
            }
            rvCache.put(key, got);
            if (art != null) {
                rvArt.put(key, art);
            }
        }
        if (it.title.length() == 0 && got[0].length() > 0) {
            it.title = got[0];
            if (it.text.length() == 0) {
                it.text = got[1];
            }
        } else if (it.text.length() == 0) {
            it.text = got[1];
        }
        if (it.art == null) {
            it.art = art;
        }
    }

    private static void walk(android.view.View v, List<String> texts, android.graphics.Bitmap[] best) {
        if (v instanceof android.widget.TextView) {
            CharSequence c = ((android.widget.TextView) v).getText();
            if (c != null) {
                String t = c.toString().trim();
                // skip clock stamps like 12:30 and one-letter button glyphs
                if (t.length() > 1 && !t.matches("\\d{1,2}:\\d{2}( ?[AaPp][Mm])?") && !texts.contains(t)) {
                    texts.add(t);
                }
            }
        } else if (v instanceof android.widget.ImageView) {
            android.graphics.drawable.Drawable d = ((android.widget.ImageView) v).getDrawable();
            if (d instanceof android.graphics.drawable.BitmapDrawable) {
                android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
                if (b != null && b.getWidth() >= 48 && (best[0] == null || b.getWidth() * b.getHeight() > best[0].getWidth() * best[0].getHeight())) {
                    best[0] = b;
                }
            }
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                walk(g.getChildAt(i), texts, best);
            }
        }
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
        if (it.text.length() == 0 && no.extras != null) {
            CharSequence big = no.extras.getCharSequence("android.bigText");
            CharSequence sub = no.extras.getCharSequence("android.subText");
            CharSequence info = no.extras.getCharSequence("android.infoText");
            CharSequence pick = big != null && big.length() > 0 ? big : (sub != null && sub.length() > 0 ? sub : info);
            if (pick != null) {
                it.text = pick.toString();
            }
        }
        if (it.title.length() == 0 && no.tickerText != null) {
            it.title = no.tickerText.toString();
        }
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
        if (it.title.length() == 0 || (it.art == null && it.ongoing)) {
            readRemoteViews(n, no, it);
        }
        if (it.title.length() == 0) {
            it.title = it.label;
        }
        it.media = looksLikeMedia(it, no);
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
        if (pl != null && !ongoingNoise && !skipOwn(sbn, getPackageName())) {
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
                    if (skipOwn(n, getPackageName())) {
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
