package com.lumen.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.telephony.TelephonyManager;

import java.security.MessageDigest;
import java.security.SecureRandom;

/** Global lock flag plus the SHA-256 salted 4-digit PIN. */
final class LockState {
    private LockState() {}

    static final String ENABLED = "lock_enabled";
    static final String LOCKED_NOW = "lock_locked_now";
    static final String PIN_HASH = "lock_pin_hash";
    static final String PIN_SALT = "lock_pin_salt";

    /** The global isDeviceLocked flag. Mirrors the persisted value so a process restart cannot bypass the lock. */
    static volatile boolean isDeviceLocked;
    static volatile boolean ringing;

    private static int failures;
    private static long lockedOutUntil;

    static boolean enabled(Context c) {
        return Cfg.bool(c, ENABLED, false);
    }

    static boolean shouldEnforce(Context c) {
        return enabled(c) && (isDeviceLocked || Cfg.bool(c, LOCKED_NOW, false)) && !ringing;
    }

    static void lock(Context c) {
        isDeviceLocked = true;
        Cfg.putBool(c, LOCKED_NOW, true);
    }

    static void unlock(Context c) {
        isDeviceLocked = false;
        failures = 0;
        Cfg.putBool(c, LOCKED_NOW, false);
    }

    static boolean inCall(Context c) {
        try {
            TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            return tm != null && tm.getCallState() != TelephonyManager.CALL_STATE_IDLE;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Locks and shows the lock screen unless a call is active. */
    static void lockAndShow(Context c) {
        if (!enabled(c)) {
            return;
        }
        lock(c);
        if (!inCall(c)) {
            show(c);
        }
    }

    static void show(Context c) {
        try {
            Intent i = new Intent(c, LockScreenActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            c.startActivity(i);
        } catch (Throwable ignored) {
            // nothing more to do; MainActivity enforces on the next resume
        }
    }

    // ------------------------------------------------------------------ PIN

    static boolean hasPin(Context c) {
        return Cfg.str(c, PIN_HASH, null) != null;
    }

    static void setPin(Context c, String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String s = hex(salt);
        SharedPreferences.Editor e = Cfg.sp(c).edit();
        e.putString(PIN_SALT, s);
        e.putString(PIN_HASH, hash(s, pin));
        e.apply();
    }

    static void clearPin(Context c) {
        Cfg.sp(c).edit().remove(PIN_HASH).remove(PIN_SALT).apply();
    }

    /** Seconds the keypad is frozen after repeated failures, or 0. */
    static int lockoutSeconds() {
        long left = lockedOutUntil - System.currentTimeMillis();
        return left > 0 ? (int) ((left + 999) / 1000) : 0;
    }

    static boolean checkPin(Context c, String pin) {
        if (lockoutSeconds() > 0) {
            return false;
        }
        String h = Cfg.str(c, PIN_HASH, null);
        String s = Cfg.str(c, PIN_SALT, "");
        if (h == null) {
            return true;
        }
        if (constantTimeEquals(h, hash(s, pin))) {
            failures = 0;
            return true;
        }
        failures++;
        if (failures >= 5) {
            lockedOutUntil = System.currentTimeMillis() + 30000;
            failures = 0;
        }
        return false;
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int r = 0;
        for (int i = 0; i < a.length(); i++) {
            r |= a.charAt(i) ^ b.charAt(i);
        }
        return r == 0;
    }

    private static String hash(String salt, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return hex(md.digest((salt + ":" + pin).getBytes("UTF-8")));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder();
        for (byte b : d) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }
}
