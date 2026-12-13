package com.lumen.launcher;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires event reminders and re-arms them after a reboot. */
public class CalReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) {
            CalStore.rearmAll(c);
            return;
        }
        try {
            long when = i.getLongExtra("when", 0);
            String title = i.getStringExtra("title");
            Notification.Builder b = new Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.ic_menu_my_calendar);
            b.setContentTitle(title == null || title.length() == 0 ? "Event" : title);
            b.setContentText(new java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(when)));
            b.setAutoCancel(true);
            b.setDefaults(Notification.DEFAULT_ALL);
            b.setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, CalendarActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT));
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify((int) (i.getLongExtra("id", 1) % 100000) + 50000, b.build());
        } catch (Throwable ignored) {
            // best effort
        }
    }
}
