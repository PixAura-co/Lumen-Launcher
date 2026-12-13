package com.lumen.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** SMS_RECEIVED while another app is the default: we only copy one-time codes, the other app stores and notifies. */
public class SmsListenReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null || !Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(i.getAction()) || MsgStore.isDefault(c)) {
            return;
        }
        try {
            SmsMessage[] msgs = Telephony.Sms.Intents.getMessagesFromIntent(i);
            if (msgs == null) {
                return;
            }
            StringBuilder sb = new StringBuilder();
            for (SmsMessage m : msgs) {
                if (m != null && m.getMessageBody() != null) {
                    sb.append(m.getMessageBody());
                }
            }
            SmsReceiver.copyCode(c, sb.toString());
        } catch (Throwable ignored) {
            // never crash the broadcast
        }
    }
}
