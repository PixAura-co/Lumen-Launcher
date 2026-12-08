package com.lumen.launcher;

import android.app.KeyguardManager;
import android.content.Context;

/**
 * Keeps the phone's own (Vivo) lock screen out of the way while Lumen's lock screen is on. Android has no
 * switch for this; the supported route is a KeyguardLock held by a running app. It works when the Vivo lock is set
 * to None or Swipe. A PIN, pattern or fingerprint set in Vivo's own settings is enforced by the system and
 * cannot be bypassed, so Lumen's own PIN replaces it.
 */
final class KeyguardHolder {
    private KeyguardHolder() {}

    private static KeyguardManager.KeyguardLock lock;

    static synchronized void apply(Context c) {
        try {
            KeyguardManager km = (KeyguardManager) c.getApplicationContext().getSystemService(Context.KEYGUARD_SERVICE);
            if (lock == null) {
                lock = km.newKeyguardLock("lumen");
            }
            if (LockState.enabled(c) && Cfg.bool(c, "hide_system_lock", true)) {
                lock.reenableKeyguard();
                lock.disableKeyguard();
            } else {
                lock.reenableKeyguard();
            }
        } catch (Throwable ignored) {
            // permission or ROM refused: the system lock simply stays
        }
    }
}
