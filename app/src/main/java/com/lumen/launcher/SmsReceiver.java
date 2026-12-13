package com.lumen.launcher;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** Default-app SMS_DELIVER receiver: writes the message to the provider, copies codes and notifies. */
public class SmsReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null || !Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(i.getAction())) {
            return;
        }
        try {
            SmsMessage[] msgs = Telephony.Sms.Intents.getMessagesFromIntent(i);
            if (msgs == null || msgs.length == 0 || msgs[0] == null) {
                return;
            }
            String from = msgs[0].getOriginatingAddress();
            if (from == null) {
                from = "Unknown";
            }
            StringBuilder sb = new StringBuilder();
            for (SmsMessage m : msgs) {
                if (m != null && m.getMessageBody() != null) {
                    sb.append(m.getMessageBody());
                }
            }
            String body = sb.toString();
            long sent = msgs[0].getTimestampMillis();
            if (MsgStore.isBlocked(c, from)) {
                return;
            }
            long now = System.currentTimeMillis();
            ContentValues cv = new ContentValues();
            cv.put("address", from);
            cv.put("body", body);
            cv.put("date", Long.valueOf(now));
            cv.put("date_sent", Long.valueOf(sent));
            cv.put("read", Integer.valueOf(0));
            cv.put("seen", Integer.valueOf(0));
            cv.put("type", Integer.valueOf(1));
            MsgStore.insertValues(c, cv);
            copyCode(c, body);
            MsgNotify.incoming(c, from, body, now);
        } catch (Throwable ignored) {
            // never crash the broadcast
        }
    }

    /** Puts a one-time code on the clipboard so it can be pasted straight away. */
    static void copyCode(Context c, String body) {
        try {
            if (!MsgPrefs.otp(c)) {
                return;
            }
            String code = MsgClassify.otp(body);
            if (code == null) {
                return;
            }
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Code", code));
        } catch (Throwable ignored) {
            // clipboard unavailable
        }
    }
}
