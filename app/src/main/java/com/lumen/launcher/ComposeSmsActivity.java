package com.lumen.launcher;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** Entry point for sms:, smsto:, mms: and mmsto: links and "share as text": forwards to the thread screen. */
public class ComposeSmsActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Intent in = getIntent();
            String to = addressFrom(in == null ? null : in.getData());
            CharSequence body = null;
            if (in != null) {
                body = in.getStringExtra("sms_body");
                if (body == null) {
                    body = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
                }
            }
            Intent go = new Intent(this, MessageThreadActivity.class);
            go.putExtra("address", to);
            if (body != null) {
                go.putExtra("prefill", body.toString());
            }
            startActivity(go);
        } catch (Throwable ignored) {
            // fall through and close
        }
        finish();
    }

    /** First recipient of an sms:/smsto: uri, without query or extra recipients. */
    static String addressFrom(Uri d) {
        if (d == null) {
            return "";
        }
        String s = d.getSchemeSpecificPart();
        if (s == null) {
            return "";
        }
        int q = s.indexOf('?');
        if (q >= 0) {
            s = s.substring(0, q);
        }
        int cut = s.length();
        int comma = s.indexOf(',');
        int semi = s.indexOf(';');
        if (comma >= 0) {
            cut = Math.min(cut, comma);
        }
        if (semi >= 0) {
            cut = Math.min(cut, semi);
        }
        s = s.substring(0, cut);
        try {
            s = Uri.decode(s);
        } catch (Throwable ignored) {
            // keep raw
        }
        return s == null ? "" : s.trim();
    }
}
