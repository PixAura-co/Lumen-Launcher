package com.lumen.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import javax.net.ssl.HttpsURLConnection;

/** Preference keys for the online Messages app (kept out of Cfg on purpose). Values live in the same prefs file. */
final class MsgCfg {
    private MsgCfg() {}

    static final String URL = "msg_url";
    static final String KEY = "msg_key";
    static final String USER = "msg_user";
    static final String NAME = "msg_name";

    /** handle -> display name, filled from lm_users. */
    static final Map<String, String> NAMES = new HashMap<String, String>();
    static long namesAt;

    static String url(Context c) {
        String u = Cfg.str(c, URL, "").trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }

    static String key(Context c) {
        return Cfg.str(c, KEY, "").trim();
    }

    static String user(Context c) {
        return Cfg.str(c, USER, "");
    }

    static String name(Context c) {
        return Cfg.str(c, NAME, "");
    }

    static boolean configured(Context c) {
        return url(c).startsWith("https://") && key(c).length() > 10 && user(c).length() > 0;
    }

    static boolean validHandle(String h) {
        return h != null && h.matches("[a-z0-9_.-]{2,24}");
    }

    static String display(String handle) {
        String n = NAMES.get(handle);
        return n == null || n.length() == 0 ? handle : n;
    }
}

/** Shared helpers for the Messages and Phone screens. */
final class MsgUi {
    private MsgUi() {}

    private static boolean has(Activity a, int flag) {
        return (a.getWindow().getAttributes().flags & flag) != 0;
    }

    /** Status bar height only when the window actually draws under it (fullscreen / translucent). */
    static int topInset(Activity a) {
        return has(a, WindowManager.LayoutParams.FLAG_FULLSCREEN) || has(a, WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                ? Insets.statusBar(a) : 0;
    }

    static int botInset(Activity a) {
        return has(a, WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION) ? Insets.navBar(a) : 0;
    }

    static EditText field(Context c, String hint, String value, boolean multiline) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setTextColor(Ui.FG);
        e.setHintTextColor(Ui.SUB);
        e.setTextSize(16);
        e.setSingleLine(!multiline);
        e.setInputType(multiline ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setBackground(Ui.rounded(Ui.light ? 0x14000000 : 0x26FFFFFF, Cfg.dp(c, 12)));
        e.setPadding(Cfg.dp(c, 12), Cfg.dp(c, 9), Cfg.dp(c, 12), Cfg.dp(c, 9));
        return e;
    }

    static String stamp(long t) {
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(t);
        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) {
            return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(t));
        }
        long days = (now.getTimeInMillis() - t) / 86400000L;
        if (days < 2) {
            return "Yesterday";
        }
        if (days < 7) {
            return new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date(t));
        }
        return new SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(new Date(t));
    }

    static String initials(String n) {
        n = n == null ? "" : n.trim();
        if (n.length() == 0) {
            return "?";
        }
        String[] p = n.split("\\s+");
        String s = p[0].substring(0, 1);
        if (p.length > 1) {
            s += p[p.length - 1].substring(0, 1);
        }
        return s.toUpperCase(Locale.getDefault());
    }

    static String human(long b) {
        if (b < 1024) {
            return b + " B";
        }
        if (b < 1024 * 1024) {
            return (b / 1024) + " KB";
        }
        return String.format(Locale.US, "%.1f MB", b / 1048576f);
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final int CENTER = Gravity.CENTER;
}

/** Round gradient avatar with initials. */
final class AvatarView extends View {
    private static final int[][] PAL = {{0xFFFF9F0A, 0xFFFF6A00}, {0xFF5E5CE6, 0xFF3634A3}, {0xFF30B0C7, 0xFF0A84FF},
            {0xFFFF375F, 0xFFC4204A}, {0xFF34C759, 0xFF248A3D}, {0xFFBF5AF2, 0xFF8944AB}};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String text = "?";
    private int idx;

    AvatarView(Context c) {
        super(c);
    }

    void setName(String name) {
        text = MsgUi.initials(name);
        idx = name == null ? 0 : Math.abs(name.hashCode()) % PAL.length;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, 0, h, PAL[idx][0], PAL[idx][1], Shader.TileMode.CLAMP));
        cv.drawCircle(w / 2, h / 2, Math.min(w, h) / 2, p);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.min(w, h) * (text.length() > 1 ? 0.38f : 0.46f));
        p.setFakeBoldText(true);
        cv.drawText(text, w / 2, h / 2 - (p.ascent() + p.descent()) / 2, p);
        p.setFakeBoldText(false);
    }
}

/** Small drawn icons used by the Messages and Phone chrome. */
final class MsgIcon extends View {
    static final int PLUS = 0, SEND = 1, DELETE = 2, STAR = 3, CLOCK = 4, PERSON = 5, KEYPAD = 6, INFO = 7, CHEV_BACK = 8,
            CALL = 9, CHAT = 10, SEARCH = 11, FILE = 12, COMPOSE = 13;
    private final int kind;
    private int color;
    private boolean filled;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    MsgIcon(Context c, int kind, int color) {
        super(c);
        this.kind = kind;
        this.color = color;
    }

    void set(int color, boolean filled) {
        this.color = color;
        this.filled = filled;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        cv.save();
        cv.translate((getWidth() - 24 * s) / 2f, (getHeight() - 24 * s) / 2f);
        cv.scale(s, s);
        p.setColor(color);
        p.setStrokeWidth(1.9f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.STROKE);
        path.reset();
        switch (kind) {
            case PLUS:
                cv.drawLine(12, 5, 12, 19, p);
                cv.drawLine(5, 12, 19, 12, p);
                break;
            case SEND:
                p.setStrokeWidth(2.4f);
                cv.drawLine(12, 19, 12, 6, p);
                cv.drawLine(6, 11.5f, 12, 5.5f, p);
                cv.drawLine(18, 11.5f, 12, 5.5f, p);
                break;
            case DELETE:
                path.moveTo(9, 6);
                path.lineTo(20, 6);
                path.lineTo(20, 18);
                path.lineTo(9, 18);
                path.lineTo(3.5f, 12);
                path.close();
                cv.drawPath(path, p);
                cv.drawLine(11.5f, 9.5f, 16, 14.5f, p);
                cv.drawLine(16, 9.5f, 11.5f, 14.5f, p);
                break;
            case STAR:
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    float rad = i % 2 == 0 ? 9.5f : 4.1f;
                    float x = (float) (12 + Math.cos(a) * rad);
                    float y = (float) (12.8 + Math.sin(a) * rad);
                    if (i == 0) {
                        path.moveTo(x, y);
                    } else {
                        path.lineTo(x, y);
                    }
                }
                path.close();
                p.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                cv.drawPath(path, p);
                break;
            case CLOCK:
                p.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                cv.drawCircle(12, 12, 9, p);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(filled ? 0xFF000000 : color);
                p.setAlpha(filled ? 140 : 255);
                cv.drawLine(12, 6.5f, 12, 12, p);
                cv.drawLine(12, 12, 16, 14, p);
                break;
            case PERSON:
                p.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                cv.drawCircle(12, 8, 4, p);
                r.set(4.5f, 14, 19.5f, 21);
                cv.drawRoundRect(r, 5, 5, p);
                break;
            case KEYPAD:
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 4; j++) {
                        cv.drawCircle(6 + i * 6, 4.5f + j * 5, filled ? 2.1f : 1.7f, p);
                    }
                }
                break;
            case INFO:
                cv.drawCircle(12, 12, 9, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(12, 8, 1.2f, p);
                p.setStyle(Paint.Style.STROKE);
                cv.drawLine(12, 11, 12, 17, p);
                break;
            case CHEV_BACK:
                p.setStrokeWidth(2.6f);
                cv.drawLine(15, 4.5f, 7.5f, 12, p);
                cv.drawLine(7.5f, 12, 15, 19.5f, p);
                break;
            case CALL:
                p.setStyle(Paint.Style.FILL);
                path.moveTo(6.5f, 3.5f);
                path.lineTo(9.5f, 3.5f);
                path.lineTo(10.8f, 8f);
                path.lineTo(8.8f, 9.6f);
                path.quadTo(10.5f, 13.6f, 14.4f, 15.2f);
                path.lineTo(16f, 13.2f);
                path.lineTo(20.5f, 14.5f);
                path.lineTo(20.5f, 17.5f);
                path.quadTo(20f, 21f, 16.5f, 20.6f);
                path.quadTo(5.5f, 18.5f, 3.4f, 7.5f);
                path.quadTo(3f, 4f, 6.5f, 3.5f);
                path.close();
                cv.drawPath(path, p);
                break;
            case CHAT:
                p.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                r.set(3, 4, 21, 17);
                cv.drawRoundRect(r, 6, 6, p);
                path.moveTo(7, 16.5f);
                path.lineTo(5.5f, 21);
                path.lineTo(11, 17);
                cv.drawPath(path, p);
                break;
            case SEARCH:
                cv.drawCircle(10.5f, 10.5f, 6, p);
                cv.drawLine(15, 15, 20, 20, p);
                break;
            case FILE:
                path.moveTo(6, 3);
                path.lineTo(14, 3);
                path.lineTo(19, 8);
                path.lineTo(19, 21);
                path.lineTo(6, 21);
                path.close();
                cv.drawPath(path, p);
                cv.drawLine(14, 3, 14, 8, p);
                cv.drawLine(14, 8, 19, 8, p);
                break;
            default:
                r.set(4, 6, 18, 20);
                cv.drawRoundRect(r, 3, 3, p);
                cv.drawLine(11, 13, 20, 4, p);
                break;
        }
        cv.restore();
    }
}

/** Supabase REST/storage client over HttpURLConnection (blocking; call from a worker thread). */
final class MsgApi {
    private MsgApi() {}

    static final int MAX_FILE = 12 * 1024 * 1024;

    static final class Msg {
        long id;
        String sender = "";
        String recipient = "";
        String body = "";
        String fileUrl = "";
        String fileName = "";
        String fileMime = "";
        long fileSize;
        long time;
        boolean read;
    }

    static final class User {
        String handle;
        String name;
    }

    static final class Conv {
        String other;
        Msg last;
        int unread;
    }

    private static HttpURLConnection open(Context c, String method, String full, String contentType, String prefer) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(full).openConnection();
        if (h instanceof HttpsURLConnection) {
            try {
                ((HttpsURLConnection) h).setSSLSocketFactory(Tls12SocketFactory.get(c));
            } catch (Exception e) {
                throw new IOException("TLS setup failed: " + e.getMessage());
            }
        }
        h.setRequestMethod(method);
        h.setConnectTimeout(15000);
        h.setReadTimeout(40000);
        String key = MsgCfg.key(c);
        h.setRequestProperty("apikey", key);
        h.setRequestProperty("Authorization", "Bearer " + key);
        h.setRequestProperty("Accept", "application/json");
        h.setRequestProperty("User-Agent", "LumenMessages/1.0");
        if (contentType != null) {
            h.setRequestProperty("Content-Type", contentType);
        }
        if (prefer != null) {
            h.setRequestProperty("Prefer", prefer);
        }
        return h;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
        }
        in.close();
        return bo.toByteArray();
    }

    private static String finish(HttpURLConnection h) throws IOException {
        int code = h.getResponseCode();
        if (code >= 200 && code < 300) {
            InputStream in = h.getInputStream();
            return in == null ? "" : new String(readAll(in), "UTF-8");
        }
        String err = "";
        try {
            InputStream es = h.getErrorStream();
            if (es != null) {
                err = new String(readAll(es), "UTF-8");
            }
        } catch (Exception ignored) {
            // no body
        }
        throw new IOException("HTTP " + code + (err.length() > 0 ? ": " + (err.length() > 140 ? err.substring(0, 140) : err) : ""));
    }

    private static String rest(Context c, String method, String path, String body, String prefer) throws IOException {
        HttpURLConnection h = open(c, method, MsgCfg.url(c) + "/rest/v1/" + path, body == null ? null : "application/json", prefer);
        try {
            if (body != null) {
                byte[] b = body.getBytes("UTF-8");
                h.setDoOutput(true);
                h.setFixedLengthStreamingMode(b.length);
                OutputStream o = h.getOutputStream();
                o.write(b);
                o.close();
            }
            return finish(h);
        } finally {
            h.disconnect();
        }
    }

    private static String s(JSONObject o, String k) {
        return o.isNull(k) ? "" : o.optString(k, "");
    }

    static long parseTime(String s) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(s.substring(0, 19)).getTime();
        } catch (Exception e) {
            return System.currentTimeMillis();
        }
    }

    private static Msg msg(JSONObject o) {
        Msg m = new Msg();
        m.id = o.optLong("id");
        m.sender = s(o, "sender");
        m.recipient = s(o, "recipient");
        m.body = s(o, "body");
        m.fileUrl = s(o, "file_url");
        m.fileName = s(o, "file_name");
        m.fileMime = s(o, "file_mime");
        m.fileSize = o.optLong("file_size");
        m.time = parseTime(s(o, "created_at"));
        m.read = o.optBoolean("read");
        return m;
    }

    private static List<Msg> msgs(String json) throws IOException {
        List<Msg> out = new ArrayList<Msg>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                out.add(msg(a.getJSONObject(i)));
            }
        } catch (Exception e) {
            throw new IOException("Bad response");
        }
        return out;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    /** Both sides compute the same id: handles sorted in plain code-point order (matches the SQL "C" collation). */
    static String threadId(String a, String b) {
        return a.compareTo(b) < 0 ? a + "~" + b : b + "~" + a;
    }

    static void register(Context c, String handle, String name) throws IOException {
        try {
            JSONObject o = new JSONObject();
            o.put("handle", handle);
            o.put("name", name);
            rest(c, "POST", "lm_users?on_conflict=handle", o.toString(), "resolution=merge-duplicates,return=minimal");
        } catch (org.json.JSONException e) {
            throw new IOException("Bad profile");
        }
    }

    static List<User> users(Context c) throws IOException {
        List<User> out = new ArrayList<User>();
        try {
            JSONArray a = new JSONArray(rest(c, "GET", "lm_users?select=handle,name&order=name.asc&limit=500", null, null));
            synchronized (MsgCfg.NAMES) {
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    User u = new User();
                    u.handle = s(o, "handle");
                    u.name = s(o, "name");
                    out.add(u);
                    MsgCfg.NAMES.put(u.handle, u.name);
                }
            }
            MsgCfg.namesAt = System.currentTimeMillis();
        } catch (org.json.JSONException e) {
            throw new IOException("Bad response");
        }
        return out;
    }

    /** Messages of one conversation. afterId 0 returns the latest 100; otherwise only newer ones, oldest first. */
    static List<Msg> thread(Context c, String me, String other, long afterId) throws IOException {
        String t = enc(threadId(me, other));
        if (afterId <= 0) {
            List<Msg> l = msgs(rest(c, "GET", "lm_messages?select=*&thread=eq." + t + "&order=id.desc&limit=100", null, null));
            Collections.reverse(l);
            return l;
        }
        return msgs(rest(c, "GET", "lm_messages?select=*&thread=eq." + t + "&id=gt." + afterId + "&order=id.asc&limit=200", null, null));
    }

    /** Newest messages involving me, grouped per other person (newest conversation first). */
    static List<Conv> conversations(Context c, String me) throws IOException {
        List<Msg> l = msgs(rest(c, "GET", "lm_messages?select=*&or=(sender.eq." + me + ",recipient.eq." + me
                + ")&order=id.desc&limit=400", null, null));
        Map<String, Conv> map = new LinkedHashMap<String, Conv>();
        for (Msg m : l) {
            String other = m.sender.equals(me) ? m.recipient : m.sender;
            Conv cv = map.get(other);
            if (cv == null) {
                cv = new Conv();
                cv.other = other;
                cv.last = m;
                map.put(other, cv);
            }
            if (m.recipient.equals(me) && !m.read) {
                cv.unread++;
            }
        }
        return new ArrayList<Conv>(map.values());
    }

    static Msg send(Context c, String me, String other, String body, String url, String name, long size, String mime) throws IOException {
        try {
            JSONObject o = new JSONObject();
            o.put("thread", threadId(me, other));
            o.put("sender", me);
            o.put("recipient", other);
            o.put("body", body);
            if (url != null) {
                o.put("file_url", url);
                o.put("file_name", name);
                o.put("file_size", size);
                o.put("file_mime", mime);
            }
            JSONArray a = new JSONArray(rest(c, "POST", "lm_messages", o.toString(), "return=representation"));
            return msg(a.getJSONObject(0));
        } catch (org.json.JSONException e) {
            throw new IOException("Bad response");
        }
    }

    static void markRead(Context c, String me, String other) throws IOException {
        try {
            JSONObject o = new JSONObject();
            o.put("p_me", me);
            o.put("p_other", other);
            rest(c, "POST", "rpc/lm_mark_read", o.toString(), null);
        } catch (org.json.JSONException e) {
            throw new IOException("Bad request");
        }
    }

    /** Highest id I sent to `other` that they have read, or 0. */
    static long lastReadId(Context c, String me, String other) throws IOException {
        List<Msg> l = msgs(rest(c, "GET", "lm_messages?select=id&sender=eq." + me + "&recipient=eq." + other
                + "&read=eq.true&order=id.desc&limit=1", null, null));
        return l.isEmpty() ? 0 : l.get(0).id;
    }

    /** Uploads to the public lm-files bucket and returns the public URL. */
    static String upload(Context c, String path, byte[] data, String mime) throws IOException {
        String base = MsgCfg.url(c);
        String safe = path.replaceAll("[^A-Za-z0-9._/-]", "_");
        HttpURLConnection h = open(c, "POST", base + "/storage/v1/object/lm-files/" + safe, mime, null);
        try {
            h.setDoOutput(true);
            h.setFixedLengthStreamingMode(data.length);
            OutputStream o = h.getOutputStream();
            o.write(data);
            o.close();
            finish(h);
        } finally {
            h.disconnect();
        }
        return base + "/storage/v1/object/public/lm-files/" + safe;
    }
}

/** Account / server setup, usable from Messages itself and from Lumen Settings. */
final class MsgSettings {
    private MsgSettings() {}

    /** Adds one "Messages account" row to a settings group. onChange runs after a successful save. */
    static void addRows(final Context c, LinearLayout group, final Runnable onChange) {
        String u = MsgCfg.user(c);
        Ui.addTo(group, Ui.row(c, Glyph.CHAT, 0xFF0A84FF, "Messages account",
                u.length() == 0 ? "Not set up" : "@" + u + " on your Supabase", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        showSetup(c, onChange);
                    }
                }));
    }

    static void showSetup(final Context c, final Runnable done) {
        Ui.refresh(c);
        final LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText url = MsgUi.field(c, "Supabase URL (https://xxxx.supabase.co)", MsgCfg.url(c), false);
        final EditText key = MsgUi.field(c, "Supabase anon / publishable key", MsgCfg.key(c), false);
        final EditText handle = MsgUi.field(c, "Your handle (a-z 0-9 _ . -)", MsgCfg.user(c), false);
        final EditText name = MsgUi.field(c, "Display name", MsgCfg.name(c), false);
        for (EditText e : new EditText[]{url, key, handle, name}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Cfg.dp(c, 8);
            box.addView(e, lp);
        }
        new IosDialog.Builder(c).setTitle("Messages account").setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        final String u = url.getText().toString().trim();
                        final String k = key.getText().toString().trim();
                        final String hd = handle.getText().toString().trim().toLowerCase(Locale.US);
                        String nm0 = name.getText().toString().trim();
                        final String nm = nm0.length() == 0 ? hd : nm0;
                        if (!u.startsWith("https://") || k.length() < 10 || !MsgCfg.validHandle(hd)) {
                            Ui.toastLong(c, "Check the URL (https), key and handle (2-24 of a-z 0-9 _ . -)");
                            return;
                        }
                        Cfg.putStr(c, MsgCfg.URL, u);
                        Cfg.putStr(c, MsgCfg.KEY, k);
                        Cfg.putStr(c, MsgCfg.USER, hd);
                        Cfg.putStr(c, MsgCfg.NAME, nm);
                        new Thread(new Runnable() {
                            @Override public void run() {
                                String msg;
                                try {
                                    MsgApi.register(c, hd, nm);
                                    msg = "Messages ready as @" + hd;
                                } catch (Throwable t) {
                                    msg = "Saved, but could not reach the server: " + t.getMessage();
                                }
                                final String m = msg;
                                android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
                                main.post(new Runnable() {
                                    @Override public void run() {
                                        Ui.toastLong(c, m);
                                        if (done != null) {
                                            done.run();
                                        }
                                    }
                                });
                            }
                        }).start();
                    }
                }).setNegativeButton("Cancel", null).show();
    }
}
