package com.lumen.launcher;

import android.content.Context;
import android.util.Base64;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.HttpsURLConnection;

/**
 * Cross-device room chat through the Lumen Supabase backend. Anyone with the same room code reads and writes the same
 * channel; everything (text, file names, file bytes) is AES-encrypted with a key derived from the code, so the relay
 * only sees noise. Messages are kept on the server.
 */
final class OnlineSyncMessenger {
    static final String BASE = "https://aqnzcduzpddajjycdone.supabase.co";
    // Public anon key: safe to ship, it can only do what the lm_ row policies allow.
    static final String ANON = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImFxbnpjZHV6cGRkYWpqeWNkb25lIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTEyOTc2MjYsImV4cCI6MjEwNjg3MzYyNn0.hh5QDz4SxNOkOJSS0McusEEFQ8TimNgRBheZFu5qoik";

    static final class Msg {
        String id;
        long time;
        String sender;
        String name;
        String text;
        String fileName;
        String fileUrl;
        boolean image;
    }

    private final Context ctx;
    private final String topic;
    private final SecretKeySpec key;
    final String me;
    private final SecureRandom rnd = new SecureRandom();

    OnlineSyncMessenger(Context c, String roomCode, String myId) throws Exception {
        ctx = c.getApplicationContext();
        me = myId;
        String code = roomCode.trim().toUpperCase(java.util.Locale.US);
        byte[] h = MessageDigest.getInstance("SHA-256").digest(("lumen-room:" + code).getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder("lumen-");
        for (int i = 0; i < 12; i++) {
            sb.append(String.format("%02x", h[i]));
        }
        topic = sb.toString();
        SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
        byte[] k = f.generateSecret(new PBEKeySpec(code.toCharArray(), "lumen-salt-v1".getBytes("UTF-8"), 2000, 128)).getEncoded();
        key = new SecretKeySpec(k, "AES");
    }

    static String newRoomCode() {
        String a = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            sb.append(a.charAt(r.nextInt(a.length())));
        }
        return sb.toString();
    }

    private byte[] enc(byte[] plain) throws Exception {
        byte[] iv = new byte[16];
        rnd.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, key, new IvParameterSpec(iv));
        byte[] ct = c.doFinal(plain);
        byte[] out = new byte[16 + ct.length];
        System.arraycopy(iv, 0, out, 0, 16);
        System.arraycopy(ct, 0, out, 16, ct.length);
        return out;
    }

    private byte[] dec(byte[] data) throws Exception {
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.DECRYPT_MODE, key, new IvParameterSpec(data, 0, 16));
        return c.doFinal(data, 16, data.length - 16);
    }

    private HttpsURLConnection open(String url, String method) throws Exception {
        HttpsURLConnection c = (HttpsURLConnection) new java.net.URL(url).openConnection();
        c.setSSLSocketFactory(Tls12SocketFactory.get(ctx));
        c.setRequestMethod(method);
        if (url.startsWith(BASE)) {
            c.setRequestProperty("apikey", ANON);
            c.setRequestProperty("Authorization", "Bearer " + ANON);
        }
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        return c;
    }

    private String meta(String name, String text, String fileName, boolean image) throws Exception {
        JSONObject j = new JSONObject();
        j.put("s", me);
        j.put("n", name);
        j.put("t", text == null ? "" : text);
        j.put("f", fileName == null ? "" : fileName);
        j.put("i", image);
        return Base64.encodeToString(enc(j.toString().getBytes("UTF-8")), Base64.NO_WRAP);
    }

    private void insert(String metaB64, String filePath) throws Exception {
        HttpsURLConnection c = open(BASE + "/rest/v1/lm_room_msgs", "POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Prefer", "return=minimal");
        JSONObject j = new JSONObject();
        j.put("room", topic);
        j.put("meta", metaB64);
        if (filePath != null) {
            j.put("file_path", filePath);
        }
        byte[] body = j.toString().getBytes("UTF-8");
        OutputStream o = c.getOutputStream();
        o.write(body);
        o.close();
        check(c);
    }

    void sendText(String name, String text) throws Exception {
        insert(meta(name, text, null, false), null);
    }

    void sendFile(String name, String fileName, byte[] bytes, boolean image) throws Exception {
        byte[] body = enc(bytes);
        if (body.length > 15 * 1024 * 1024) {
            throw new Exception("File is over 15 MB");
        }
        String path = topic + "/" + java.util.UUID.randomUUID().toString() + ".bin";
        HttpsURLConnection c = open(BASE + "/storage/v1/object/lm-files/" + path, "POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/octet-stream");
        c.setFixedLengthStreamingMode(body.length);
        OutputStream o = c.getOutputStream();
        o.write(body);
        o.close();
        check(c);
        insert(meta(name, "", fileName, image), path);
    }

    private static void check(HttpsURLConnection c) throws Exception {
        int code = c.getResponseCode();
        c.disconnect();
        if (code >= 300) {
            throw new Exception("Server answered " + code);
        }
    }

    List<Msg> poll() throws Exception {
        HttpsURLConnection c = open(BASE + "/rest/v1/lm_room_msgs?select=id,meta,file_path,created_at&order=id.asc&limit=300&room=eq." + topic, "GET");
        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
        StringBuilder all = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) {
            all.append(line);
        }
        r.close();
        c.disconnect();
        List<Msg> out = new ArrayList<Msg>();
        org.json.JSONArray arr = new org.json.JSONArray(all.toString());
        java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
        iso.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        for (int i = 0; i < arr.length(); i++) {
            try {
                JSONObject j = arr.getJSONObject(i);
                byte[] raw = dec(Base64.decode(j.optString("meta"), Base64.DEFAULT));
                JSONObject m = new JSONObject(new String(raw, "UTF-8"));
                Msg x = new Msg();
                x.id = j.optString("id");
                String ts = j.optString("created_at");
                try {
                    x.time = iso.parse(ts.length() >= 19 ? ts.substring(0, 19) : ts).getTime();
                } catch (Throwable e) {
                    x.time = System.currentTimeMillis();
                }
                x.sender = m.optString("s");
                x.name = m.optString("n");
                x.text = m.optString("t");
                x.fileName = m.optString("f");
                x.image = m.optBoolean("i");
                String fp = j.optString("file_path", "");
                if (fp.length() > 0 && !"null".equals(fp)) {
                    x.fileUrl = BASE + "/storage/v1/object/public/lm-files/" + fp;
                }
                out.add(x);
            } catch (Throwable ignored) {
                // not ours or wrong key
            }
        }
        return out;
    }

    byte[] download(String url) throws Exception {
        HttpsURLConnection c = open(url, "GET");
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
        }
        in.close();
        return dec(bo.toByteArray());
    }
}
