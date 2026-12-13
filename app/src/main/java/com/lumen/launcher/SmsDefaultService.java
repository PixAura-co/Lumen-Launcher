package com.lumen.launcher;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** RESPOND_VIA_MESSAGE service (quick reply to an incoming call). Required for the default SMS role. */
public class SmsDefaultService extends Service {

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        try {
            if (i != null) {
                String to = ComposeSmsActivity.addressFrom(i.getData());
                String text = i.getStringExtra(Intent.EXTRA_TEXT);
                if (text == null) {
                    text = i.getStringExtra("sms_body");
                }
                if (to.length() > 0 && text != null && text.length() > 0) {
                    MsgSender.send(this, to, text, -1);
                }
            }
        } catch (Throwable ignored) {
            // nothing to do
        }
        stopSelf(startId);
        return START_NOT_STICKY;
    }
}
