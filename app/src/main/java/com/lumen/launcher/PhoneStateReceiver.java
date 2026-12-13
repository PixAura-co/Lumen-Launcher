package com.lumen.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.TelephonyManager;

/** Starts the Lumen in-call screen service when a call rings, connects or ends. */
public class PhoneStateReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null || !TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(i.getAction())) {
            return;
        }
        try {
            Intent s = new Intent(c, InCallOverlayService.class);
            s.putExtra("state", i.getStringExtra(TelephonyManager.EXTRA_STATE));
            String n = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
            if (n != null) {
                s.putExtra("number", n);
            }
            c.startService(s);
        } catch (Throwable ignored) {
            // service could not start
        }
    }
}
