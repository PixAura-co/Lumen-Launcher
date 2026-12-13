package com.lumen.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.List;

/** Fires alarms and timers, and re-arms everything after a reboot. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        try {
            String act = i.getAction();
            if (Intent.ACTION_BOOT_COMPLETED.equals(act)) {
                ClockStore.rearmAll(c);
                return;
            }
            if (!ClockStore.ACTION_FIRE.equals(act)) {
                return;
            }
            String id = i.getStringExtra("id");
            String kind = i.getStringExtra("kind");
            String label = i.getStringExtra("label");
            if ("alarm".equals(kind)) {
                List<ClockStore.Alarm> l = ClockStore.alarms(c);
                for (ClockStore.Alarm a : l) {
                    if (a.id.equals(id)) {
                        if (!a.on) {
                            return;
                        }
                        if (a.days == 0) {
                            a.on = false;
                        } else {
                            ClockStore.arm(c, a.id, "alarm", a.label, ClockStore.next(a));
                        }
                        label = a.label;
                    }
                }
                ClockStore.saveAlarms(c, l);
            } else if ("timer".equals(kind)) {
                ClockStore.removeTimer(c, id);
            }
            Intent ring = new Intent(c, AlarmRingActivity.class);
            ring.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
            ring.putExtra("id", id).putExtra("kind", kind).putExtra("label", label == null ? "" : label);
            c.startActivity(ring);
        } catch (Throwable ignored) {
            // never crash a broadcast
        }
    }
}
