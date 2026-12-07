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
        summary = "";
        return super.onUnbind(intent);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        refresh();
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
