package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;

/** Settings for Lumen Camera. */
public class CameraSettingsActivity extends Activity {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Camera Settings");
        render();
    }

    private void render() {
        body.removeAllViews();
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.switchRow(this, "Grid", "Rule-of-thirds lines", Cfg.bool(this, "cam_grid", true), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                Cfg.putBool(CameraSettingsActivity.this, "cam_grid", on);
            }
        }));
        Ui.addTo(g, Ui.switchRow(this, "Shutter sound", null, Cfg.bool(this, "cam_sound", true), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                Cfg.putBool(CameraSettingsActivity.this, "cam_sound", on);
            }
        }));
        final boolean high = Cfg.str(this, "cam_quality", "high").equals("high");
        Ui.addTo(g, Ui.row(this, "Photo size", high ? "Highest (up to 9 MP)" : "Saver (about 3 MP, saves space)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(CameraSettingsActivity.this, "cam_quality", high ? "low" : "high");
                render();
            }
        }));
        final boolean hd = Cfg.str(this, "cam_vq", "720").equals("720");
        Ui.addTo(g, Ui.row(this, "Video quality", hd ? "720p HD" : "480p (smaller files)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(CameraSettingsActivity.this, "cam_vq", hd ? "480" : "720");
                render();
            }
        }));
        body.addView(g);
        body.addView(Ui.header(this, "SAVED TO"));
        LinearLayout g2 = Ui.group(this);
        Ui.addTo(g2, Ui.row(this, "DCIM/Camera", "Photos and videos appear in the Photos app", null));
        body.addView(g2);
    }
}
