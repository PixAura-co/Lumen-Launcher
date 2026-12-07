package com.lumen.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Home-screen and dock contents, persisted as JSON [{l:label,u:intentUri}]. */
final class HomeStore {
    private HomeStore() {}

    static final class Entry {
        final String label;
        final Intent intent;

        Entry(String label, Intent intent) {
            this.label = label;
            this.intent = intent;
        }

        ComponentName component() {
            return intent.getComponent();
        }

        String key() {
            ComponentName cn = intent.getComponent();
            return cn != null ? cn.flattenToShortString() + "|" + intent.getStringExtra(":android:show_fragment")
                    : intent.toUri(0);
        }
    }

    static Intent launcherIntent(ComponentName cn) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setComponent(cn);
        return i;
    }

    static List<Entry> load(Context c, String key) {
        List<Entry> out = new ArrayList<Entry>();
        String raw = Cfg.str(c, key, null);
        if (raw == null) {
            return out;
        }
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Intent in = Intent.parseUri(o.getString("u"), 0);
                out.add(new Entry(o.getString("l"), in));
            }
        } catch (Exception e) {
            // A corrupt store is treated as empty; it will be rewritten on the next save.
        }
        return out;
    }

    static void save(Context c, String key, List<Entry> list) {
        JSONArray a = new JSONArray();
        try {
            for (Entry e : list) {
                JSONObject o = new JSONObject();
                o.put("l", e.label);
                o.put("u", e.intent.toUri(0));
                a.put(o);
            }
        } catch (Exception ignored) {
            return;
        }
        Cfg.putStr(c, key, a.toString());
    }

    /** Adds to the home grid unless an identical entry is already there. Returns false for duplicates. */
    static boolean addHome(Context c, String label, Intent intent) {
        List<Entry> l = load(c, Cfg.HOME_ITEMS);
        Entry n = new Entry(label, intent);
        for (Entry e : l) {
            if (e.key().equals(n.key())) {
                return false;
            }
        }
        l.add(n);
        save(c, Cfg.HOME_ITEMS, l);
        return true;
    }
}
