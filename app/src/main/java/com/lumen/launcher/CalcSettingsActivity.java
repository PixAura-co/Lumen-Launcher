package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;

/** Settings for Lumen Calculator. */
public class CalcSettingsActivity extends Activity {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Calculator Settings");
        render();
    }

    private void render() {
        body.removeAllViews();
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.switchRow(this, "Key haptics", "Vibrate on every key", Cfg.bool(this, "calc_haptic", true), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                Cfg.putBool(CalcSettingsActivity.this, "calc_haptic", on);
            }
        }));
        final boolean deg = Cfg.str(this, "calc_angle", "deg").equals("deg");
        Ui.addTo(g, Ui.row(this, "Angle unit", deg ? "Degrees" : "Radians", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(CalcSettingsActivity.this, "calc_angle", deg ? "rad" : "deg");
                render();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Significant digits", Cfg.str(this, "calc_digits", "10"), new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String[] opts = {"6", "8", "10", "12", "14"};
                new IosDialog.Builder(CalcSettingsActivity.this).setTitle("Significant digits").setItems(opts, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Cfg.putStr(CalcSettingsActivity.this, "calc_digits", opts[w]);
                        render();
                    }
                }).show();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Clear history", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(CalcSettingsActivity.this, "calc_history", "[]");
                Ui.toast(CalcSettingsActivity.this, "History cleared");
            }
        }));
        body.addView(g);
    }
}
