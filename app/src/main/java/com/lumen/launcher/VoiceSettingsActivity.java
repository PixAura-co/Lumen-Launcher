package com.lumen.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

/** Settings for Lumen Voice Memos. */
public class VoiceSettingsActivity extends Activity {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Voice Memos Settings");
        render();
    }

    private void render() {
        body.removeAllViews();
        LinearLayout g = Ui.group(this);
        final boolean hi = Cfg.str(this, "vm_quality", "std").equals("high");
        Ui.addTo(g, Ui.row(this, "Quality", hi ? "High (bigger files)" : "Standard (smaller files)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.putStr(VoiceSettingsActivity.this, "vm_quality", hi ? "std" : "high");
                render();
            }
        }));
        Ui.addTo(g, Ui.row(this, "Saved in", "Lumen/Voice Memos on your phone", null));
        body.addView(g);
    }
}
