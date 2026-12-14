package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.AsyncTask;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Lumen Weather: current conditions, hourly and 7-day forecast for saved cities (free Open-Meteo data). */
public class WeatherActivity extends Activity {
    private static final String CITIES = "wx_cities";
    private LinearLayout body;
    private int city;
    private String error = "";
    private JSONObject data;
    private boolean loading;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Cfg.dp(this, 14), Insets.statusBar(this) + Cfg.dp(this, 6), Cfg.dp(this, 14), Insets.navBar(this) + Cfg.dp(this, 20));
        sv.addView(body);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private JSONArray cities() {
        try {
            return new JSONArray(Cfg.str(this, CITIES, "[]"));
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    private boolean f() {
        return Cfg.str(this, "wx_unit", "c").equals("f");
    }

    private String temp(double c) {
        return Math.round(f() ? c * 9 / 5 + 32 : c) + "°";
    }

    private static String describe(int code) {
        if (code == 0) return "Clear";
        if (code <= 2) return "Partly cloudy";
        if (code == 3) return "Overcast";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Rain showers";
        if (code == 85 || code == 86) return "Snow showers";
        if (code >= 95) return "Thunderstorm";
        return "Cloudy";
    }

    private void load() {
        JSONArray cs = cities();
        if (cs.length() == 0) {
            data = null;
            render();
            return;
        }
        city = Math.min(city, cs.length() - 1);
        final JSONObject c = cs.optJSONObject(city);
        if (c == null || loading) {
            return;
        }
        loading = true;
        error = "";
        render();
        new AsyncTask<Void, Void, Object>() {
            @Override protected Object doInBackground(Void... v) {
                try {
                    String u = "https://api.open-meteo.com/v1/forecast?latitude=" + c.getDouble("lat") + "&longitude=" + c.getDouble("lon")
                            + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m"
                            + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                            + "&hourly=temperature_2m,weather_code&timezone=auto&forecast_days=7";
                    return new JSONObject(MusicNet.getText(WeatherActivity.this, u));
                } catch (Throwable t) {
                    return "Could not load the weather. Check your internet.";
                }
            }

            @Override protected void onPostExecute(Object r) {
                loading = false;
                if (r instanceof JSONObject) {
                    data = (JSONObject) r;
                    error = "";
                } else {
                    error = (String) r;
                }
                render();
            }
        }.execute();
    }

    private void render() {
        body.removeAllViews();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(pill("Cities", new View.OnClickListener() {
            @Override public void onClick(View v) {
                citiesMenu();
            }
        }));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(pill("Refresh", new View.OnClickListener() {
            @Override public void onClick(View v) {
                load();
            }
        }));
        top.addView(pill("Settings", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(WeatherActivity.this, WeatherSettingsActivity.class));
            }
        }));
        body.addView(top);
        JSONArray cs = cities();
        if (cs.length() == 0) {
            TextView t = Ui.text(this, "Add a city to see the weather.", 17, Ui.SUB);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Cfg.dp(this, 80), 0, Cfg.dp(this, 16));
            body.addView(t);
            body.addView(pill("+ Add city", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    addCity();
                }
            }));
            return;
        }
        JSONObject c = cs.optJSONObject(city);
        TextView name = Ui.text(this, c == null ? "" : c.optString("name"), 32, Ui.FG);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, Cfg.dp(this, 16), 0, 0);
        body.addView(name);
        if (loading && data == null) {
            TextView t = Ui.text(this, "Loading...", 16, Ui.SUB);
            t.setGravity(Gravity.CENTER);
            body.addView(t);
            return;
        }
        if (data == null) {
            TextView t = Ui.text(this, error, 16, Ui.SUB);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Cfg.dp(this, 30), 0, 0);
            body.addView(t);
            return;
        }
        try {
            JSONObject cur = data.getJSONObject("current");
            TextView big = Ui.text(this, temp(cur.getDouble("temperature_2m")), 84, Ui.FG);
            big.setGravity(Gravity.CENTER);
            big.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
            body.addView(big);
            TextView desc = Ui.text(this, describe(cur.getInt("weather_code")), 20, Ui.SUB);
            desc.setGravity(Gravity.CENTER);
            body.addView(desc);
            JSONObject d = data.getJSONObject("daily");
            TextView hl = Ui.text(this, "H " + temp(d.getJSONArray("temperature_2m_max").getDouble(0)) + "   L " + temp(d.getJSONArray("temperature_2m_min").getDouble(0)), 16, Ui.SUB);
            hl.setGravity(Gravity.CENTER);
            body.addView(hl);

            body.addView(Ui.header(this, "NOW"));
            LinearLayout g = Ui.group(this);
            Ui.addTo(g, Ui.row(this, "Feels like", temp(cur.getDouble("apparent_temperature")), null));
            Ui.addTo(g, Ui.row(this, "Humidity", Math.round(cur.getDouble("relative_humidity_2m")) + "%", null));
            Ui.addTo(g, Ui.row(this, "Wind", Math.round(cur.getDouble("wind_speed_10m")) + " km/h", null));
            Ui.addTo(g, Ui.row(this, "Chance of rain today", d.getJSONArray("precipitation_probability_max").optInt(0) + "%", null));
            body.addView(g);

            body.addView(Ui.header(this, "NEXT HOURS"));
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout hrow = new LinearLayout(this);
            hrow.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 16)));
            hrow.setPadding(Cfg.dp(this, 8), Cfg.dp(this, 12), Cfg.dp(this, 8), Cfg.dp(this, 12));
            JSONObject h = data.getJSONObject("hourly");
            JSONArray ht = h.getJSONArray("time");
            JSONArray hv = h.getJSONArray("temperature_2m");
            JSONArray hc = h.getJSONArray("weather_code");
            String nowKey = new SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US).format(new Date());
            String curTime = cur.optString("time", "");
            if (curTime.length() >= 13) {
                nowKey = curTime.substring(0, 13);
            }
            int start = 0;
            for (int i = 0; i < ht.length(); i++) {
                if (ht.getString(i).startsWith(nowKey)) {
                    start = i;
                    break;
                }
            }
            for (int i = start; i < Math.min(ht.length(), start + 24); i++) {
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER);
                col.setPadding(Cfg.dp(this, 10), 0, Cfg.dp(this, 10), 0);
                String ts = ht.getString(i);
                col.addView(Ui.text(this, i == start ? "Now" : ts.substring(11, 13), 13, Ui.SUB));
                col.addView(Ui.text(this, describe(hc.getInt(i)).split(" ")[0], 12, Ui.FG));
                col.addView(Ui.text(this, temp(hv.getDouble(i)), 17, Ui.FG));
                hrow.addView(col);
            }
            hs.addView(hrow);
            body.addView(hs);

            body.addView(Ui.header(this, "7-DAY FORECAST"));
            LinearLayout g2 = Ui.group(this);
            JSONArray dt = d.getJSONArray("time");
            for (int i = 0; i < dt.length(); i++) {
                Date day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dt.getString(i));
                String dn = i == 0 ? "Today" : new SimpleDateFormat("EEEE", Locale.getDefault()).format(day);
                Ui.addTo(g2, Ui.row(this, dn, describe(d.getJSONArray("weather_code").getInt(i)) + "  •  " + d.getJSONArray("precipitation_probability_max").optInt(i) + "% rain",
                        null));
                TextView t = Ui.text(this, temp(d.getJSONArray("temperature_2m_min").getDouble(i)) + "  /  " + temp(d.getJSONArray("temperature_2m_max").getDouble(i)), 15, Ui.FG);
                t.setGravity(Gravity.RIGHT);
                t.setPadding(Cfg.dp(this, 16), 0, Cfg.dp(this, 16), Cfg.dp(this, 8));
                g2.addView(t);
            }
            body.addView(g2);
        } catch (Throwable t) {
            TextView e = Ui.text(this, "The weather data was unreadable. Try Refresh.", 15, Ui.SUB);
            e.setGravity(Gravity.CENTER);
            body.addView(e);
        }
    }

    private TextView pill(String t, View.OnClickListener l) {
        TextView v = Ui.text(this, t, 15, Ui.BLUE);
        v.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 8), Cfg.dp(this, 10), Cfg.dp(this, 8));
        v.setOnClickListener(l);
        return v;
    }

    private void citiesMenu() {
        final JSONArray cs = cities();
        CharSequence[] items = new CharSequence[cs.length() + 2];
        for (int i = 0; i < cs.length(); i++) {
            JSONObject c = cs.optJSONObject(i);
            items[i] = (i == city ? "• " : "") + c.optString("name") + (c.optString("country").length() > 0 ? ", " + c.optString("country") : "");
        }
        items[cs.length()] = "+ Add city";
        items[cs.length() + 1] = "Remove current city";
        new IosDialog.Builder(this).setTitle("Cities").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w < cs.length()) {
                    city = w;
                    data = null;
                    load();
                } else if (w == cs.length()) {
                    addCity();
                } else if (cs.length() > 0) {
                    JSONArray n = new JSONArray();
                    for (int i = 0; i < cs.length(); i++) {
                        if (i != city) {
                            n.put(cs.opt(i));
                        }
                    }
                    Cfg.putStr(WeatherActivity.this, CITIES, n.toString());
                    city = 0;
                    data = null;
                    load();
                }
            }
        }).show();
    }

    private void addCity() {
        final EditText e = MsgUi.field(this, "City name", "", false);
        new IosDialog.Builder(this).setTitle("Add a city").setView(e).setPositiveButton("Search", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                search(e.getText().toString().trim());
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void search(final String q) {
        if (q.length() == 0) {
            return;
        }
        Ui.toast(this, "Searching...");
        new AsyncTask<Void, Void, Object>() {
            @Override protected Object doInBackground(Void... v) {
                try {
                    String r = MusicNet.getText(WeatherActivity.this, "https://geocoding-api.open-meteo.com/v1/search?count=6&name=" + java.net.URLEncoder.encode(q, "UTF-8"));
                    JSONObject o = new JSONObject(r);
                    return o.optJSONArray("results");
                } catch (Throwable t) {
                    return "error";
                }
            }

            @Override protected void onPostExecute(Object r) {
                if (!(r instanceof JSONArray)) {
                    Ui.toast(WeatherActivity.this, r == null ? "No city found" : "Could not search. Check your internet.");
                    return;
                }
                final JSONArray a = (JSONArray) r;
                CharSequence[] items = new CharSequence[a.length()];
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    items[i] = o.optString("name") + ", " + o.optString("admin1") + ", " + o.optString("country");
                }
                new IosDialog.Builder(WeatherActivity.this).setTitle("Choose").setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            JSONObject o = a.getJSONObject(w);
                            JSONObject c = new JSONObject();
                            c.put("name", o.optString("name"));
                            c.put("country", o.optString("country"));
                            c.put("lat", o.getDouble("latitude"));
                            c.put("lon", o.getDouble("longitude"));
                            JSONArray cs = cities();
                            cs.put(c);
                            Cfg.putStr(WeatherActivity.this, CITIES, cs.toString());
                            city = cs.length() - 1;
                            data = null;
                            load();
                        } catch (Throwable t) {
                            Ui.toast(WeatherActivity.this, "Could not add that city");
                        }
                    }
                }).show();
            }
        }.execute();
    }
}
