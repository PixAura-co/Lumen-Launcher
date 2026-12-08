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
 * Cross-device room chat over the public ntfy.sh relay. Anyone with the same room code reads and writes the same
 * channel; everything (text, file names, file bytes) is AES-encrypted with a key derived from the code, so the relay
 * only sees noise. Messages and files expire on the server after about 12 hours.
 */
final class OnlineSyncMessenger {
    static final String HOST = "https://ntfy.sh/";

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

    void sendText(String name, String text) throws Exception {
        HttpsURLConnection c = open(HOST + topic, "POST");
        c.setDoOutput(true);
        byte[] body = meta(name, text, null, false).getBytes("UTF-8");
        OutputStream o = c.getOutputStream();
        o.write(body);
        o.close();
        check(c);
    }

    void sendFile(String name, String fileName, byte[] bytes, boolean image) throws Exception {
        HttpsURLConnection c = open(HOST + topic, "PUT");
        c.setDoOutput(true);
        c.setRequestProperty("X-Message", meta(name, "", fileName, image));
        c.setRequestProperty("Filename", "lumen.bin");
        byte[] body = enc(bytes);
        c.setFixedLengthStreamingMode(body.length);
        OutputStream o = c.getOutputStream();
        o.write(body);
        o.close();
        check(c);
    }

    private static void check(HttpsURLConnection c) throws Exception {
        int code = c.getResponseCode();
        c.disconnect();
        if (code >= 300) {
            throw new Exception("Relay answered " + code);
        }
    }

    List<Msg> poll() throws Exception {
        HttpsURLConnection c = open(HOST + topic + "/json?poll=1&since=12h", "GET");
        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
        List<Msg> out = new ArrayList<Msg>();
        String line;
        while ((line = r.readLine()) != null) {
            try {
                JSONObject j = new JSONObject(line);
                if (!"message".equals(j.optString("event"))) {
                    continue;
                }
                byte[] raw = dec(Base64.decode(j.optString("message"), Base64.DEFAULT));
                JSONObject m = new JSONObject(new String(raw, "UTF-8"));
                Msg x = new Msg();
                x.id = j.optString("id");
                x.time = j.optLong("time") * 1000L;
                x.sender = m.optString("s");
                x.name = m.optString("n");
                x.text = m.optString("t");
                x.fileName = m.optString("f");
                x.image = m.optBoolean("i");
                JSONObject a = j.optJSONObject("attachment");
                if (a != null) {
                    x.fileUrl = a.optString("url");
                }
                out.add(x);
            } catch (Throwable ignored) {
                // not ours or wrong key
            }
        }
        r.close();
        c.disconnect();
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
