package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;

/** Settings for Lumen Calendar. */
public class CalSettingsActivity extends Activity {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Calendar Settings");
        render();
    }

    private void render() {
        body.removeAllViews();
        LinearLayout g = Ui.group(this);
        final boolean mon = Cfg.str(this, "cal_first", "1").equals("2");
        Ui.addTo(g, Ui.row(this, "Week starts on", mon ? "Monday" : "Sunday", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(CalSettingsActivity.this, "cal_first", mon ? "1" : "2");
                render();
            }
        }));
        Ui.addTo(g, Ui.switchRow(this, "Show the phone's calendar", "Read-only events from Google and other calendars", Cfg.bool(this, "cal_system", true), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                Cfg.putBool(CalSettingsActivity.this, "cal_system", on);
            }
        }));
        Ui.addTo(g, Ui.row(this, "Default reminder", Cfg.str(this, "cal_remind", "10") + " minutes before", new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String[] o = {"0", "5", "10", "30", "60"};
                new IosDialog.Builder(CalSettingsActivity.this).setTitle("Default reminder (minutes)").setItems(o, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Cfg.putStr(CalSettingsActivity.this, "cal_remind", o[w]);
                        render();
                    }
                }).show();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Delete all my events", "Phone calendar events stay", new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(CalSettingsActivity.this).setTitle("Delete all events?").setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        for (CalStore.Ev e : CalStore.all(CalSettingsActivity.this)) {
                            CalStore.cancel(CalSettingsActivity.this, e);
                        }
                        Cfg.putStr(CalSettingsActivity.this, CalStore.KEY, "[]");
                    }
                }).setNegativeButton("Cancel", null).show();
            }
        }));
        body.addView(g);
    }
}
