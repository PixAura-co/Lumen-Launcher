package com.lumen.launcher;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Preference keys and tiny accessors for the SMS Messages app. Everything lives in the shared Cfg prefs file. */
final class MsgPrefs {
    private MsgPrefs() {}

    static final String NOTIF = "sms_notif";
    static final String PREVIEW = "sms_preview";
    static final String BUBBLE = "sms_bubble";        // 0 round, 1 square, 2 tail
    static final String COLOR = "sms_color";          // index into COLORS
    static final String TEXT = "sms_text_size";       // sp
    static final String DLR = "sms_dlr";
    static final String AUTODEL = "sms_autodel";      // days, 0 = never
    static final String GROUP = "sms_group";
    static final String SPAM = "sms_spam";
    static final String OTP = "sms_otp";
    static final String ENTER = "sms_enter";
    static final String SWIPE_L = "sms_swipe_l";
    static final String SWIPE_R = "sms_swipe_r";
    static final String HIDDEN = "sms_hidden";        // entries "key|timestamp"
    static final String HIDDEN_MSG = "sms_hidden_msg";
    static final String PINNED = "sms_pinned";
    static final String MUTED = "sms_muted";
    static final String ARCHIVED = "sms_archived";
    static final String BLOCKED = "sms_blocked";
    static final String STARRED = "sms_starred";
    static final String FORCE_UNREAD = "sms_force_unread";
    static final String TEMPLATES = "sms_templates";
    static final String SCHEDULED = "sms_scheduled";
    static final String LAST_AUTODEL = "sms_last_autodel";

    static final int[] COLORS = {0xFF0A84FF, 0xFF34C759, 0xFF5E5CE6, 0xFFFF375F, 0xFFFF9F0A, 0xFF30B0C7};
    static final String[] COLOR_NAMES = {"Blue", "Green", "Indigo", "Pink", "Orange", "Teal"};
    static final String[] BUBBLE_NAMES = {"Round", "Square", "Tail"};

    static final int A_DELETE = 0, A_PIN = 1, A_MUTE = 2, A_READ = 3, A_ARCHIVE = 4;
    static final String[] ACTION_NAMES = {"Delete", "Pin", "Mute", "Read / Unread", "Archive"};
    static final int[] ACTION_COLORS = {0xFFFF3B30, 0xFFFF9F0A, 0xFF5E5CE6, 0xFF0A84FF, 0xFF34C759};

    static boolean notif(Context c) { return Cfg.bool(c, NOTIF, true); }
    static boolean preview(Context c) { return Cfg.bool(c, PREVIEW, true); }
    static boolean dlr(Context c) { return Cfg.bool(c, DLR, false); }
    static boolean group(Context c) { return Cfg.bool(c, GROUP, true); }
    static boolean spam(Context c) { return Cfg.bool(c, SPAM, true); }
    static boolean otp(Context c) { return Cfg.bool(c, OTP, true); }
    static boolean enterSends(Context c) { return Cfg.bool(c, ENTER, false); }

    static int getInt(Context c, String k, int def) { return Cfg.sp(c).getInt(k, def); }

    static void putInt(Context c, String k, int v) { Cfg.sp(c).edit().putInt(k, v).apply(); }

    static int textSize(Context c) { return getInt(c, TEXT, 16); }
    static int autoDelete(Context c) { return getInt(c, AUTODEL, 0); }
    static int swipeLeft(Context c) { return getInt(c, SWIPE_L, A_DELETE); }
    static int swipeRight(Context c) { return getInt(c, SWIPE_R, A_PIN); }
    static int bubbleStyle(Context c) { return getInt(c, BUBBLE, 0); }

    static int outColor(Context c) {
        int i = getInt(c, COLOR, 0);
        if (i < 0 || i >= COLORS.length) {
            i = 0;
        }
        return i == 0 ? Ui.BLUE : COLORS[i];
    }

    // ---- string sets ----

    static boolean in(Context c, String setKey, String v) {
        return Cfg.set(c, setKey).contains(v);
    }

    static void add(Context c, String setKey, String v) {
        Set<String> s = Cfg.set(c, setKey);
        s.add(v);
        Cfg.putSet(c, setKey, s);
    }

    static void remove(Context c, String setKey, String v) {
        Set<String> s = Cfg.set(c, setKey);
        s.remove(v);
        Cfg.putSet(c, setKey, s);
    }

    /** Adds when absent, removes when present. Returns the new state. */
    static boolean toggle(Context c, String setKey, String v) {
        Set<String> s = Cfg.set(c, setKey);
        boolean now;
        if (s.contains(v)) {
            s.remove(v);
            now = false;
        } else {
            s.add(v);
            now = true;
        }
        Cfg.putSet(c, setKey, s);
        return now;
    }

    // ---- locally hidden conversations (used when we are not the default SMS app) ----

    static void hideConv(Context c, String key, long ts) {
        Set<String> s = Cfg.set(c, HIDDEN);
        String prefix = key + "|";
        List<String> drop = new ArrayList<String>();
        for (String e : s) {
            if (e.startsWith(prefix) && e.indexOf('|', prefix.length()) < 0) {
                drop.add(e);
            }
        }
        s.removeAll(drop);
        s.add(prefix + ts);
        Cfg.putSet(c, HIDDEN, s);
    }

    static Map<String, Long> hiddenConvs(Context c) {
        Map<String, Long> m = new HashMap<String, Long>();
        for (String e : Cfg.set(c, HIDDEN)) {
            int i = e.lastIndexOf('|');
            if (i <= 0) {
                continue;
            }
            try {
                m.put(e.substring(0, i), Long.valueOf(Long.parseLong(e.substring(i + 1))));
            } catch (NumberFormatException ignored) {
                // skip corrupt entry
            }
        }
        return m;
    }

    // ---- per conversation read marker and drafts ----

    static long readTs(Context c, String key) {
        return Cfg.sp(c).getLong("sms_rt_" + key, 0L);
    }

    static void setReadTs(Context c, String key, long ts) {
        Cfg.sp(c).edit().putLong("sms_rt_" + key, ts).apply();
    }

    static String draft(Context c, String key) {
        return Cfg.str(c, "sms_draft_" + key, "");
    }

    static void setDraft(Context c, String key, String text) {
        if (text == null || text.trim().length() == 0) {
            Cfg.sp(c).edit().remove("sms_draft_" + key).apply();
        } else {
            Cfg.putStr(c, "sms_draft_" + key, text);
        }
    }

    // ---- quick replies ----

    static List<String> templates(Context c) {
        String raw = Cfg.str(c, TEMPLATES, null);
        List<String> out = new ArrayList<String>();
        if (raw == null) {
            out.add("Thanks!");
            out.add("On my way");
            out.add("I can't talk right now, I will call you back");
            out.add("Yes");
            out.add("No");
            return out;
        }
        for (String s : raw.split("\u0001")) {
            if (s.length() > 0) {
                out.add(s);
            }
        }
        return out;
    }

    static void putTemplates(Context c, List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) {
                sb.append('\u0001');
            }
            sb.append(s);
        }
        Cfg.putStr(c, TEMPLATES, sb.toString());
    }

    static Set<String> newSet() {
        return new HashSet<String>();
    }
}
