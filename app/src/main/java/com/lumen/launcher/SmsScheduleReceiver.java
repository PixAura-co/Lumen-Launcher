package com.lumen.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires scheduled messages, and re-arms the alarms after a reboot. */
public class SmsScheduleReceiver extends BroadcastReceiver {
    static final String ACTION = "com.lumen.launcher.SMS_SCHEDULED";

    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null) {
            return;
        }
        try {
            String act = i.getAction();
            if (Intent.ACTION_BOOT_COMPLETED.equals(act)) {
                MsgSched.rearmAll(c);
            } else if (ACTION.equals(act)) {
                MsgSched.fire(c, i.getLongExtra("id", 0L));
            }
        } catch (Throwable ignored) {
            // never crash the broadcast
        }
    }
}
