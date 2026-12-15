package com.lumen.launcher;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TimePicker;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Lumen Reminders: tasks with an optional alert time. */
public class RemindersActivity extends Activity {
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(0, Insets.statusBar(this), 0, 0);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 6), Cfg.dp(this, 16), Cfg.dp(this, 6));
        TextView t = Ui.text(this, "Reminders", 30, Ui.FG);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView add = Ui.text(this, "+ New", 17, Ui.BLUE);
        add.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 8), Cfg.dp(this, 10), Cfg.dp(this, 8));
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                create();
            }
        });
        head.addView(add);
        TextView set = Ui.text(this, "Settings", 15, Ui.BLUE);
        set.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(RemindersActivity.this, RemSettingsActivity.class));
            }
        });
        head.addView(set);
        root.addView(head);
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Cfg.dp(this, 14), 0, Cfg.dp(this, 14), Insets.navBar(this) + Cfg.dp(this, 20));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        list.removeAllViews();
        JSONArray a = RemStore.all(this);
        List<JSONObject> open = new ArrayList<JSONObject>();
        List<JSONObject> done = new ArrayList<JSONObject>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) {
                continue;
            }
            (o.optBoolean("done") ? done : open).add(o);
        }
        Collections.sort(open, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject x, JSONObject y) {
                long a1 = x.optLong("when"), b1 = y.optLong("when");
                if (a1 == 0) a1 = Long.MAX_VALUE;
                if (b1 == 0) b1 = Long.MAX_VALUE;
                return a1 < b1 ? -1 : (a1 > b1 ? 1 : 0);
            }
        });
        if (open.isEmpty() && done.isEmpty()) {
            TextView e = Ui.text(this, "Nothing to remember.\nTap + New to add a reminder.", 16, Ui.SUB);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, Cfg.dp(this, 80), 0, 0);
            list.addView(e);
            return;
        }
        if (!open.isEmpty()) {
            list.addView(Ui.header(this, "TO DO"));
            list.addView(group(open));
        }
        if (!done.isEmpty()) {
            list.addView(Ui.header(this, "COMPLETED"));
            list.addView(group(done));
            TextView clr = Ui.text(this, "Clear completed", 15, Ui.BLUE);
            clr.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 12), 0, 0);
            clr.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    JSONArray all = RemStore.all(RemindersActivity.this);
                    for (int i = 0; i < all.length(); i++) {
                        JSONObject o = all.optJSONObject(i);
                        if (o != null && o.optBoolean("done")) {
                            RemStore.remove(RemindersActivity.this, o.optLong("id"));
                        }
                    }
                    render();
                }
            });
            list.addView(clr);
        }
    }

    private LinearLayout group(List<JSONObject> items) {
        LinearLayout g = Ui.group(this);
        SimpleDateFormat df = new SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault());
        for (final JSONObject o : items) {
            final boolean d = o.optBoolean("done");
            long when = o.optLong("when");
            String sub = when == 0 ? "No alert" : df.format(new Date(when)) + (!d && when < System.currentTimeMillis() ? "  (overdue)" : "");
            LinearLayout r = Ui.row(this, (d ? "✓  " : "○  ") + o.optString("title"), sub, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    RemStore.setDone(RemindersActivity.this, o.optLong("id"), !d);
                    render();
                }
            });
            r.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    new IosDialog.Builder(RemindersActivity.this).setTitle(o.optString("title")).setItems(new CharSequence[]{"Delete"}, new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dd, int w) {
                            RemStore.remove(RemindersActivity.this, o.optLong("id"));
                            render();
                        }
                    }).show();
                    return true;
                }
            });
            Ui.addTo(g, r);
        }
        return g;
    }

    private void create() {
        final EditText e = MsgUi.field(this, "What to remember", "", false);
        new IosDialog.Builder(this).setTitle("New reminder").setView(e)
                .setPositiveButton("Set time", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        pickTime(e.getText().toString().trim());
                    }
                }).setNegativeButton("No alert", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String s = e.getText().toString().trim();
                        if (s.length() > 0) {
                            RemStore.add(RemindersActivity.this, s, 0);
                            render();
                        }
                    }
                }).show();
    }

    private void pickTime(final String title) {
        if (title.length() == 0) {
            Ui.toast(this, "Type something first");
            return;
        }
        final Calendar c = Calendar.getInstance();
        c.add(Calendar.HOUR_OF_DAY, 1);
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(DatePicker p, int y, int m, int d) {
                c.set(y, m, d);
                new TimePickerDialog(RemindersActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker tp, int h, int min) {
                        c.set(Calendar.HOUR_OF_DAY, h);
                        c.set(Calendar.MINUTE, min);
                        c.set(Calendar.SECOND, 0);
                        RemStore.add(RemindersActivity.this, title, c.getTimeInMillis());
                        render();
                    }
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show();
            }
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }
}
