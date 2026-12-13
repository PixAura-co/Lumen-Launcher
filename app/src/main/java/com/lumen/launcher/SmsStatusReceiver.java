package com.lumen.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.SmsMessage;

/** Receives the "sent" and "delivered" results for outgoing messages and updates the stored copy. */
public class SmsStatusReceiver extends BroadcastReceiver {
    static final String ACTION_SENT = "com.lumen.launcher.SMS_SENT";
    static final String ACTION_DELIVERED = "com.lumen.launcher.SMS_DELIVERED";

    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null) {
            return;
        }
        long mid = i.getLongExtra("mid", 0L);
        if (mid == 0) {
            return;
        }
        try {
            String act = i.getAction();
            if (ACTION_SENT.equals(act)) {
                if (getResultCode() == Activity.RESULT_OK) {
                    if (MsgStore.typeOf(c, mid) != 5) {
                        MsgStore.setType(c, mid, 2);
                    }
                } else {
                    MsgStore.setType(c, mid, 5);
                    MsgStore.setStatus(c, mid, 64);
                }
            } else if (ACTION_DELIVERED.equals(act)) {
                int st = 0;
                try {
                    byte[] pdu = i.getByteArrayExtra("pdu");
                    if (pdu != null) {
                        SmsMessage sm = SmsMessage.createFromPdu(pdu);
                        st = sm.getStatus();
                    }
                } catch (Throwable ignored) {
                    // assume delivered
                }
                MsgStore.setStatus(c, mid, st >= 64 ? 64 : (st >= 32 ? 32 : 0));
            }
            MsgSender.poke(c);
        } catch (Throwable ignored) {
            // never crash the broadcast
        }
    }
}
