package com.lumen.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.telephony.TelephonyManager;

/**
 * Drives the custom lock screen. ACTION_SCREEN_OFF and the phone-state broadcast cannot be declared in the
 * manifest, so register() is called once from LumenApp (the launcher process is persistent); BOOT_COMPLETED is
 * declared in the manifest so the lock is up straight after a restart.
 */
public class ScreenStateReceiver extends BroadcastReceiver {

    private static boolean registered;

    static synchronized void register(Context app) {
        if (registered) {
            return;
        }
        registered = true;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
        app.getApplicationContext().registerReceiver(new ScreenStateReceiver(), f);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (a == null) {
            return;
        }
        if (Intent.ACTION_SCREEN_OFF.equals(a) || Intent.ACTION_SCREEN_ON.equals(a) || Intent.ACTION_BOOT_COMPLETED.equals(a)) {
            KeyguardHolder.apply(c);
        }
        if (Intent.ACTION_TIME_TICK.equals(a) || Intent.ACTION_SCREEN_ON.equals(a)) {
            NightShield.evaluate(c);
            return;
        }
        if (Intent.ACTION_BOOT_COMPLETED.equals(a)) {
            NightShield.evaluate(c);
            Overlays.evaluate(c);
        }
        if (!LockState.enabled(c)) {
            return;
        }
        if (Intent.ACTION_BOOT_COMPLETED.equals(a)) {
            LockState.lockAndShow(c);
        } else if (Intent.ACTION_SCREEN_OFF.equals(a)) {
            LockState.lockAndShow(c);
        } else if (TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(a)) {
            String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
            if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) {
                // Yield at once so the incoming-call screen is never hidden behind the lock.
                LockState.ringing = true;
                LockScreenActivity.yieldToCall();
            } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) {
                LockState.ringing = true;
            } else if (TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
                boolean wasInCall = LockState.ringing;
                LockState.ringing = false;
                if (wasInCall && LockState.shouldEnforce(c)) {
                    LockState.show(c);
                }
            }
        }
    }
}
