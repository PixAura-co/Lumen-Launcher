package com.lumen.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

/** Settings for Lumen Reminders. */
public class RemSettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        LinearLayout body = Ui.page(this, "Reminders Settings");
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.row(this, "Delete all reminders", null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                org.json.JSONArray a = RemStore.all(RemSettingsActivity.this);
                for (int i = 0; i < a.length(); i++) {
                    RemStore.cancel(RemSettingsActivity.this, a.optJSONObject(i).optLong("id"));
                }
                RemStore.save(RemSettingsActivity.this, new org.json.JSONArray());
                Ui.toast(RemSettingsActivity.this, "All reminders deleted");
            }
        }));
        body.addView(g);
    }
}
