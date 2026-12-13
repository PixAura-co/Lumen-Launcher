package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Bundle;
import android.os.Vibrator;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Lumen Phone: favorites, recents, contacts and a keypad with smart search; contacts open a full contact page. */
public class LumenPhoneActivity extends Activity {

    private static final String[] T9 = {"", "", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};
    private static final int[] TONES = {ToneGenerator.TONE_DTMF_0, ToneGenerator.TONE_DTMF_1, ToneGenerator.TONE_DTMF_2, ToneGenerator.TONE_DTMF_3,
            ToneGenerator.TONE_DTMF_4, ToneGenerator.TONE_DTMF_5, ToneGenerator.TONE_DTMF_6, ToneGenerator.TONE_DTMF_7, ToneGenerator.TONE_DTMF_8,
            ToneGenerator.TONE_DTMF_9};

    private static final class Contact {
        String name;
        String number;
        String t9;
        boolean starred;
    }

    private final List<Contact> contacts = new ArrayList<Contact>();
    private LinearLayout content;
    private int tab = 3;
    private final StringBuilder dialed = new StringBuilder();
    private TextView number;
    private LinearLayout matches;
    private String filter = "";
    private ToneGenerator tone;
    private FloatingTabBar bar;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        tab = Math.max(0, Math.min(3, Cfg.sp(this).getInt("phone_tab", 3)));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(0, Insets.statusBar(this), 0, 0);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 8), Cfg.dp(this, 12), Cfg.dp(this, 2));
        TextView title = Ui.text(this, "Phone", 30, Ui.FG);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView more = Ui.text(this, "More", 16, Ui.BLUE);
        more.setPadding(Cfg.dp(this, 12), Cfg.dp(this, 8), Cfg.dp(this, 12), Cfg.dp(this, 8));
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                moreMenu();
            }
        });
        head.addView(more);
        root.addView(head);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, Cfg.dp(this, 92));
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        bar = new FloatingTabBar(this, new String[]{"Favorites", "Recents", "Contacts", "Keypad"},
                new String[]{"star.fill", "clock.fill", "person.crop.circle.fill", "square.grid.2x2.fill"},
                tab, new FloatingTabBar.OnSelect() {
                    @Override public void on(int i) {
                        tab = i;
                        filter = "";
                        render();
                    }
                });
        setContentView(FloatingTabBar.host(this, root, bar));
        try {
            tone = new ToneGenerator(AudioManager.STREAM_DTMF, 70);
        } catch (Throwable t) {
            tone = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.refresh(this);
        loadContacts();
        render();
    }

    @Override
    protected void onDestroy() {
        if (tone != null) {
            tone.release();
        }
        super.onDestroy();
    }

    private static String t9(String name) {
        StringBuilder sb = new StringBuilder();
        for (char ch : name.toLowerCase(Locale.US).toCharArray()) {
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
        contacts.clear();
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
                            ContactsContract.CommonDataKinds.Phone.STARRED},
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC");
            while (c != null && c.moveToNext()) {
                Contact k = new Contact();
                k.name = c.getString(0);
                k.number = c.getString(1);
                k.starred = c.getInt(2) == 1;
                if (k.name != null && k.number != null) {
                    k.t9 = t9(k.name);
                    contacts.add(k);
                }
            }
        } catch (Throwable ignored) {
            // contacts permission denied
        } finally {
            if (c != null) {
                c.close();
            }
        }
        if (Cfg.bool(this, "phone_sort_last", false)) {
            Collections.sort(contacts, new Comparator<Contact>() {
                @Override public int compare(Contact a, Contact b2) {
                    return lastFirst(a.name).compareToIgnoreCase(lastFirst(b2.name));
                }
            });
        }
    }

    private static String lastFirst(String n) {
        int i = n.trim().lastIndexOf(' ');
        return i < 0 ? n : n.substring(i + 1) + " " + n.substring(0, i);
    }

    private void call(final String num) {
        if (Cfg.bool(this, "phone_confirm", false)) {
            new IosDialog.Builder(this).setTitle("Call " + num + "?").setPositiveButton("Call", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    placeCall(num);
                }
            }).setNegativeButton("Cancel", null).show();
        } else {
            placeCall(num);
        }
    }

    private void placeCall(String num) {
        Cfg.putStr(this, "phone_last_dialed", num);
        try {
            startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num))));
        } catch (Throwable t) {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num))));
        }
    }

    private void openContact(String name, String num) {
        Intent in = new Intent(this, ContactViewerActivity.class);
        in.putExtra("number", num);
        in.putExtra("name", name == null ? "" : name);
        startActivity(in);
    }

    private void moreMenu() {
        final CharSequence[] items = {"New contact", "Clear call history", "Phone settings"};
        new IosDialog.Builder(this).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w == 0) {
                    startActivity(new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI));
                } else if (w == 1) {
                    new IosDialog.Builder(LumenPhoneActivity.this).setTitle("Clear all call history?").setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dd, int ww) {
                            try {
                                getContentResolver().delete(CallLog.Calls.CONTENT_URI, null, null);
                            } catch (Throwable t) {
                                Ui.toast(LumenPhoneActivity.this, "This phone won't let Lumen clear the log");
                            }
                            render();
                        }
                    }).setNegativeButton("Cancel", null).show();
                } else {
                    startActivity(new Intent(LumenPhoneActivity.this, PhoneSettingsActivity.class));
                }
            }
        }).show();
    }

    // ------------------------------------------------------------------ tabs

    private void render() {
        content.removeAllViews();
        if (tab == 3) {
            keypad();
            return;
        }
        if (tab == 2) {
            EditText s = MsgUi.field(this, "Search contacts", filter, false);
            s.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence x, int a, int b, int c) {
                }

                @Override public void onTextChanged(CharSequence x, int a, int b, int c) {
                }

                @Override public void afterTextChanged(Editable e) {
                    filter = e.toString().trim();
                    renderContacts();
                }
            });
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sl.setMargins(Cfg.dp(this, 16), Cfg.dp(this, 4), Cfg.dp(this, 16), Cfg.dp(this, 6));
            content.addView(s, sl);
        }
        ScrollView sv = new ScrollView(this);
        sv.setTag("list");
        content.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (tab == 2) {
            renderContacts();
        } else if (tab == 0) {
            renderFavorites(sv);
        } else {
            renderRecents(sv);
        }
    }

    private ScrollView listView() {
        for (int i = 0; i < content.getChildCount(); i++) {
            View v = content.getChildAt(i);
            if (v instanceof ScrollView) {
                return (ScrollView) v;
            }
        }
        return null;
    }

    private LinearLayout fresh(ScrollView sv) {
        sv.removeAllViews();
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Cfg.dp(this, 6), 0, Cfg.dp(this, 40));
        sv.addView(list);
        return list;
    }

    private View person(final String name, final String num, String sub, boolean fav) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 8), Cfg.dp(this, 20), Cfg.dp(this, 8));
        AvatarView av = new AvatarView(this);
        av.setName(name);
        r.addView(av, new LinearLayout.LayoutParams(Cfg.dp(this, 44), Cfg.dp(this, 44)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(Cfg.dp(this, 14), 0, 0, 0);
        mid.addView(Ui.text(this, (fav ? "★ " : "") + name, 16, Ui.FG));
        if (sub != null) {
            mid.addView(Ui.text(this, sub, 13, Ui.SUB));
        }
        r.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openContact(name, num);
            }
        });
        r.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                call(num);
                return true;
            }
        });
        return r;
    }

    private void renderContacts() {
        ScrollView sv = listView();
        if (sv == null) {
            return;
        }
        LinearLayout list = fresh(sv);
        TextView add = Ui.text(this, "+  New contact", 16, Ui.BLUE);
        add.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 10), Cfg.dp(this, 20), Cfg.dp(this, 10));
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI));
            }
        });
        list.addView(add);
        String last = "";
        String f = filter.toLowerCase(Locale.US);
        int shown = 0;
        for (Contact k : contacts) {
            if (f.length() > 0 && !k.name.toLowerCase(Locale.US).contains(f) && !k.number.replaceAll("[^0-9+]", "").contains(f)) {
                continue;
            }
            String letter = k.name.length() == 0 ? "#" : k.name.substring(0, 1).toUpperCase(Locale.US);
            if (!Character.isLetter(letter.charAt(0))) {
                letter = "#";
            }
            if (!letter.equals(last)) {
                last = letter;
                TextView h = Ui.text(this, letter, 13, Ui.SUB);
                h.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 10), 0, Cfg.dp(this, 2));
                list.addView(h);
            }
            list.addView(person(k.name, k.number, k.number, k.starred));
            shown++;
        }
        if (shown == 0) {
            TextView e = Ui.text(this, contacts.isEmpty() ? "No contacts (or permission denied)" : "No matches", 15, Ui.SUB);
            e.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 30), 0, 0);
            list.addView(e);
        }
    }

    private void renderFavorites(ScrollView sv) {
        LinearLayout list = fresh(sv);
        int shown = 0;
        for (Contact k : contacts) {
            if (k.starred) {
                list.addView(person(k.name, k.number, k.number, false));
                shown++;
            }
        }
        if (shown == 0) {
            TextView e = Ui.text(this, "No favorites yet. Open a contact and tap Favorite", 15, Ui.SUB);
            e.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 30), Cfg.dp(this, 20), 0);
            list.addView(e);
        }
    }

    private void renderRecents(ScrollView sv) {
        LinearLayout list = fresh(sv);
        Cursor c = null;
        int shown = 0;
        try {
            c = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                    new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls._ID},
                    null, null, CallLog.Calls.DATE + " DESC LIMIT 150");
            DateFormat df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
            String prevNum = null;
            int prevType = -1;
            LinearLayout prevRow = null;
            int prevCount = 1;
            while (c != null && c.moveToNext()) {
                final String num = c.getString(0) == null ? "" : c.getString(0);
                String nm = c.getString(1);
                final String nameShown = nm != null && nm.length() > 0 ? nm : (num.length() == 0 ? "Unknown" : num);
                int type = c.getInt(2);
                long dur = c.getLong(4);
                final long id = c.getLong(5);
                if (num.equals(prevNum) && type == prevType && prevRow != null) {
                    prevCount++;
                    ((TextView) ((LinearLayout) prevRow.getChildAt(1)).getChildAt(0)).setText(prevName(prevRow) + " (" + prevCount + ")");
                    continue;
                }
                String arrow = type == CallLog.Calls.MISSED_TYPE ? "✕ Missed" : type == CallLog.Calls.OUTGOING_TYPE ? "↗ Outgoing" : "↙ Incoming";
                String durS = type == CallLog.Calls.MISSED_TYPE || dur == 0 ? "" : "  •  " + (dur / 60) + "m " + (dur % 60) + "s";
                LinearLayout r = new LinearLayout(this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 9), Cfg.dp(this, 14), Cfg.dp(this, 9));
                AvatarView av = new AvatarView(this);
                av.setName(nameShown);
                r.addView(av, new LinearLayout.LayoutParams(Cfg.dp(this, 44), Cfg.dp(this, 44)));
                LinearLayout mid = new LinearLayout(this);
                mid.setOrientation(LinearLayout.VERTICAL);
                mid.setPadding(Cfg.dp(this, 14), 0, 0, 0);
                TextView t1 = Ui.text(this, nameShown, 16, type == CallLog.Calls.MISSED_TYPE ? 0xFFFF3B30 : Ui.FG);
                t1.setTag(nameShown);
                mid.addView(t1);
                mid.addView(Ui.text(this, arrow + "  •  " + df.format(new Date(c.getLong(3))) + durS, 12, Ui.SUB));
                r.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView info = Ui.text(this, "ⓘ", 22, Ui.BLUE);
                info.setPadding(Cfg.dp(this, 12), Cfg.dp(this, 6), Cfg.dp(this, 8), Cfg.dp(this, 6));
                info.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        openContact(nameShown.equals(num) ? "" : nameShown, num);
                    }
                });
                r.addView(info);
                r.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (num.length() > 0) {
                            call(num);
                        }
                    }
                });
                r.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        recentMenu(nameShown, num, id);
                        return true;
                    }
                });
                list.addView(r);
                prevNum = num;
                prevType = type;
                prevRow = r;
                prevCount = 1;
                shown++;
            }
        } catch (Throwable ignored) {
            // permission denied
        } finally {
            if (c != null) {
                c.close();
            }
        }
        if (shown == 0) {
            TextView e = Ui.text(this, "No recent calls", 15, Ui.SUB);
            e.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 30), 0, 0);
            list.addView(e);
        }
    }

    private String prevName(LinearLayout row) {
        Object t = ((LinearLayout) row.getChildAt(1)).getChildAt(0).getTag();
        return t == null ? "" : t.toString();
    }

    private void recentMenu(final String name, final String num, final long id) {
        final CharSequence[] items = {"Call", "Message", "Copy number", "Block number", "Delete from history"};
        new IosDialog.Builder(this).setTitle(name).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w == 0) {
                    call(num);
                } else if (w == 1) {
                    startActivity(new Intent(LumenPhoneActivity.this, MessageThreadActivity.class).putExtra("address", num));
                } else if (w == 2) {
                    ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("number", num));
                    Ui.toast(LumenPhoneActivity.this, "Copied");
                } else if (w == 3) {
                    MsgPrefs.add(LumenPhoneActivity.this, MsgPrefs.BLOCKED, MsgStore.norm(num));
                    Ui.toast(LumenPhoneActivity.this, "Blocked");
                } else {
                    try {
                        getContentResolver().delete(CallLog.Calls.CONTENT_URI, CallLog.Calls._ID + "=" + id, null);
                    } catch (Throwable t) {
                        Ui.toast(LumenPhoneActivity.this, "This phone won't let Lumen delete it");
                    }
                    render();
                }
            }
        }).show();
    }

    // ------------------------------------------------------------------ keypad

    private void keypad() {
        number = Ui.text(this, dialed.toString(), 34, Ui.FG);
        number.setGravity(Gravity.CENTER);
        number.setSingleLine(true);
        number.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 14), Cfg.dp(this, 16), Cfg.dp(this, 6));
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
        TextView addC = Ui.text(this, "Add", 15, Ui.BLUE);
        addC.setGravity(Gravity.CENTER);
        addC.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dialed.length() > 0) {
                    Intent in = new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI);
                    in.putExtra(ContactsContract.Intents.Insert.PHONE, dialed.toString());
                    startActivity(in);
                }
            }
        });
        last.addView(addC, new LinearLayout.LayoutParams(Cfg.dp(this, 72), Cfg.dp(this, 72)));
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
                press(digit);
            }
        });
        k.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                return longPress(digit);
            }
        });
        return k;
    }

    private void press(String digit) {
        dialed.append(digit);
        if (Cfg.bool(this, "phone_sound", true) && tone != null && digit.length() == 1 && Character.isDigit(digit.charAt(0))) {
            try {
                tone.startTone(TONES[digit.charAt(0) - '0'], 90);
            } catch (Throwable ignored) {
                // no tone
            }
        }
        if (Cfg.bool(this, "phone_haptic", true)) {
            try {
                ((Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(12);
            } catch (Throwable ignored) {
                // no vibrator
            }
        }
        refreshKeypad();
    }

    private boolean longPress(String digit) {
        if (digit.equals("0")) {
            if (dialed.length() > 0) {
                dialed.setLength(dialed.length() - 1);
            }
            dialed.append('+');
            refreshKeypad();
            return true;
        }
        if (digit.equals("1")) {
            try {
                startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("voicemail:1")));
            } catch (Throwable t) {
                Ui.toast(this, "Voicemail is not set up on this phone");
            }
            return true;
        }
        if (digit.length() == 1 && digit.charAt(0) >= '2' && digit.charAt(0) <= '9') {
            String n = Cfg.str(this, "phone_sd_" + digit, "");
            if (n.length() == 0) {
                Ui.toast(this, "Key " + digit + " has no speed dial. Set it in Phone settings");
            } else {
                call(n);
            }
            if (dialed.length() > 0) {
                dialed.setLength(dialed.length() - 1);
            }
            refreshKeypad();
            return true;
        }
        return false;
    }

    private void refreshKeypad() {
        number.setText(dialed.toString());
        matches.removeAllViews();
        if (dialed.length() == 0 || !Cfg.bool(this, "phone_t9", true)) {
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
