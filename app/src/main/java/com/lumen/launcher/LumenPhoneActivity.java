package com.lumen.launcher;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Lumen Phone: favorites, recents, contacts and a keypad with T9 smart search. Calls go through the system dialer. */
public class LumenPhoneActivity extends Activity {

    private static final String[] T9 = {"", "", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};

    private static final class Contact {
        String name;
        String number;
        String t9;
    }

    private final List<Contact> contacts = new ArrayList<Contact>();
    private LinearLayout content;
    private int tab = 3;
    private final StringBuilder dialed = new StringBuilder();
    private TextView number;
    private LinearLayout matches;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        loadContacts();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(0, Insets.statusBar(this), 0, Insets.navBar(this));
        LinearLayout tabs = new LinearLayout(this);
        String[] names = {"Favorites", "Recents", "Contacts", "Keypad"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, names[i], 14, Ui.FG);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Cfg.dp(this, 14), 0, Cfg.dp(this, 14));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tab = idx;
                    render();
                }
            });
            tabs.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(tabs);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        render();
    }

    private static String t9(String name) {
        StringBuilder sb = new StringBuilder();
        for (char ch : name.toLowerCase(java.util.Locale.US).toCharArray()) {
            boolean found = false;
            for (int d = 2; d <= 9 && !found; d++) {
                if (T9[d].indexOf(ch) >= 0) {
                    sb.append(d);
                    found = true;
                }
            }
            if (!found && Character.isDigit(ch)) {
                sb.append(ch);
            }
            if (!found && ch == ' ') {
                sb.append(' ');
            }
        }
        return sb.toString();
    }

    private void loadContacts() {
        try {
            Cursor c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    Contact k = new Contact();
                    k.name = c.getString(0);
                    k.number = c.getString(1);
                    if (k.name != null && k.number != null) {
                        k.t9 = t9(k.name);
                        contacts.add(k);
                    }
                }
                c.close();
            }
        } catch (Throwable ignored) {
            // contacts permission denied
        }
    }

    private void call(String num) {
        try {
            startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num))));
        } catch (Throwable t) {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num))));
        }
    }

    private void render() {
        content.removeAllViews();
        if (tab == 3) {
            keypad();
            return;
        }
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Cfg.dp(this, 12), 0, Cfg.dp(this, 60));
        sv.addView(list);
        content.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout g = Ui.group(this);
        list.addView(g);
        if (tab == 2) {
            for (final Contact k : contacts) {
                Ui.addTo(g, Ui.row(this, k.name, k.number, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        call(k.number);
                    }
                }));
            }
        } else if (tab == 0) {
            try {
                Cursor c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                        ContactsContract.Contacts.STARRED + "=1", null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
                if (c != null) {
                    while (c.moveToNext()) {
                        final String num = c.getString(1);
                        Ui.addTo(g, Ui.row(this, c.getString(0), num, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                call(num);
                            }
                        }));
                    }
                    c.close();
                }
            } catch (Throwable ignored) {
                // permission denied
            }
        } else {
            try {
                Cursor c = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                        new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE},
                        null, null, CallLog.Calls.DATE + " DESC LIMIT 100");
                if (c != null) {
                    DateFormat df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
                    while (c.moveToNext()) {
                        final String num = c.getString(0);
                        String nm = c.getString(1);
                        int type = c.getInt(2);
                        String kind = type == CallLog.Calls.MISSED_TYPE ? "Missed" : type == CallLog.Calls.OUTGOING_TYPE ? "Outgoing" : "Incoming";
                        LinearLayout r = Ui.row(this, nm != null && nm.length() > 0 ? nm : num, kind + "  •  " + df.format(new Date(c.getLong(3))),
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        call(num);
                                    }
                                });
                        Ui.addTo(g, r);
                    }
                    c.close();
                }
            } catch (Throwable ignored) {
                // permission denied
            }
        }
        if (g.getChildCount() == 0) {
            Ui.addTo(g, Ui.row(this, "Nothing here yet", null, null));
        }
    }

    private void keypad() {
        number = Ui.text(this, dialed.toString(), 34, Ui.FG);
        number.setGravity(Gravity.CENTER);
        number.setSingleLine(true);
        number.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 22), Cfg.dp(this, 16), Cfg.dp(this, 6));
        content.addView(number);
        matches = new LinearLayout(this);
        matches.setOrientation(LinearLayout.VERTICAL);
        matches.setPadding(Cfg.dp(this, 16), 0, Cfg.dp(this, 16), 0);
        content.addView(matches, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        String[][] keys = {{"1", "", "2", "ABC", "3", "DEF"}, {"4", "GHI", "5", "JKL", "6", "MNO"},
                {"7", "PQRS", "8", "TUV", "9", "WXYZ"}, {"*", "", "0", "+", "#", ""}};
        for (String[] row : keys) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER);
            for (int i = 0; i < 6; i += 2) {
                r.addView(key(row[i], row[i + 1]));
            }
            content.addView(r);
        }
        LinearLayout last = new LinearLayout(this);
        last.setGravity(Gravity.CENTER);
        last.setPadding(0, Cfg.dp(this, 6), 0, Cfg.dp(this, 14));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Cfg.dp(this, 72), Cfg.dp(this, 72));
        cp.setMargins(Cfg.dp(this, 24), 0, Cfg.dp(this, 24), 0);
        android.widget.FrameLayout cf = new android.widget.FrameLayout(this);
        cf.setBackground(Ui.rounded(0xFF34C759, Cfg.dp(this, 36)));
        cf.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 20), Cfg.dp(this, 20), Cfg.dp(this, 20));
        cf.addView(new Glyph(this, Glyph.PHONE, 0xFFFFFFFF, 0), new android.widget.FrameLayout.LayoutParams(Cfg.dp(this, 32), Cfg.dp(this, 32)));
        cf.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dialed.length() > 0) {
                    call(dialed.toString());
                }
            }
        });
        last.addView(new View(this), new LinearLayout.LayoutParams(Cfg.dp(this, 72), 1));
        last.addView(cf, cp);
        TextView del = Ui.text(this, "⌫", 26, Ui.FG);
        del.setGravity(Gravity.CENTER);
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dialed.length() > 0) {
                    dialed.setLength(dialed.length() - 1);
                    refreshKeypad();
                }
            }
        });
        del.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                dialed.setLength(0);
                refreshKeypad();
                return true;
            }
        });
        last.addView(del, new LinearLayout.LayoutParams(Cfg.dp(this, 72), Cfg.dp(this, 72)));
        content.addView(last);
        refreshKeypad();
    }

    private View key(final String digit, String letters) {
        LinearLayout k = new LinearLayout(this);
        k.setOrientation(LinearLayout.VERTICAL);
        k.setGravity(Gravity.CENTER);
        k.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 36)));
        TextView d = Ui.text(this, digit, 28, Ui.FG);
        d.setGravity(Gravity.CENTER);
        k.addView(d);
        if (letters.length() > 0) {
            TextView l = Ui.text(this, letters, 9, Ui.SUB);
            l.setGravity(Gravity.CENTER);
            k.addView(l);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Cfg.dp(this, 72), Cfg.dp(this, 62));
        lp.setMargins(Cfg.dp(this, 12), Cfg.dp(this, 5), Cfg.dp(this, 12), Cfg.dp(this, 5));
        k.setLayoutParams(lp);
        k.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialed.append(digit);
                refreshKeypad();
            }
        });
        return k;
    }

    private void refreshKeypad() {
        number.setText(dialed.toString());
        matches.removeAllViews();
        if (dialed.length() == 0) {
            return;
        }
        String q = dialed.toString();
        int shown = 0;
        for (final Contact k : contacts) {
            boolean hit = k.number.replaceAll("[^0-9+]", "").contains(q);
            if (!hit) {
                for (String w : k.t9.split(" ")) {
                    if (w.startsWith(q)) {
                        hit = true;
                        break;
                    }
                }
            }
            if (hit && shown++ < 3) {
                TextView t = Ui.text(this, k.name + "   " + k.number, 15, Ui.BLUE);
                t.setGravity(Gravity.CENTER);
                t.setPadding(0, Cfg.dp(this, 8), 0, Cfg.dp(this, 8));
                t.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialed.setLength(0);
                        dialed.append(k.number);
                        refreshKeypad();
                    }
                });
                matches.addView(t);
            }
        }
    }
}
