package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;

/** Settings for Lumen Gallery. */
public class GallerySettingsActivity extends Activity {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Photos Settings");
        render();
    }

    private void render() {
        body.removeAllViews();
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.switchRow(this, "Show videos", "Mix videos into the grid", Cfg.bool(this, "gal_videos", true), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                Cfg.putBool(GallerySettingsActivity.this, "gal_videos", on);
            }
        }));
        Ui.addTo(g, Ui.row(this, "Grid columns", Cfg.str(this, "gal_cols", "3"), new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String[] o = {"2", "3", "4", "5"};
                new IosDialog.Builder(GallerySettingsActivity.this).setTitle("Columns").setItems(o, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Cfg.putStr(GallerySettingsActivity.this, "gal_cols", o[w]);
                        render();
                    }
                }).show();
            }
        }));
        final boolean old = Cfg.str(this, "gal_sort", "new").equals("old");
        Ui.addTo(g, Ui.row(this, "Sort order", old ? "Oldest first" : "Newest first", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(GallerySettingsActivity.this, "gal_sort", old ? "new" : "old");
                render();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Clear favourites", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putSet(GallerySettingsActivity.this, "gal_fav", new java.util.HashSet<String>());
                Ui.toast(GallerySettingsActivity.this, "Favourites cleared");
            }
        }));
        body.addView(g);
    }
}
