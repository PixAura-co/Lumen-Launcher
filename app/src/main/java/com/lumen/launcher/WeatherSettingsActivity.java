package com.lumen.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

/** Settings for Lumen Weather. */
public class WeatherSettingsActivity extends Activity {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Weather Settings");
        render();
    }

    private void render() {
        body.removeAllViews();
        LinearLayout g = Ui.group(this);
        final boolean f = Cfg.str(this, "wx_unit", "c").equals("f");
        Ui.addTo(g, Ui.row(this, "Temperature unit", f ? "Fahrenheit" : "Celsius", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(WeatherSettingsActivity.this, "wx_unit", f ? "c" : "f");
                render();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Remove all cities", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(WeatherSettingsActivity.this, "wx_cities", "[]");
                Ui.toast(WeatherSettingsActivity.this, "Cities removed");
            }
        }));
        body.addView(g);
        body.addView(Ui.header(this, "ABOUT"));
        LinearLayout g2 = Ui.group(this);
        Ui.addTo(g2, Ui.row(this, "Data", "Free forecasts from Open-Meteo. Needs internet", null));
        body.addView(g2);
    }
}
