package com.lumen.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** WAP_PUSH_DELIVER receiver required for the default SMS role. Picture messages are not downloaded yet. */
public class MmsReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        MsgNotify.mms(c);
    }
}
