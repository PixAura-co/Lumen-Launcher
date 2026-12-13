package com.lumen.launcher;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One SMS. id is the provider row id, or the negative local row id for messages kept only inside this app. */
final class MsgItem {
    long id;
    long thread;
    String address = "";
    String body = "";
    long date;
    int type;       // 1 inbox, 2 sent, 4 outbox, 5 failed, 6 queued
    int status = -1; // -1 none, 0 delivered, 32 pending, 64 failed
    boolean read = true;
    boolean local;

    boolean incoming() {
        return type == 1;
    }
}

/** One row in the conversation list. */
final class MsgConv {
    String key;
    String address = "";
    String name;
    String snippet = "";
    long date;
    int unread;
    int count;
    boolean lastOut;
    int lastType;
    int lastStatus = -1;
    boolean known;
    int cat;        // 0 normal, 1 promotion, 2 spam
    boolean pinned;
    boolean muted;
    boolean archived;
    boolean hasDraft;
    final List<Long> threads = new ArrayList<Long>();

    String display() {
        return name != null && name.length() > 0 ? name : address;
    }
}

/** Messages sent while Lumen is not the default SMS app (the system will not let us write the provider then). */
final class MsgLocalDb extends SQLiteOpenHelper {
    private static MsgLocalDb inst;

    private MsgLocalDb(Context c) {
        super(c, "lumen_sms_local.db", null, 1);
    }

    static synchronized MsgLocalDb get(Context c) {
        if (inst == null) {
            inst = new MsgLocalDb(c.getApplicationContext());
        }
        return inst;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE lm (_id INTEGER PRIMARY KEY AUTOINCREMENT, address TEXT, body TEXT, date INTEGER, "
                + "type INTEGER, status INTEGER)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        // nothing yet
    }

    synchronized long insert(String address, String body, long date, int type, int status) {
        try {
            ContentValues cv = new ContentValues();
            cv.put("address", address);
            cv.put("body", body);
            cv.put("date", Long.valueOf(date));
            cv.put("type", Integer.valueOf(type));
            cv.put("status", Integer.valueOf(status));
            return getWritableDatabase().insert("lm", null, cv);
        } catch (Throwable t) {
            return -1;
        }
    }

    synchronized void setType(long rowId, int type) {
        try {
            ContentValues cv = new ContentValues();
            cv.put("type", Integer.valueOf(type));
            getWritableDatabase().update("lm", cv, "_id=" + rowId, null);
        } catch (Throwable ignored) {
            // best effort
        }
    }

    synchronized void setStatus(long rowId, int status) {
        try {
            ContentValues cv = new ContentValues();
            cv.put("status", Integer.valueOf(status));
            getWritableDatabase().update("lm", cv, "_id=" + rowId, null);
        } catch (Throwable ignored) {
            // best effort
        }
    }

    synchronized void delete(long rowId) {
        try {
            getWritableDatabase().delete("lm", "_id=" + rowId, null);
        } catch (Throwable ignored) {
            // best effort
        }
    }

    synchronized void deleteOlder(long cutoff) {
        try {
            getWritableDatabase().delete("lm", "date<" + cutoff, null);
        } catch (Throwable ignored) {
            // best effort
        }
    }

    synchronized List<MsgItem> all() {
        List<MsgItem> out = new ArrayList<MsgItem>();
        Cursor cur = null;
        try {
            cur = getReadableDatabase().query("lm", new String[]{"_id", "address", "body", "date", "type", "status"},
                    null, null, null, null, "date ASC");
            while (cur.moveToNext()) {
                MsgItem m = new MsgItem();
                m.id = -cur.getLong(0);
                m.local = true;
                m.address = cur.getString(1) == null ? "" : cur.getString(1);
                m.body = cur.getString(2) == null ? "" : cur.getString(2);
                m.date = cur.getLong(3);
                m.type = cur.getInt(4);
                m.status = cur.getInt(5);
                m.read = true;
                out.add(m);
            }
        } catch (Throwable ignored) {
            // empty
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
        return out;
    }
}

/** Contact name lookups by phone number, cached for the life of the process. */
final class MsgContacts {
    private MsgContacts() {}

    private static final Map<String, String> CACHE = new HashMap<String, String>();

    static synchronized void clear() {
        CACHE.clear();
    }

    static boolean numeric(String a) {
        return a != null && a.matches("[+0-9 ()\\-.]{3,}");
    }

    /** Returns the contact's display name or null when the number is not in the address book. */
    static String lookup(Context c, String address) {
        if (!numeric(address)) {
            return null;
        }
        synchronized (MsgContacts.class) {
            String hit = CACHE.get(address);
            if (hit != null) {
                return hit.length() == 0 ? null : hit;
            }
        }
        String name = "";
        Cursor cur = null;
        try {
            Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address));
            cur = c.getContentResolver().query(u, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (cur != null && cur.moveToFirst() && cur.getString(0) != null) {
                name = cur.getString(0);
            }
        } catch (Throwable ignored) {
            // no permission: treat as unknown, but do not cache so a later grant works
            return null;
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
        synchronized (MsgContacts.class) {
            CACHE.put(address, name);
        }
        return name.length() == 0 ? null : name;
    }
}

/** Cheap text heuristics: OTP codes, bank alerts, sender ids, promotions and spam. */
final class MsgClassify {
    private MsgClassify() {}

    private static final Pattern OTP_KEY = Pattern.compile(
            "(?i)\\b(otp|one[- ]?time|verification|verify|passcode|security code|authentication code|login code|"
                    + "confirmation code|activation code|code|pin)\\b");
    private static final Pattern CODE = Pattern.compile("(?<![0-9A-Za-z])(\\d{4,8})(?![0-9])");
    private static final Pattern BANK = Pattern.compile(
            "(?i)(\\bdebit\\b|\\bcredit\\b|\\bacct\\b|\\baccount\\b|\\bbalance\\b|\\bavail bal\\b|\\btransaction\\b|"
                    + "\\btxn\\b|\\bwithdrawal\\b|\\btransfer\\b|\\bNGN\\b|\\u20A6|\\bBVN\\b|\\bATM\\b)");
    private static final Pattern SPAM_STRONG = Pattern.compile(
            "(?i)(you (have )?won|congratulations|claim your|lottery|click (here|the link)|loan (approved|offer)|"
                    + "free (gift|data|airtime)|bit\\.ly|tinyurl|whatsapp me|earn \\S+ daily|investment plan)");
    private static final Pattern PROMO = Pattern.compile(
            "(?i)(offer|discount|%\\s?off|promo|\\bsale\\b|subscribe|recharge|bonus|reply stop|opt[- ]?out|dial \\*|"
                    + "T&C|terms apply|buy now|limited time|cashback|\\bwin\\b)");
    private static final Pattern LINK = Pattern.compile("(https?://[^\\s]+|www\\.[^\\s]+)", Pattern.CASE_INSENSITIVE);

    static boolean isSenderId(String a) {
        if (a == null) {
            return false;
        }
        boolean letter = false;
        for (int i = 0; i < a.length(); i++) {
            if (Character.isLetter(a.charAt(i))) {
                letter = true;
                break;
            }
        }
        if (letter) {
            return true;
        }
        String digits = a.replaceAll("[^0-9]", "");
        return !a.startsWith("+") && digits.length() > 0 && digits.length() <= 6;
    }

    static boolean isBank(String body) {
        return body != null && BANK.matcher(body).find();
    }

    /** The one-time code in the message, or null. */
    static String otp(String body) {
        if (body == null || !OTP_KEY.matcher(body).find()) {
            return null;
        }
        Matcher m = CODE.matcher(body);
        while (m.find()) {
            int s = m.start();
            String before = body.substring(Math.max(0, s - 5), s).toUpperCase();
            if (before.contains("NGN") || before.contains("₦") || before.contains("$") || before.contains("BAL")) {
                continue;
            }
            return m.group(1);
        }
        return null;
    }

    /** 0 normal, 1 promotion, 2 spam. Known contacts, codes and bank alerts are never filtered. */
    static int category(String address, String body, boolean known) {
        if (known || body == null) {
            return 0;
        }
        if (otp(body) != null || isBank(body)) {
            return 0;
        }
        if (SPAM_STRONG.matcher(body).find()) {
            return 2;
        }
        if (isSenderId(address) || PROMO.matcher(body).find()) {
            return 1;
        }
        return 0;
    }

    static Matcher links(CharSequence s) {
        return LINK.matcher(s);
    }
}
