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

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Lumen Calendar: month grid, day agenda, events with reminders. */
public class CalendarActivity extends Activity {
    private final Calendar month = Calendar.getInstance();
    private long selected = System.currentTimeMillis();
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Cfg.dp(this, 14), Insets.statusBar(this) + Cfg.dp(this, 6), Cfg.dp(this, 14), Insets.navBar(this) + Cfg.dp(this, 20));
        sv.addView(body);
        setContentView(sv);
        month.set(Calendar.DAY_OF_MONTH, 1);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        body.removeAllViews();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(this, new SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(month.getTime()), 28, Ui.FG);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(pill("‹", new View.OnClickListener() {
            @Override public void onClick(View v) {
                month.add(Calendar.MONTH, -1);
                render();
            }
        }));
        top.addView(pill("Today", new View.OnClickListener() {
            @Override public void onClick(View v) {
                month.setTimeInMillis(System.currentTimeMillis());
                month.set(Calendar.DAY_OF_MONTH, 1);
                selected = System.currentTimeMillis();
                render();
            }
        }));
        top.addView(pill("›", new View.OnClickListener() {
            @Override public void onClick(View v) {
                month.add(Calendar.MONTH, 1);
                render();
            }
        }));
        top.addView(pill("⚙", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(CalendarActivity.this, CalSettingsActivity.class));
            }
        }));
        body.addView(top);

        int first = Integer.parseInt(Cfg.str(this, "cal_first", "1")); // Calendar.SUNDAY=1, MONDAY=2
        String[] dn = {"S", "M", "T", "W", "T", "F", "S"};
        LinearLayout hdr = new LinearLayout(this);
        for (int i = 0; i < 7; i++) {
            TextView d = Ui.text(this, dn[(first - 1 + i) % 7], 12, Ui.SUB);
            d.setGravity(Gravity.CENTER);
            d.setPadding(0, Cfg.dp(this, 10), 0, Cfg.dp(this, 4));
            hdr.addView(d, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        body.addView(hdr);

        int y = month.get(Calendar.YEAR);
        int mo = month.get(Calendar.MONTH);
        Calendar k = Calendar.getInstance();
        k.set(y, mo, 1, 12, 0, 0);
        int lead = (k.get(Calendar.DAY_OF_WEEK) - first + 7) % 7;
        int days = k.getActualMaximum(Calendar.DAY_OF_MONTH);
        boolean[] busy = CalStore.busy(this, y, mo);
        Calendar now = Calendar.getInstance();
        Calendar sel = Calendar.getInstance();
        sel.setTimeInMillis(selected);
        int cell = 0;
        LinearLayout row = null;
        for (int i = 0; i < ((lead + days + 6) / 7) * 7; i++) {
            if (i % 7 == 0) {
                row = new LinearLayout(this);
                body.addView(row);
            }
            int d = i - lead + 1;
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setGravity(Gravity.CENTER);
            if (d >= 1 && d <= days) {
                final int day = d;
                boolean isSel = sel.get(Calendar.YEAR) == y && sel.get(Calendar.MONTH) == mo && sel.get(Calendar.DAY_OF_MONTH) == d;
                boolean today = now.get(Calendar.YEAR) == y && now.get(Calendar.MONTH) == mo && now.get(Calendar.DAY_OF_MONTH) == d;
                TextView n = Ui.text(this, String.valueOf(d), 17, isSel ? 0xFFFFFFFF : (today ? 0xFFFF3B30 : Ui.FG));
                n.setGravity(Gravity.CENTER);
                if (isSel) {
                    n.setBackground(Ui.rounded(today ? 0xFFFF3B30 : Ui.BLUE, Cfg.dp(this, 18)));
                }
                c.addView(n, new LinearLayout.LayoutParams(Cfg.dp(this, 36), Cfg.dp(this, 36)));
                TextView dot = Ui.text(this, busy[d] ? "•" : " ", 14, Ui.BLUE);
                c.addView(dot);
                c.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Calendar z = Calendar.getInstance();
                        z.set(month.get(Calendar.YEAR), month.get(Calendar.MONTH), day, 12, 0, 0);
                        selected = z.getTimeInMillis();
                        render();
                    }
                });
            }
            row.addView(c, new LinearLayout.LayoutParams(0, Cfg.dp(this, 54), 1f));
            cell++;
        }

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, Cfg.dp(this, 18), 0, Cfg.dp(this, 6));
        TextView dl = Ui.text(this, new SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(new Date(selected)), 18, Ui.FG);
        dl.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        head.addView(dl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(pill("+ New", new View.OnClickListener() {
            @Override public void onClick(View v) {
                CalStore.Ev e = new CalStore.Ev();
                Calendar z = Calendar.getInstance();
                Calendar s = Calendar.getInstance();
                s.setTimeInMillis(selected);
                z.set(s.get(Calendar.YEAR), s.get(Calendar.MONTH), s.get(Calendar.DAY_OF_MONTH), Math.min(23, Calendar.getInstance().get(Calendar.HOUR_OF_DAY) + 1), 0, 0);
                e.start = z.getTimeInMillis();
                e.end = e.start + 3600000L;
                e.remind = Integer.parseInt(Cfg.str(CalendarActivity.this, "cal_remind", "10"));
                edit(e);
            }
        }));
        body.addView(head);
        List<CalStore.Ev> evs = CalStore.forDay(this, selected);
        LinearLayout g = Ui.group(this);
        if (evs.isEmpty()) {
            Ui.addTo(g, Ui.row(this, "No events", "Tap + New to add one", null));
        }
        SimpleDateFormat tf = new SimpleDateFormat(Cfg.bool(this, "clock_24h", true) ? "HH:mm" : "h:mm a", Locale.getDefault());
        for (final CalStore.Ev e : evs) {
            String when = e.allDay ? "All day" : tf.format(new Date(e.start)) + " to " + tf.format(new Date(e.end));
            if (e.system) {
                when += "  •  Phone calendar";
            } else if (e.remind >= 0) {
                when += "  •  Reminder " + e.remind + " min before";
            }
            Ui.addTo(g, Ui.row(this, e.title.length() == 0 ? "(No title)" : e.title, when, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (e.system) {
                        Ui.toast(CalendarActivity.this, "Edit this one in the phone's own calendar");
                    } else {
                        edit(e);
                    }
                }
            }));
        }
        body.addView(g);
    }

    private TextView pill(String s, View.OnClickListener l) {
        TextView v = Ui.text(this, s, 20, Ui.BLUE);
        v.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 6), Cfg.dp(this, 10), Cfg.dp(this, 6));
        v.setOnClickListener(l);
        return v;
    }

    // ------------------------------------------------------------ editing

    private void edit(final CalStore.Ev e) {
        final boolean isNew = e.id == 0;
        final EditText title = MsgUi.field(this, "Title", e.title, false);
        final EditText note = MsgUi.field(this, "Notes", e.note, true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(title);
        box.addView(note);
        final SimpleDateFormat df = new SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault());
        final SimpleDateFormat tm = new SimpleDateFormat("HH:mm", Locale.getDefault());
        final TextView dateV = pillRow(box, "Date", df.format(new Date(e.start)));
        final TextView startV = pillRow(box, "Starts", tm.format(new Date(e.start)));
        final TextView endV = pillRow(box, "Ends", tm.format(new Date(e.end)));
        final TextView remV = pillRow(box, "Reminder", remText(e.remind));
        dateV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final Calendar c = Calendar.getInstance();
                c.setTimeInMillis(e.start);
                new DatePickerDialog(CalendarActivity.this, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(DatePicker p, int y, int m, int d) {
                        Calendar s = Calendar.getInstance();
                        s.setTimeInMillis(e.start);
                        long len = e.end - e.start;
                        s.set(y, m, d);
                        e.start = s.getTimeInMillis();
                        e.end = e.start + len;
                        dateV.setText(df.format(new Date(e.start)));
                    }
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
            }
        });
        startV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final Calendar c = Calendar.getInstance();
                c.setTimeInMillis(e.start);
                new TimePickerDialog(CalendarActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker p, int h, int mi) {
                        long len = e.end - e.start;
                        Calendar s = Calendar.getInstance();
                        s.setTimeInMillis(e.start);
                        s.set(Calendar.HOUR_OF_DAY, h);
                        s.set(Calendar.MINUTE, mi);
                        e.start = s.getTimeInMillis();
                        e.end = e.start + len;
                        startV.setText(tm.format(new Date(e.start)));
                        endV.setText(tm.format(new Date(e.end)));
                    }
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show();
            }
        });
        endV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final Calendar c = Calendar.getInstance();
                c.setTimeInMillis(e.end);
                new TimePickerDialog(CalendarActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker p, int h, int mi) {
                        Calendar s = Calendar.getInstance();
                        s.setTimeInMillis(e.start);
                        s.set(Calendar.HOUR_OF_DAY, h);
                        s.set(Calendar.MINUTE, mi);
                        long end = s.getTimeInMillis();
                        e.end = end > e.start ? end : e.start + 1800000L;
                        endV.setText(tm.format(new Date(e.end)));
                    }
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show();
            }
        });
        remV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final int[] vals = {-1, 0, 5, 10, 30, 60, 1440};
                CharSequence[] items = new CharSequence[vals.length];
                for (int i = 0; i < vals.length; i++) {
                    items[i] = remText(vals[i]);
                }
                new IosDialog.Builder(CalendarActivity.this).setTitle("Reminder").setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        e.remind = vals[w];
                        remV.setText(remText(e.remind));
                    }
                }).show();
            }
        });
        IosDialog.Builder db = new IosDialog.Builder(this).setTitle(isNew ? "New event" : "Event").setView(box);
        db.setPositiveButton("Save", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                e.title = title.getText().toString().trim();
                e.note = note.getText().toString().trim();
                if (e.title.length() == 0) {
                    e.title = "Event";
                }
                CalStore.put(CalendarActivity.this, e);
                selected = e.start;
                render();
            }
        });
        if (isNew) {
            db.setNegativeButton("Cancel", null);
        } else {
            db.setNegativeButton("Delete", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    CalStore.remove(CalendarActivity.this, e);
                    render();
                }
            });
        }
        db.show();
    }

    private String remText(int m) {
        if (m < 0) {
            return "None";
        }
        if (m == 0) {
            return "At the time";
        }
        if (m >= 1440) {
            return "1 day before";
        }
        if (m >= 60) {
            return (m / 60) + " hour before";
        }
        return m + " minutes before";
    }

    private TextView pillRow(LinearLayout box, String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Cfg.dp(this, 6), Cfg.dp(this, 10), Cfg.dp(this, 6), Cfg.dp(this, 4));
        r.addView(Ui.text(this, label, 16, Ui.FG), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = Ui.text(this, value, 16, Ui.BLUE);
        r.addView(v);
        box.addView(r);
        return v;
    }
}
