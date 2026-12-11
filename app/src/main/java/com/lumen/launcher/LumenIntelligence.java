package com.lumen.launcher;

import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.content.IntentFilter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/**
 * Lumen Intelligence: the engine behind Lumi. It is an on-device intent engine (apps, calls, timers, toggles,
 * maths, battery, storage) with online look-ups (Wikipedia and Open-Meteo weather) for questions. It is not a
 * large language model, so it answers what it can recognise and says so otherwise.
 */
final class LumenIntelligence {
    private LumenIntelligence() {}

    static final class Reply {
        String text;
        Runnable action; // runs on the UI thread after the text is shown
    }

    private static Reply r(String t) {
        Reply x = new Reply();
        x.text = t;
        return x;
    }

    private static Reply r(String t, Runnable a) {
        Reply x = r(t);
        x.action = a;
        return x;
    }

    /** Blocking; call off the UI thread. */
    static Reply ask(final Context c, String raw) {
        final String q = raw.trim();
        String l = q.toLowerCase(Locale.US).replaceAll("[?!.]+$", "").trim();
        if (l.length() == 0) {
            return r("Ask me anything, or tell me what to do.");
        }
        if (l.matches("(hi|hello|hey|yo|good (morning|afternoon|evening))( lumi)?")) {
            return r("Hi! I'm Lumi. I can open apps, call people, set timers and alarms, switch things on and off, do maths, check the weather and look things up.");
        }
        if (l.contains("who are you") || l.contains("what are you") || l.equals("help") || l.contains("what can you do")) {
            return r("I'm Lumi, the assistant built into Lumen, powered by Lumen Intelligence. Try: \"open camera\", \"call Mum\", \"timer 10 minutes\", \"alarm 6:30\", \"flashlight on\", \"wifi off\", \"battery\", \"weather in Lagos\", \"25% of 840\", \"clean my phone\" or any question.");
        }
        if (l.matches("(what('s| is) )?(the )?time( now| is it)?( now)?") || l.equals("what time is it")) {
            return r("It's " + new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date()) + ".");
        }
        if (l.contains("date") && (l.contains("today") || l.startsWith("what"))) {
            return r("Today is " + new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(new Date()) + ".");
        }
        if (l.contains("battery")) {
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int lv = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                boolean ch = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                return r("Battery is at " + lv + "%" + (ch ? " and charging." : "."), new Runnable() {
                    @Override public void run() {
                    }
                });
            }
        }
        if (l.contains("storage") || l.contains("space left")) {
            return r(StorageCleaner.human(StorageCleaner.freeBytes()) + " free of " + StorageCleaner.human(StorageCleaner.totalBytes()) + ".");
        }
        if (l.matches(".*(clean|speed up|free up|boost).*(phone|storage|memory|junk|cache).*") || l.equals("clean") || l.equals("clean junk")) {
            return r("Cleaning caches and background apps now.", new Runnable() {
                @Override public void run() {
                    new Thread(new Runnable() {
                        @Override public void run() {
                            DeepPurgeEngine.purge(c);
                            StorageCleaner.run(c, true);
                        }
                    }).start();
                }
            });
        }
        if (l.matches(".*(flash ?light|torch).*")) {
            final boolean off = l.contains("off");
            return r(off ? "Flashlight off." : "Flashlight on.", new Runnable() {
                @Override public void run() {
                    if (LockScreenActivity.Torch.on == off) {
                        LockScreenActivity.Torch.toggle();
                    }
                }
            });
        }
        if (l.matches(".*(wi-?fi).*(on|off).*") || l.matches("(turn|switch) (on|off) wi-?fi")) {
            final boolean on = !l.contains("off");
            return r("Wi-Fi " + (on ? "on." : "off."), new Runnable() {
                @Override public void run() {
                    try {
                        ((WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE)).setWifiEnabled(on);
                    } catch (Throwable ignored) {
                        // refused
                    }
                }
            });
        }
        if (l.matches(".*bluetooth.*(on|off).*") || l.matches("(turn|switch) (on|off) bluetooth")) {
            final boolean on = !l.contains("off");
            return r("Bluetooth " + (on ? "on." : "off."), new Runnable() {
                @Override public void run() {
                    try {
                        android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
                        if (a != null) {
                            if (on) {
                                a.enable();
                            } else {
                                a.disable();
                            }
                        }
                    } catch (Throwable ignored) {
                        // refused
                    }
                }
            });
        }
        Matcher m = Pattern.compile("(?:set |start )?(?:a )?timer (?:for )?(\\d+)\\s*(second|sec|minute|min|hour|hr)s?").matcher(l);
        if (m.find()) {
            int n = Integer.parseInt(m.group(1));
            String u = m.group(2);
            final int secs = u.startsWith("h") ? n * 3600 : u.startsWith("m") ? n * 60 : n;
            return r("Timer set for " + n + " " + u + (n == 1 ? "." : "s."), new Runnable() {
                @Override public void run() {
                    try {
                        c.startActivity(new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, secs)
                                .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable t) {
                        c.startActivity(new Intent(c, ClockActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    }
                }
            });
        }
        m = Pattern.compile("alarm (?:for |at )?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").matcher(l);
        if (m.find()) {
            int h = Integer.parseInt(m.group(1));
            final int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            String ap = m.group(3);
            if ("pm".equals(ap) && h < 12) {
                h += 12;
            }
            if ("am".equals(ap) && h == 12) {
                h = 0;
            }
            final int hh = h;
            return r(String.format(Locale.US, "Alarm set for %02d:%02d.", hh, min), new Runnable() {
                @Override public void run() {
                    try {
                        c.startActivity(new Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hh)
                                .putExtra(AlarmClock.EXTRA_MINUTES, min).putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable t) {
                        c.startActivity(new Intent(c, ClockActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    }
                }
            });
        }
        m = Pattern.compile("^(?:please )?(?:call|ring|phone|dial) (.+)$").matcher(l);
        if (m.find()) {
            return call(c, m.group(1).trim());
        }
        m = Pattern.compile("^(?:please )?(?:text|message|sms|whatsapp) .*").matcher(l);
        if (m.find()) {
            return r("Opening Messages.", new Runnable() {
                @Override public void run() {
                    c.startActivity(new Intent(c, LumenMessagesActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            });
        }
        m = Pattern.compile("^(?:please )?(?:open|launch|start|go to|run) (.+)$").matcher(l);
        if (m.find()) {
            return open(c, m.group(1).trim());
        }
        m = Pattern.compile("weather(?: in| for| at)? ?(.*)").matcher(l);
        if (m.find() && (l.startsWith("weather") || l.contains("weather in") || l.contains("weather for"))) {
            return weather(c, m.group(1).trim());
        }
        String math = tryMath(l);
        if (math != null) {
            return r(math);
        }
        m = Pattern.compile("^(?:search|google|look up|find) (?:for )?(.+)$").matcher(l);
        if (m.find() && !l.startsWith("find my")) {
            final String term = m.group(1);
            return r("Searching the web for \"" + term + "\".", new Runnable() {
                @Override public void run() {
                    c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(term)))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            });
        }
        if (LumenAI.ready(c)) {
            try {
                return r(LumenAI.chat(c, q));
            } catch (Throwable aiErr) {
                String aiMsg = aiErr.getMessage() == null ? "" : aiErr.getMessage();
                if (aiMsg.contains("rejected") || aiMsg.contains("Rate") || aiMsg.contains("rate")) {
                    return r(aiMsg);
                }
                // network trouble: fall through to Wikipedia
            }
        }
        return wiki(c, q);
    }

    private static Reply open(Context c, String name) {
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> all = pm.queryIntentActivities(i, 0);
        ResolveInfo best = null;
        int bestScore = 0;
        for (ResolveInfo ri : all) {
            String lab = String.valueOf(ri.loadLabel(pm)).toLowerCase(Locale.US);
            int s = lab.equals(name) ? 100 : lab.startsWith(name) ? 80 : lab.contains(name) ? 60 : name.contains(lab) && lab.length() > 3 ? 40 : 0;
            if (s > bestScore) {
                bestScore = s;
                best = ri;
            }
        }
        if (best == null) {
            return r("I couldn't find an app called \"" + name + "\".");
        }
        final Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(best.activityInfo.packageName, best.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return r("Opening " + best.loadLabel(pm) + ".", new Runnable() {
            @Override public void run() {
                try {
                    c.startActivity(launch);
                } catch (Throwable ignored) {
                    // app refused
                }
            }
        });
    }

    private static Reply call(final Context c, String who) {
        String digits = who.replaceAll("[^0-9+]", "");
        if (digits.length() >= 5 && digits.length() >= who.replace(" ", "").length() - 1) {
            return dial(c, digits, digits);
        }
        try {
            Cursor cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?", new String[]{"%" + who + "%"}, null);
            if (cur != null) {
                try {
                    if (cur.moveToFirst()) {
                        return dial(c, cur.getString(1), cur.getString(0));
                    }
                } finally {
                    cur.close();
                }
            }
        } catch (Throwable ignored) {
            // no contacts permission
        }
        return r("I couldn't find \"" + who + "\" in your contacts.");
    }

    private static Reply dial(final Context c, final String num, String label) {
        return r("Calling " + label + ".", new Runnable() {
            @Override public void run() {
                try {
                    c.startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    c.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            }
        });
    }

    // ------------------------------------------------------------------ maths

    private static String tryMath(String l) {
        String e = l.replace("what is", "").replace("what's", "").replace("calculate", "").replace("how much is", "").trim();
        Matcher pc = Pattern.compile("^([\\d.]+)\\s*%\\s*of\\s*([\\d.]+)$").matcher(e);
        if (pc.find()) {
            return fmt(Double.parseDouble(pc.group(1)) * Double.parseDouble(pc.group(2)) / 100.0);
        }
        e = e.replace("x", "*").replace("×", "*").replace("÷", "/").replace("plus", "+").replace("minus", "-")
                .replace("times", "*").replace("divided by", "/").replace("multiplied by", "*").replace("over", "/").replace(" ", "");
        if (!e.matches("[0-9.+\\-*/()^]+") || !e.matches(".*[+\\-*/^].*") || e.length() < 3) {
            return null;
        }
        try {
            return fmt(new Object() {
                int pos = -1, ch;
                String s;

                void next() {
                    ch = ++pos < s.length() ? s.charAt(pos) : -1;
                }

                boolean eat(int c) {
                    if (ch == c) {
                        next();
                        return true;
                    }
                    return false;
                }

                double parse(String str) {
                    s = str;
                    next();
                    double v = expr();
                    if (pos < s.length()) {
                        throw new RuntimeException();
                    }
                    return v;
                }

                double expr() {
                    double v = term();
                    for (;;) {
                        if (eat('+')) v += term();
                        else if (eat('-')) v -= term();
                        else return v;
                    }
                }

                double term() {
                    double v = factor();
                    for (;;) {
                        if (eat('*')) v *= factor();
                        else if (eat('/')) v /= factor();
                        else return v;
                    }
                }

                double factor() {
                    if (eat('-')) return -factor();
                    double v;
                    int st = pos;
                    if (eat('(')) {
                        v = expr();
                        eat(')');
                    } else {
                        while ((ch >= '0' && ch <= '9') || ch == '.') next();
                        v = Double.parseDouble(s.substring(st, pos));
                    }
                    if (eat('^')) v = Math.pow(v, factor());
                    return v;
                }
            }.parse(e));
        } catch (Throwable t) {
            return null;
        }
    }

    private static String fmt(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return "That isn't a number I can show.";
        }
        String s = v == Math.rint(v) && Math.abs(v) < 1e12 ? String.valueOf((long) v) : String.format(Locale.US, "%.6f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
        return "= " + s;
    }

    // ------------------------------------------------------------------ online

    private static String get(Context c, String url) throws Exception {
        HttpsURLConnection h = (HttpsURLConnection) new java.net.URL(url).openConnection();
        h.setSSLSocketFactory(Tls12SocketFactory.get(c));
        h.setConnectTimeout(12000);
        h.setReadTimeout(15000);
        h.setRequestProperty("User-Agent", "LumenLauncher/1.0 (Lumi)");
        BufferedReader br = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            sb.append(line);
        }
        br.close();
        return sb.toString();
    }

    private static Reply weather(Context c, String city) {
        if (city.length() == 0) {
            return r("Which city? Try \"weather in Lagos\".");
        }
        try {
            JSONObject g = new JSONObject(get(c, "https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(city, "UTF-8")));
            JSONArray res = g.optJSONArray("results");
            if (res == null || res.length() == 0) {
                return r("I couldn't find \"" + city + "\".");
            }
            JSONObject p = res.getJSONObject(0);
            JSONObject w = new JSONObject(get(c, "https://api.open-meteo.com/v1/forecast?current_weather=true&daily=temperature_2m_max,temperature_2m_min&timezone=auto&latitude="
                    + p.getDouble("latitude") + "&longitude=" + p.getDouble("longitude")));
            JSONObject cur = w.getJSONObject("current_weather");
            JSONObject d = w.getJSONObject("daily");
            return r(p.getString("name") + ": " + Math.round(cur.getDouble("temperature")) + "°C now, high "
                    + Math.round(d.getJSONArray("temperature_2m_max").getDouble(0)) + "°, low "
                    + Math.round(d.getJSONArray("temperature_2m_min").getDouble(0)) + "°, wind "
                    + Math.round(cur.getDouble("windspeed")) + " km/h.");
        } catch (Throwable t) {
            return r("I couldn't reach the weather service. Check your connection.");
        }
    }

    private static Reply wiki(Context c, String q) {
        try {
            String cleaned = q.replaceAll("(?i)^(who is|who was|what is|what's|what are|what was|tell me about|define|explain|meaning of)\\s+", "").replaceAll("[?!.]+$", "");
            JSONObject s = new JSONObject(get(c, "https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=1&srsearch="
                    + URLEncoder.encode(cleaned, "UTF-8")));
            JSONArray hits = s.getJSONObject("query").getJSONArray("search");
            if (hits.length() == 0) {
                return noAnswer(c, q);
            }
            String title = hits.getJSONObject(0).getString("title");
            JSONObject sum = new JSONObject(get(c, "https://en.wikipedia.org/api/rest_v1/page/summary/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")));
            String ex = sum.optString("extract", "");
            if (ex.length() == 0) {
                return noAnswer(c, q);
            }
            if (ex.length() > 520) {
                int dot = ex.indexOf(". ", 380);
                ex = dot > 0 ? ex.substring(0, dot + 1) : ex.substring(0, 520) + "...";
            }
            return r(ex + "\n\n(Wikipedia: " + title + ")");
        } catch (Throwable t) {
            return noAnswer(c, q);
        }
    }

    private static Reply noAnswer(final Context c, final String q) {
        return r("I'm not sure about that one. I can search the web for it instead.", new Runnable() {
            @Override public void run() {
                c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });
    }
}
