package com.lumen.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.CalendarContract;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

/** The two iOS-style home screen widgets: Weather and Calendar, side by side. */
final class HomeWidgets extends LinearLayout {
    private static final String PREFS = "lumen_widgets";
    private final TextView city, temp, cond, hl, day, num, event;

    HomeWidgets(final Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        int gap = Cfg.dp(c, 12);

        // Weather
        LinearLayout w = new LinearLayout(c);
        w.setOrientation(VERTICAL);
        w.setPadding(Cfg.dp(c, 12), Cfg.dp(c, 10), Cfg.dp(c, 8), Cfg.dp(c, 10));
        GradientDrawable wg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF6B7F9E, 0xFF4A5C78});
        wg.setCornerRadius(Cfg.dp(c, 20));
        w.setBackground(wg);
        city = Ui.text(c, "Weather", 14, 0xFFFFFFFF);
        city.setTypeface(Typeface.DEFAULT_BOLD);
        city.setSingleLine(true);
        temp = Ui.text(c, "--°", 34, 0xFFFFFFFF);
        temp.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        cond = Ui.text(c, "Tap to set city", 12, 0xFFFFFFFF);
        cond.setTypeface(Typeface.DEFAULT_BOLD);
        cond.setSingleLine(true);
        hl = Ui.text(c, "", 12, 0xE6FFFFFF);
        w.addView(city);
        w.addView(temp);
        View sp = new View(c);
        w.addView(sp, new LayoutParams(1, 0, 1f));
        w.addView(cond);
        w.addView(hl);
        w.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                Ui.input(c, "Weather city", "e.g. Lagos", prefs(c).getString("city", "Lagos"), new Ui.StringCallback() {
                    @Override public void on(String value) {
                        if (value != null && value.trim().length() > 0) {
                            prefs(c).edit().putString("city", value.trim()).putLong("at", 0).commit();
                            refreshWeather(c);
                        }
                    }
                });
            }
        });

        // Calendar
        LinearLayout k = new LinearLayout(c);
        k.setOrientation(VERTICAL);
        k.setPadding(Cfg.dp(c, 12), Cfg.dp(c, 10), Cfg.dp(c, 10), Cfg.dp(c, 10));
        k.setBackground(Ui.rounded(0xFFFFFFFF, Cfg.dp(c, 20)));
        day = Ui.text(c, "", 12, 0xFFFF3B30);
        day.setTypeface(Typeface.DEFAULT_BOLD);
        num = Ui.text(c, "", 34, 0xFF000000);
        num.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        event = Ui.text(c, "No events today", 12, 0xFF8E8E93);
        event.setMaxLines(2);
        k.addView(day);
        k.addView(num);
        View sp2 = new View(c);
        k.addView(sp2, new LayoutParams(1, 0, 1f));
        k.addView(event);
        k.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    c.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    Ui.toast(c, "No calendar app");
                }
            }
        });

        LayoutParams a = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        a.rightMargin = gap / 2;
        LayoutParams b = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        b.leftMargin = gap / 2;
        addView(w, a);
        addView(k, b);
        refresh(c);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    void refresh(Context c) {
        Date now = new Date();
        day.setText(new SimpleDateFormat("EEEE", Locale.ENGLISH).format(now).toUpperCase(Locale.ENGLISH));
        num.setText(new SimpleDateFormat("d", Locale.ENGLISH).format(now));
        event.setText(nextEvent(c));
        SharedPreferences p = prefs(c);
        city.setText(p.getString("city", "Lagos"));
        if (p.contains("temp")) {
            temp.setText(p.getString("temp", "--°"));
            cond.setText(p.getString("cond", ""));
            hl.setText(p.getString("hl", ""));
        }
        if (System.currentTimeMillis() - p.getLong("at", 0) > 30 * 60 * 1000L) {
            refreshWeather(c);
        }
    }

    private String nextEvent(Context c) {
        Cursor q = null;
        try {
            long s = System.currentTimeMillis();
            long e = s + 24L * 3600 * 1000;
            Uri.Builder bld = CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(bld, s);
            android.content.ContentUris.appendId(bld, e);
            q = c.getContentResolver().query(bld.build(), new String[]{CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN},
                    null, null, CalendarContract.Instances.BEGIN + " ASC");
            if (q != null && q.moveToFirst()) {
                return q.getString(0) + "\n" + new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(q.getLong(1)));
            }
        } catch (Throwable ignored) {
            // no permission or no calendar provider
        } finally {
            if (q != null) {
                q.close();
            }
        }
        return "No events today";
    }

    private void refreshWeather(final Context c) {
        final SharedPreferences p = prefs(c);
        final String name = p.getString("city", "Lagos");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    JSONObject g = new JSONObject(get(c, "https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(name, "UTF-8")));
                    JSONArray res = g.optJSONArray("results");
                    if (res == null || res.length() == 0) {
                        return;
                    }
                    JSONObject loc = res.getJSONObject(0);
                    JSONObject w = new JSONObject(get(c, "https://api.open-meteo.com/v1/forecast?current_weather=true&daily=temperature_2m_max,temperature_2m_min&timezone=auto&latitude="
                            + loc.getDouble("latitude") + "&longitude=" + loc.getDouble("longitude")));
                    JSONObject cur = w.getJSONObject("current_weather");
                    JSONObject d = w.getJSONObject("daily");
                    final String t = Math.round(cur.getDouble("temperature")) + "°";
                    final String cd = describe(cur.optInt("weathercode", 0));
                    final String h = "H:" + Math.round(d.getJSONArray("temperature_2m_max").getDouble(0)) + "° L:"
                            + Math.round(d.getJSONArray("temperature_2m_min").getDouble(0)) + "°";
                    p.edit().putString("temp", t).putString("cond", cd).putString("hl", h)
                            .putString("name", loc.optString("name", name)).putLong("at", System.currentTimeMillis()).commit();
                    post(new Runnable() {
                        @Override public void run() {
                            temp.setText(t);
                            cond.setText(cd);
                            hl.setText(h);
                            city.setText(p.getString("name", name));
                        }
                    });
                } catch (Throwable ignored) {
                    // offline: keep the cached values
                }
            }
        }).start();
    }

    private static String describe(int code) {
        if (code == 0) return "Clear";
        if (code <= 2) return "Partly Cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code >= 95) return "Thunderstorms";
        return "Cloudy";
    }

    private static String get(Context c, String url) throws Exception {
        HttpsURLConnection h = (HttpsURLConnection) new java.net.URL(url).openConnection();
        h.setSSLSocketFactory(Tls12SocketFactory.get(c));
        h.setConnectTimeout(10000);
        h.setReadTimeout(12000);
        BufferedReader br = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            sb.append(line);
        }
        br.close();
        return sb.toString();
    }
}
