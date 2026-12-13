package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

/** Settings for Lumen Music. */
public class MusicSettingsActivity extends Activity {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Music Settings");
        render();
    }

    private void render() {
        body.removeAllViews();
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.row(this, "Hide short clips", "Under " + Cfg.str(this, "mus_minsec", "20") + " seconds (ringtones, voice notes)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String[] o = {"0", "20", "45", "60"};
                new IosDialog.Builder(MusicSettingsActivity.this).setTitle("Minimum length (seconds)").setItems(o, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Cfg.putStr(MusicSettingsActivity.this, "mus_minsec", o[w]);
                        render();
                    }
                }).show();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Default speed", Cfg.str(this, "mus_speed", "1") + "x", new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String[] o = {"0.5", "0.75", "1.0", "1.25", "1.5", "2.0"};
                new IosDialog.Builder(MusicSettingsActivity.this).setTitle("Default speed").setItems(o, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Cfg.putStr(MusicSettingsActivity.this, "mus_speed", o[w]);
                        MusicPlayer.I.setSpeed(Float.parseFloat(o[w]));
                        render();
                    }
                }).show();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Clear online cache", "Frees space used by streamed songs", new View.OnClickListener() {
            @Override public void onClick(View v) {
                long n = 0;
                java.io.File[] fs = new java.io.File(getCacheDir(), "music").listFiles();
                if (fs != null) {
                    for (java.io.File f : fs) {
                        n += f.length();
                        f.delete();
                    }
                }
                Ui.toast(MusicSettingsActivity.this, "Cleared " + android.text.format.Formatter.formatFileSize(MusicSettingsActivity.this, n));
            }
        }));
        Ui.addTo(g, Ui.row(this, "Clear favourites", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(MusicSettingsActivity.this, "mus_favs", "[]");
                Ui.toast(MusicSettingsActivity.this, "Favourites cleared");
            }
        }));
        body.addView(g);
        body.addView(Ui.header(this, "ABOUT"));
        LinearLayout g2 = Ui.group(this);
        Ui.addTo(g2, Ui.row(this, "Online songs", "Free full-length tracks from independent artists on Audius. Downloads are saved in Music/Lumen", null));
        Ui.addTo(g2, Ui.row(this, "Speed control", "Works like a record player on Android 4.4, so the pitch moves with the speed", null));
        body.addView(g2);
    }
}
