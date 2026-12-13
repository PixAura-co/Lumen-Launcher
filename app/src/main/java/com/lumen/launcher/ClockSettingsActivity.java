package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;

/** Settings for Lumen Clock. */
public class ClockSettingsActivity extends Activity {
    private LinearLayout body;
    private static final int PICK = 91;
    private static final int[] SNOOZE = {5, 9, 10, 15, 20};
    private static final int[] SILENCE = {1, 5, 10, 15, 30};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Clock");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private LinearLayout sw(String t, String sub, final String key, boolean def) {
        return Ui.switchRow(this, t, sub, Cfg.bool(this, key, def), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                Cfg.putBool(ClockSettingsActivity.this, key, on);
            }
        });
    }

    private void render() {
        body.removeAllViews();
        body.addView(Ui.header(this, "TIME"));
        LinearLayout g1 = Ui.group(this);
        Ui.addTo(g1, sw("24-hour time", null, "clock_24h", true));
        Ui.addTo(g1, sw("Show seconds", "On the world clock list", "clock_seconds", false));
        Ui.addTo(g1, sw("Analog clock face", "Off shows big digits instead", "clock_analog", true));
        body.addView(g1);
        body.addView(Ui.header(this, "ALARMS"));
        LinearLayout g2 = Ui.group(this);
        Ui.addTo(g2, Ui.row(this, "Alarm sound", Cfg.str(this, "clock_tone", "").length() == 0 ? "Default alarm" : "Custom", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
                try {
                    startActivityForResult(i, PICK);
                } catch (Throwable t) {
                    Ui.toast(ClockSettingsActivity.this, "No sound picker found");
                }
            }
        }));
        Ui.addTo(g2, Ui.row(this, "Snooze length", Cfg.sp(this).getInt("clock_snooze", 9) + " minutes", new View.OnClickListener() {
            @Override public void onClick(View v) {
                pick("Snooze length", SNOOZE, "clock_snooze", 9);
            }
        }));
        Ui.addTo(g2, Ui.row(this, "Silence after", Cfg.sp(this).getInt("clock_silence", 10) + " minutes", new View.OnClickListener() {
            @Override public void onClick(View v) {
                pick("Silence after", SILENCE, "clock_silence", 10);
            }
        }));
        Ui.addTo(g2, sw("Vibrate", null, "clock_vibrate", true));
        Ui.addTo(g2, sw("Gradually raise volume", "Starts quiet and rises over 30 seconds", "clock_ramp", true));
        body.addView(g2);
    }

    private void pick(String title, final int[] values, final String key, int def) {
        CharSequence[] items = new CharSequence[values.length];
        int cur = 0;
        for (int i = 0; i < values.length; i++) {
            items[i] = values[i] + " minutes";
            if (values[i] == Cfg.sp(this).getInt(key, def)) {
                cur = i;
            }
        }
        new IosDialog.Builder(this).setTitle(title).setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                Cfg.sp(ClockSettingsActivity.this).edit().putInt(key, values[w]).apply();
                d.dismiss();
                render();
            }
        }).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK && res == RESULT_OK && data != null) {
            Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            Cfg.putStr(this, "clock_tone", u == null ? "" : u.toString());
        }
    }
}
