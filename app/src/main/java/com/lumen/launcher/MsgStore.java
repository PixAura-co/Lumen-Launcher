package com.lumen.launcher;

import android.app.Activity;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Telephony;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads and writes SMS (provider plus the local fallback store) and holds the default-app logic. */
final class MsgStore {
    private MsgStore() {}

    static final Uri SMS = Uri.parse("content://sms");
    static final int PERM_REQ = 4107;
    private static final String[] COLS = {"_id", "thread_id", "address", "body", "date", "type", "read", "status"};

    // ---------------- default app ----------------

    static boolean isDefault(Context c) {
        try {
            String p = Telephony.Sms.getDefaultSmsPackage(c);
            return c.getPackageName().equals(p);
        } catch (Throwable t) {
            return false;
        }
    }

    static Intent changeDefaultIntent(Context c) {
        Intent i = new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT);
        i.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, c.getPackageName());
        return i;
    }

    /** Asks for the SMS and contacts runtime permissions on Android 6+; on older versions they are granted at install. */
    static void askPerms(Activity a) {
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                String[] want = {"android.permission.READ_SMS", "android.permission.SEND_SMS",
                        "android.permission.RECEIVE_SMS", "android.permission.READ_CONTACTS",
                        "android.permission.READ_PHONE_STATE"};
                List<String> missing = new ArrayList<String>();
                for (String p : want) {
                    if (a.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                        missing.add(p);
                    }
                }
                if (!missing.isEmpty()) {
                    a.requestPermissions(missing.toArray(new String[missing.size()]), PERM_REQ);
                }
            } catch (Throwable ignored) {
                // best effort
            }
        }
    }

    // ---------------- helpers ----------------

    /** Key that is the same for "+2348012345678" and "08012345678". */
    static String norm(String a) {
        if (a == null) {
            return "";
        }
        String t = a.trim();
        for (int i = 0; i < t.length(); i++) {
            if (Character.isLetter(t.charAt(i))) {
                return t.toLowerCase(Locale.US);
            }
        }
        String d = t.replaceAll("[^0-9]", "");
        if (d.length() > 9) {
            d = d.substring(d.length() - 9);
        }
        return d.length() == 0 ? t : d;
    }

    private static String convKey(boolean group, String address, long thread) {
        return group ? "a" + norm(address) : "t" + thread;
    }

    private static MsgItem read(Cursor cur) {
        MsgItem m = new MsgItem();
        m.id = cur.getLong(0);
        m.thread = cur.getLong(1);
        m.address = cur.getString(2) == null ? "" : cur.getString(2);
        m.body = cur.getString(3) == null ? "" : cur.getString(3);
        m.date = cur.getLong(4);
        m.type = cur.getInt(5);
        m.read = cur.getInt(6) != 0;
        m.status = cur.getInt(7);
        return m;
    }

    // ---------------- conversations ----------------

    static List<MsgConv> loadConversations(Context c) {
        return build(c, false);
    }

    private static List<MsgConv> build(Context c, boolean forThread) {
        boolean group = MsgPrefs.group(c);
        Map<String, MsgConv> map = new LinkedHashMap<String, MsgConv>();
        Map<String, Long> hidden = MsgPrefs.hiddenConvs(c);
        Map<String, Long> readTs = new HashMap<String, Long>();
        Set<String> blocked = Cfg.set(c, MsgPrefs.BLOCKED);
        Set<String> hiddenMsgs = Cfg.set(c, MsgPrefs.HIDDEN_MSG);
        Set<String> pinned = Cfg.set(c, MsgPrefs.PINNED);
        Set<String> muted = Cfg.set(c, MsgPrefs.MUTED);
        Set<String> archived = Cfg.set(c, MsgPrefs.ARCHIVED);
        Set<String> forced = Cfg.set(c, MsgPrefs.FORCE_UNREAD);
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(SMS, COLS, "type<>3", null, "date DESC LIMIT 8000");
            while (cur != null && cur.moveToNext()) {
                MsgItem m = read(cur);
                if (hiddenMsgs.contains(String.valueOf(m.id))) {
                    continue;
                }
                String key = convKey(group, m.address, m.thread);
                Long h = hidden.get(key);
                if (h != null && m.date <= h.longValue()) {
                    continue;
                }
                MsgConv v = map.get(key);
                if (v == null) {
                    v = new MsgConv();
                    v.key = key;
                    v.address = m.address;
                    v.date = m.date;
                    v.snippet = m.body;
                    v.lastType = m.type;
                    v.lastOut = m.type != 1;
                    v.lastStatus = m.status;
                    map.put(key, v);
                    readTs.put(key, Long.valueOf(MsgPrefs.readTs(c, key)));
                }
                v.count++;
                Long tid = Long.valueOf(m.thread);
                if (!v.threads.contains(tid)) {
                    v.threads.add(tid);
                }
                if (m.type == 1 && !m.read && m.date > readTs.get(key).longValue()) {
                    v.unread++;
                }
            }
        } catch (Throwable ignored) {
            // permission denied: empty list
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
        List<MsgConv> created = new ArrayList<MsgConv>();
        for (MsgItem m : MsgLocalDb.get(c).all()) {
            if (hiddenMsgs.contains(String.valueOf(m.id))) {
                continue;
            }
            String nk = norm(m.address);
            MsgConv v = null;
            for (MsgConv x : map.values()) {
                if (norm(x.address).equals(nk)) {
                    v = x;
                    break;
                }
            }
            if (v == null) {
                for (MsgConv x : created) {
                    if (norm(x.address).equals(nk)) {
                        v = x;
                        break;
                    }
                }
            }
            String ck = v != null ? v.key : "a" + nk;
            Long h = hidden.get(ck);
            if (h != null && m.date <= h.longValue()) {
                continue;
            }
            if (v == null) {
                v = new MsgConv();
                v.key = ck;
                v.address = m.address;
                created.add(v);
            }
            v.count++;
            if (m.date >= v.date) {
                v.date = m.date;
                v.snippet = m.body;
                v.lastType = m.type;
                v.lastOut = true;
                v.lastStatus = m.status;
            }
        }
        List<MsgConv> out = new ArrayList<MsgConv>(map.values());
        out.addAll(created);
        List<MsgConv> keep = new ArrayList<MsgConv>();
        for (MsgConv v : out) {
            if (!forThread && blocked.contains(norm(v.address))) {
                continue;
            }
            v.pinned = pinned.contains(v.key);
            v.muted = muted.contains(muteKey(v));
            v.archived = archived.contains(v.key);
            if (v.unread == 0 && forced.contains(v.key)) {
                v.unread = 1;
            }
            v.hasDraft = MsgPrefs.draft(c, muteKey(v)).length() > 0;
            v.name = MsgContacts.lookup(c, v.address);
            v.known = v.name != null;
            v.cat = v.lastOut ? 0 : MsgClassify.category(v.address, v.snippet, v.known);
            keep.add(v);
        }
        Collections.sort(keep, new Comparator<MsgConv>() {
            @Override public int compare(MsgConv a, MsgConv b) {
                if (a.pinned != b.pinned) {
                    return a.pinned ? -1 : 1;
                }
                return a.date == b.date ? 0 : (a.date > b.date ? -1 : 1);
            }
        });
        return keep;
    }

    /** The conversation for a number, or an empty one when there is no history yet. */
    static MsgConv findConv(Context c, String address) {
        String nk = norm(address);
        for (MsgConv v : build(c, true)) {
            if (norm(v.address).equals(nk)) {
                return v;
            }
        }
        MsgConv n = new MsgConv();
        n.key = "a" + nk;
        n.address = address == null ? "" : address;
        n.name = MsgContacts.lookup(c, n.address);
        n.known = n.name != null;
        return n;
    }

    static List<MsgItem> loadThread(Context c, MsgConv conv) {
        List<MsgItem> out = new ArrayList<MsgItem>();
        Set<String> hiddenMsgs = Cfg.set(c, MsgPrefs.HIDDEN_MSG);
        Long h = MsgPrefs.hiddenConvs(c).get(conv.key);
        long hts = h == null ? 0L : h.longValue();
        if (!conv.threads.isEmpty()) {
            StringBuilder in = new StringBuilder();
            for (Long t : conv.threads) {
                if (in.length() > 0) {
                    in.append(',');
                }
                in.append(t.longValue());
            }
            Cursor cur = null;
            try {
                cur = c.getContentResolver().query(SMS, COLS, "thread_id IN (" + in + ") AND type<>3", null, "date ASC");
                while (cur != null && cur.moveToNext()) {
                    MsgItem m = read(cur);
                    if (m.date <= hts || hiddenMsgs.contains(String.valueOf(m.id))) {
                        continue;
                    }
                    out.add(m);
                }
            } catch (Throwable ignored) {
                // permission denied
            } finally {
                if (cur != null) {
                    cur.close();
                }
            }
        }
        String nk = norm(conv.address);
        for (MsgItem m : MsgLocalDb.get(c).all()) {
            if (norm(m.address).equals(nk) && m.date > hts && !hiddenMsgs.contains(String.valueOf(m.id))) {
                out.add(m);
            }
        }
        Collections.sort(out, new Comparator<MsgItem>() {
            @Override public int compare(MsgItem a, MsgItem b) {
                return a.date == b.date ? 0 : (a.date < b.date ? -1 : 1);
            }
        });
        return out;
    }

    static List<MsgItem> search(Context c, String q) {
        List<MsgItem> out = new ArrayList<MsgItem>();
        if (q == null || q.trim().length() == 0) {
            return out;
        }
        String term = q.trim();
        boolean group = MsgPrefs.group(c);
        Map<String, Long> hidden = MsgPrefs.hiddenConvs(c);
        Set<String> hiddenMsgs = Cfg.set(c, MsgPrefs.HIDDEN_MSG);
        Set<String> blocked = Cfg.set(c, MsgPrefs.BLOCKED);
        String like = "%" + term + "%";
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(SMS, COLS, "type<>3 AND (body LIKE ? OR address LIKE ?)",
                    new String[]{like, like}, "date DESC LIMIT 250");
            while (cur != null && cur.moveToNext()) {
                MsgItem m = read(cur);
                Long h = hidden.get(convKey(group, m.address, m.thread));
                if (hiddenMsgs.contains(String.valueOf(m.id)) || (h != null && m.date <= h.longValue())
                        || blocked.contains(norm(m.address))) {
                    continue;
                }
                out.add(m);
            }
        } catch (Throwable ignored) {
            // permission denied
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
        String low = term.toLowerCase(Locale.getDefault());
        for (MsgItem m : MsgLocalDb.get(c).all()) {
            if (!hiddenMsgs.contains(String.valueOf(m.id)) && (m.body.toLowerCase(Locale.getDefault()).contains(low)
                    || m.address.contains(term))) {
                out.add(m);
            }
        }
        Collections.sort(out, new Comparator<MsgItem>() {
            @Override public int compare(MsgItem a, MsgItem b) {
                return a.date == b.date ? 0 : (a.date > b.date ? -1 : 1);
            }
        });
        return out;
    }

    // ---------------- state changes ----------------

    static void markRead(Context c, MsgConv conv) {
        MsgPrefs.setReadTs(c, conv.key, Math.max(System.currentTimeMillis(), conv.date));
        MsgPrefs.remove(c, MsgPrefs.FORCE_UNREAD, conv.key);
        if (isDefault(c)) {
            for (Long t : conv.threads) {
                try {
                    ContentValues cv = new ContentValues();
                    cv.put("read", 1);
                    cv.put("seen", 1);
                    c.getContentResolver().update(SMS, cv, "thread_id=" + t.longValue() + " AND read=0", null);
                } catch (Throwable ignored) {
                    // not allowed
                }
            }
        }
    }

    static void markUnread(Context c, MsgConv conv) {
        MsgPrefs.setReadTs(c, conv.key, 0L);
        MsgPrefs.add(c, MsgPrefs.FORCE_UNREAD, conv.key);
        if (isDefault(c) && !conv.threads.isEmpty()) {
            StringBuilder in = new StringBuilder();
            for (Long t : conv.threads) {
                if (in.length() > 0) {
                    in.append(',');
                }
                in.append(t.longValue());
            }
            Cursor cur = null;
            try {
                cur = c.getContentResolver().query(SMS, new String[]{"_id"}, "type=1 AND thread_id IN (" + in + ")", null,
                        "date DESC LIMIT 1");
                if (cur != null && cur.moveToFirst()) {
                    ContentValues cv = new ContentValues();
                    cv.put("read", 0);
                    c.getContentResolver().update(Uri.parse("content://sms/" + cur.getLong(0)), cv, null, null);
                }
            } catch (Throwable ignored) {
                // not allowed
            } finally {
                if (cur != null) {
                    cur.close();
                }
            }
        }
    }

    private static void forget(Context c, String key) {
        MsgPrefs.remove(c, MsgPrefs.PINNED, key);
        MsgPrefs.remove(c, MsgPrefs.MUTED, key);
        MsgPrefs.remove(c, MsgPrefs.ARCHIVED, key);
        MsgPrefs.remove(c, MsgPrefs.FORCE_UNREAD, key);
        MsgPrefs.setDraft(c, key, "");
    }

    /** Returns true when the messages were really deleted, false when they were only hidden inside this app. */
    static boolean deleteConversation(Context c, MsgConv conv) {
        forget(c, conv.key);
        MsgPrefs.setDraft(c, muteKey(conv), "");
        String nk = norm(conv.address);
        for (MsgItem m : MsgLocalDb.get(c).all()) {
            if (norm(m.address).equals(nk)) {
                MsgLocalDb.get(c).delete(-m.id);
            }
        }
        if (isDefault(c)) {
            boolean ok = true;
            for (Long t : conv.threads) {
                try {
                    c.getContentResolver().delete(SMS, "thread_id=" + t.longValue(), null);
                } catch (Throwable e) {
                    ok = false;
                }
            }
            if (ok) {
                return true;
            }
        }
        MsgPrefs.hideConv(c, conv.key, Math.max(conv.date, System.currentTimeMillis()));
        return false;
    }

    static boolean deleteMessage(Context c, MsgItem m) {
        MsgPrefs.remove(c, MsgPrefs.STARRED, String.valueOf(m.id));
        if (m.local) {
            MsgLocalDb.get(c).delete(-m.id);
            return true;
        }
        if (isDefault(c)) {
            try {
                int n = c.getContentResolver().delete(Uri.parse("content://sms/" + m.id), null, null);
                if (n > 0) {
                    return true;
                }
            } catch (Throwable ignored) {
                // fall back to hiding
            }
        }
        MsgPrefs.add(c, MsgPrefs.HIDDEN_MSG, String.valueOf(m.id));
        return false;
    }

    static long insertValues(Context c, ContentValues cv) {
        try {
            Uri u = c.getContentResolver().insert(SMS, cv);
            if (u != null) {
                return ContentUris.parseId(u);
            }
        } catch (Throwable ignored) {
            // not the default app
        }
        return 0;
    }

    static long insertOut(Context c, String address, String body, long date, int type) {
        ContentValues cv = new ContentValues();
        cv.put("address", address);
        cv.put("body", body);
        cv.put("date", Long.valueOf(date));
        cv.put("read", 1);
        cv.put("seen", 1);
        cv.put("type", Integer.valueOf(type));
        return insertValues(c, cv);
    }

    static void setType(Context c, long mid, int type) {
        if (mid == 0) {
            return;
        }
        if (mid < 0) {
            MsgLocalDb.get(c).setType(-mid, type);
            return;
        }
        try {
            ContentValues cv = new ContentValues();
            cv.put("type", Integer.valueOf(type));
            c.getContentResolver().update(Uri.parse("content://sms/" + mid), cv, null, null);
        } catch (Throwable ignored) {
            // not allowed
        }
    }

    static void setStatus(Context c, long mid, int status) {
        if (mid == 0) {
            return;
        }
        if (mid < 0) {
            MsgLocalDb.get(c).setStatus(-mid, status);
            return;
        }
        try {
            ContentValues cv = new ContentValues();
            cv.put("status", Integer.valueOf(status));
            c.getContentResolver().update(Uri.parse("content://sms/" + mid), cv, null, null);
        } catch (Throwable ignored) {
            // not allowed
        }
    }

    static int typeOf(Context c, long mid) {
        if (mid == 0) {
            return 0;
        }
        if (mid < 0) {
            for (MsgItem m : MsgLocalDb.get(c).all()) {
                if (m.id == mid) {
                    return m.type;
                }
            }
            return 0;
        }
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(Uri.parse("content://sms/" + mid), new String[]{"type"}, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                return cur.getInt(0);
            }
        } catch (Throwable ignored) {
            // unknown
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
        return 0;
    }

    static void autoDelete(Context c) {
        int days = MsgPrefs.autoDelete(c);
        if (days <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - Cfg.sp(c).getLong(MsgPrefs.LAST_AUTODEL, 0L) < 6L * 3600000L) {
            return;
        }
        Cfg.sp(c).edit().putLong(MsgPrefs.LAST_AUTODEL, now).apply();
        long cutoff = now - days * 86400000L;
        MsgLocalDb.get(c).deleteOlder(cutoff);
        if (isDefault(c)) {
            try {
                c.getContentResolver().delete(SMS, "date<" + cutoff, null);
            } catch (Throwable ignored) {
                // not allowed
            }
        }
    }

    static List<String> blockedList(Context c) {
        List<String> l = new ArrayList<String>(Cfg.set(c, MsgPrefs.BLOCKED));
        Collections.sort(l);
        return l;
    }

    static boolean isBlocked(Context c, String address) {
        return MsgPrefs.in(c, MsgPrefs.BLOCKED, norm(address));
    }

    /** Mute state is keyed by number so notifications (which do not know the thread) can check it. */
    static String muteKey(MsgConv v) {
        return "a" + norm(v.address);
    }

    static String stamp(long t) {
        return MsgUi.stamp(t);
    }
}

/** JSON backup of every message to the Download folder, and restore from it. */
final class MsgBackup {
    private MsgBackup() {}

    static File dir() {
        return new File(Environment.getExternalStorageDirectory(), "Download");
    }

    static File export(Context c) throws Exception {
        JSONArray arr = new JSONArray();
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(MsgStore.SMS, new String[]{"address", "body", "date", "type", "read", "status"},
                    "type<>3", null, "date ASC");
            while (cur != null && cur.moveToNext()) {
                JSONObject o = new JSONObject();
                o.put("a", cur.getString(0) == null ? "" : cur.getString(0));
                o.put("b", cur.getString(1) == null ? "" : cur.getString(1));
                o.put("d", cur.getLong(2));
                o.put("t", cur.getInt(3));
                o.put("r", cur.getInt(4));
                o.put("s", cur.getInt(5));
                arr.put(o);
            }
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
        for (MsgItem m : MsgLocalDb.get(c).all()) {
            JSONObject o = new JSONObject();
            o.put("a", m.address);
            o.put("b", m.body);
            o.put("d", m.date);
            o.put("t", m.type);
            o.put("r", 1);
            o.put("s", m.status);
            arr.put(o);
        }
        JSONObject root = new JSONObject();
        root.put("app", "Lumen Messages");
        root.put("version", 1);
        root.put("count", arr.length());
        root.put("messages", arr);
        File d = dir();
        d.mkdirs();
        File f = new File(d, "LumenMessages_backup_" + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date()) + ".json");
        OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
        try {
            w.write(root.toString());
        } finally {
            w.close();
        }
        return f;
    }

    static List<File> backups() {
        List<File> out = new ArrayList<File>();
        File[] fs = dir().listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f.getName().startsWith("LumenMessages_backup_") && f.getName().endsWith(".json")) {
                    out.add(f);
                }
            }
        }
        Collections.sort(out, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return b.getName().compareTo(a.getName());
            }
        });
        return out;
    }

    /** Restores into the SMS provider (needs the default-app role). Returns how many messages were added. */
    static int restore(Context c, File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
            }
        } finally {
            in.close();
        }
        JSONObject root = new JSONObject(new String(bo.toByteArray(), "UTF-8"));
        JSONArray arr = root.getJSONArray("messages");
        int added = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String addr = o.optString("a", "");
            String body = o.optString("b", "");
            long date = o.optLong("d", 0L);
            int type = o.optInt("t", 1);
            if (addr.length() == 0 || type == 3) {
                continue;
            }
            Cursor q = null;
            boolean exists = false;
            try {
                q = c.getContentResolver().query(MsgStore.SMS, new String[]{"_id"}, "date=? AND address=? AND type=?",
                        new String[]{String.valueOf(date), addr, String.valueOf(type)}, null);
                exists = q != null && q.moveToFirst();
            } finally {
                if (q != null) {
                    q.close();
                }
            }
            if (exists) {
                continue;
            }
            ContentValues cv = new ContentValues();
            cv.put("address", addr);
            cv.put("body", body);
            cv.put("date", Long.valueOf(date));
            cv.put("type", Integer.valueOf(type));
            cv.put("read", Integer.valueOf(o.optInt("r", 1)));
            cv.put("status", Integer.valueOf(o.optInt("s", -1)));
            if (MsgStore.insertValues(c, cv) != 0) {
                added++;
            }
        }
        return added;
    }
}
