package com.lumen.launcher;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires reminders and re-arms them after reboot. */
public class RemReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) {
            RemStore.rearmAll(c);
            return;
        }
        try {
            String title = i.getStringExtra("title");
            Notification.Builder b = new Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.ic_popup_reminder);
            b.setContentTitle("Reminder");
            b.setContentText(title == null || title.length() == 0 ? "Reminder" : title);
            b.setAutoCancel(true);
            b.setDefaults(Notification.DEFAULT_ALL);
            b.setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, RemindersActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT));
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify((int) (i.getLongExtra("id", 1) % 100000) + 70000, b.build());
        } catch (Throwable ignored) {
            // best effort
        }
    }
}
