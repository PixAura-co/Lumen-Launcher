package com.lumen.launcher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;

/**
 * Online brain for Lumi (Groq's OpenAI-compatible API). The key is typed in Lumi settings and kept only in this
 * phone's private preferences; it is never part of the source code or the APK.
 */
final class LumenAI {
    private LumenAI() {}

    static final String KEY = "groq_key";
    static final String MODEL = "groq_model";
    static final String USE = "groq_on";
    static final String DEFAULT_MODEL = "llama-3.3-70b-versatile";
    private static final String BASE = "https://api.groq.com/openai/v1";

    private static final List<String[]> history = new ArrayList<String[]>();

    static String key(Context c) {
        return Cfg.str(c, KEY, "").trim();
    }

    static String model(Context c) {
        return Cfg.str(c, MODEL, DEFAULT_MODEL);
    }

    static boolean ready(Context c) {
        return Cfg.bool(c, USE, true) && key(c).length() > 0;
    }

    static synchronized void forget() {
        history.clear();
    }

    /** Blocking. Keeps a short running conversation so follow-up questions work. */
    static synchronized String chat(Context c, String q) throws Exception {
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content",
                "You are Lumi, the assistant built into Lumen OS on an Android phone. Answer briefly and clearly in plain text, "
                        + "no markdown tables. Today is " + new java.text.SimpleDateFormat("EEEE d MMMM yyyy", java.util.Locale.US).format(new java.util.Date())
                        + ". The user is in Nigeria unless they say otherwise."));
        for (String[] h : history) {
            msgs.put(new JSONObject().put("role", h[0]).put("content", h[1]));
        }
        msgs.put(new JSONObject().put("role", "user").put("content", q));
        JSONObject body = new JSONObject().put("model", model(c)).put("messages", msgs).put("temperature", 0.6).put("max_tokens", 600);
        JSONObject res = new JSONObject(call(c, "/chat/completions", body.toString()));
        String out = res.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim();
        history.add(new String[]{"user", q});
        history.add(new String[]{"assistant", out});
        while (history.size() > 12) {
            history.remove(0);
        }
        return out;
    }

    /** Chat-capable models the key can use, fetched live. */
    static List<String> models(Context c) throws Exception {
        JSONObject res = new JSONObject(call(c, "/models", null));
        JSONArray d = res.getJSONArray("data");
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < d.length(); i++) {
            String id = d.getJSONObject(i).optString("id");
            String lid = id.toLowerCase(java.util.Locale.US);
            if (id.length() > 0 && !lid.contains("whisper") && !lid.contains("tts") && !lid.contains("guard") && !lid.contains("embed")) {
                out.add(id);
            }
        }
        Collections.sort(out);
        return out;
    }

    private static String call(Context c, String path, String post) throws Exception {
        HttpsURLConnection h = (HttpsURLConnection) new java.net.URL(BASE + path).openConnection();
        h.setSSLSocketFactory(Tls12SocketFactory.get(c));
        h.setConnectTimeout(15000);
        h.setReadTimeout(40000);
        h.setRequestProperty("Authorization", "Bearer " + key(c));
        h.setRequestProperty("User-Agent", "LumenLauncher/1.0");
        h.setRequestProperty("Accept", "application/json");
        if (post != null) {
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            OutputStream os = h.getOutputStream();
            os.write(post.getBytes("UTF-8"));
            os.close();
        }
        int code = h.getResponseCode();
        InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            sb.append(line);
        }
        br.close();
        if (code >= 400) {
            String msg = "Error " + code;
            try {
                msg = new JSONObject(sb.toString()).getJSONObject("error").getString("message");
            } catch (Throwable ignored) {
                // keep the generic message
            }
            throw new Exception(code == 401 ? "The key was rejected. Check it in Lumi settings." : msg);
        }
        return sb.toString();
    }
}
