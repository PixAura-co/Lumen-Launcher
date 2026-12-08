package com.lumen.launcher;

 dev/ios27-pass
import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;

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
 main
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

 dev/ios27-pass
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Phone: Favourites, Recents, Contacts and a glass Keypad with a bottom tab bar, progressive blur under the
 * header and above the tab bar. Reads the call log and contacts (runtime permissions on Android 6+), places
 * calls with ACTION_CALL and falls back to the dialer.
 */
public class LumenPhoneActivity extends Activity {

    private static final int REQ_PERM = 81;
    private static final String[] PERMS = {Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG,
            Manifest.permission.CALL_PHONE};
    private static final String[] TITLES = {"Favourites", "Recents", "Contacts", "Keypad"};
    private static final String[][] KEYS = {{"1", ""}, {"2", "ABC"}, {"3", "DEF"}, {"4", "GHI"}, {"5", "JKL"}, {"6", "MNO"},
            {"7", "PQRS"}, {"8", "TUV"}, {"9", "WXYZ"}, {"*", ""}, {"0", "+"}, {"#", ""}};

    private static final class Contact {
        long id;
        String name;
        boolean starred;
    }

    private static final class Call {
        String number;
        String name;
        int type;
        long date;
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private FrameLayout pages;
    private ProgressiveBlurView pbv;
    private TextView barTitle;
    private LinearLayout tabBar;
    private MsgIcon[] tabIcons = new MsgIcon[4];
    private TextView[] tabLabels = new TextView[4];
    private FrameLayout detail;
    private int barH;
    private int tabH;
    private int tab = 1;

    private ScrollView favSv;
    private LinearLayout favCol;
    private ScrollView recSv;
    private LinearLayout recCol;
    private LinearLayout recRows;
    private ScrollView conSv;
    private LinearLayout conCol;
    private LinearLayout conRows;
    private LinearLayout indexCol;
    private FrameLayout conPage;
    private LinearLayout keyPage;
    private TextView numberView;
    private TextView nameView;
    private MsgIcon deleteBtn;
    private final StringBuilder dial = new StringBuilder();
    private ToneGenerator tone;

    private List<Contact> contacts = new ArrayList<Contact>();
    private List<Call> calls = new ArrayList<Call>();
    private boolean missedOnly;
    private String query = "";
    private final Map<String, View> sectionViews = new LinkedHashMap<String, View>();

    // ------------------------------------------------------------------ lifecycle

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
 main

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
 dev/ios27-pass
        barH = MsgUi.topInset(this) + Cfg.dp(this, 52);
        tabH = Cfg.dp(this, 56) + MsgUi.botInset(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        pages = new FrameLayout(this);
        pbv = new ProgressiveBlurView(this);
        pbv.setBase(Ui.BG);
        pbv.setTint(Ui.light ? 0x66F2F2F7 : 0x55000000);
        pbv.setTarget(pages);
        root.addView(pbv, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));

        buildFavourites();
        buildRecents();
        buildContacts();
        buildKeypad();

        barTitle = Ui.text(this, "", 17, Ui.FG);
        barTitle.setTypeface(null, Typeface.BOLD);
        barTitle.setGravity(Gravity.CENTER);
        barTitle.setPadding(0, MsgUi.topInset(this), 0, 0);
        root.addView(barTitle, new FrameLayout.LayoutParams(MsgUi.MATCH, barH, Gravity.TOP));

        buildTabBar();
        setContentView(root);
        try {
            tone = new ToneGenerator(AudioManager.STREAM_DTMF, 60);
        } catch (Throwable t) {
            tone = null;
        }
        String num = null;
        Intent in = getIntent();
        if (in != null && in.getData() != null && "tel".equals(in.getData().getScheme())) {
            num = in.getData().getSchemeSpecificPart();
        }
        if (num != null && num.length() > 0) {
            dial.append(num);
            tab = 3;
        }
        show(tab);
        ensurePerms();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadAll();
    }

    @Override
    protected void onDestroy() {
        if (tone != null) {
            tone.release();
            tone = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (detail != null) {
            closeDetail();
        } else {
            super.onBackPressed();
        }
    }

    private boolean has(String perm) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private void ensurePerms() {
        if (Build.VERSION.SDK_INT < 23) {
            return;
        }
        List<String> need = new ArrayList<String>();
        for (String p : PERMS) {
            if (!has(p)) {
                need.add(p);
            }
        }
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), REQ_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        loadAll();
    }

    // ------------------------------------------------------------------ data

    private void loadAll() {
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Contact> cs = new ArrayList<Contact>();
                final List<Call> ls = new ArrayList<Call>();
                if (has(Manifest.permission.READ_CONTACTS)) {
                    Cursor c = null;
                    try {
                        c = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                                new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME,
                                        ContactsContract.Contacts.STARRED},
                                ContactsContract.Contacts.HAS_PHONE_NUMBER + "=1", null,
                                ContactsContract.Contacts.DISPLAY_NAME + " COLLATE LOCALIZED ASC");
                        while (c != null && c.moveToNext()) {
                            Contact k = new Contact();
                            k.id = c.getLong(0);
                            k.name = c.getString(1) == null ? "" : c.getString(1);
                            k.starred = c.getInt(2) == 1;
                            cs.add(k);
                        }
                    } catch (Throwable ignored) {
                        // provider unavailable
                    } finally {
                        if (c != null) {
                            c.close();
                        }
                    }
                }
                if (has(Manifest.permission.READ_CALL_LOG)) {
                    Cursor c = null;
                    try {
                        c = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                                new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE},
                                null, null, CallLog.Calls.DATE + " DESC LIMIT 150");
                        while (c != null && c.moveToNext()) {
                            Call k = new Call();
                            k.number = c.getString(0) == null ? "" : c.getString(0);
                            k.name = c.getString(1);
                            k.type = c.getInt(2);
                            k.date = c.getLong(3);
                            ls.add(k);
                        }
                    } catch (Throwable ignored) {
                        // provider unavailable
                    } finally {
                        if (c != null) {
                            c.close();
                        }
                    }
                }
                h.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        contacts = cs;
                        calls = ls;
                        renderFavourites();
                        renderRecents();
                        renderContacts();
                    }
                });
            }
        }).start();
    }

    private List<String[]> numbers(long contactId) {
        List<String[]> out = new ArrayList<String[]>();
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.TYPE,
                            ContactsContract.CommonDataKinds.Phone.LABEL},
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[]{String.valueOf(contactId)}, null);
            while (c != null && c.moveToNext()) {
                CharSequence label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(getResources(), c.getInt(1), c.getString(2));
                out.add(new String[]{c.getString(0), String.valueOf(label)});
            }
        } catch (Throwable ignored) {
            // no permission
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return out;
    }

    private String lookupName(String number) {
        if (number.length() < 3 || !has(Manifest.permission.READ_CONTACTS)) {
            return "";
        }
        Cursor c = null;
        try {
            Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
            c = getContentResolver().query(u, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst() && c.getString(0) != null) {
                return c.getString(0);
            }
        } catch (Throwable ignored) {
            // lookup failed
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return "";
    }

    // ------------------------------------------------------------------ actions

    private void call(String number) {
        if (number == null || number.length() == 0) {
            return;
        }
        Uri u = Uri.fromParts("tel", number, null);
        try {
            if (has(Manifest.permission.CALL_PHONE)) {
                startActivity(new Intent(Intent.ACTION_CALL, u));
                return;
            }
        } catch (Throwable ignored) {
            // fall back to the dialer below
        }
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, u));
        } catch (Throwable t) {
            Ui.toast(this, "No dialer available");
        }
    }

    private void message(String number) {
        try {
            startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))));
        } catch (Throwable t) {
            Ui.toast(this, "No messaging app found");
        }
    }

    private void callContact(Contact c) {
        List<String[]> n = numbers(c.id);
        if (n.isEmpty()) {
            Ui.toast(this, "No number saved");
        } else {
            call(n.get(0)[0]);
        }
    }

    // ------------------------------------------------------------------ shell

    private void buildTabBar() {
        tabBar = new LinearLayout(this);
        tabBar.setPadding(0, Cfg.dp(this, 4), 0, MsgUi.botInset(this));
        int[] kinds = {MsgIcon.STAR, MsgIcon.CLOCK, MsgIcon.PERSON, MsgIcon.KEYPAD};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            tabIcons[i] = new MsgIcon(this, kinds[i], Ui.SUB);
            t.addView(tabIcons[i], new LinearLayout.LayoutParams(Cfg.dp(this, 26), Cfg.dp(this, 26)));
            tabLabels[i] = Ui.text(this, TITLES[i], 10, Ui.SUB);
            tabLabels[i].setGravity(Gravity.CENTER);
            t.addView(tabLabels[i]);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    show(idx);
                }
            });
            tabBar.addView(t, new LinearLayout.LayoutParams(0, MsgUi.MATCH, 1f));
        }
        root.addView(tabBar, new FrameLayout.LayoutParams(MsgUi.MATCH, tabH, Gravity.BOTTOM));
    }

    private void show(int t) {
        tab = t;
        View[] v = {favSv, recSv, conPage, keyPage};
        for (int i = 0; i < 4; i++) {
            v[i].setVisibility(i == t ? View.VISIBLE : View.GONE);
            tabIcons[i].set(i == t ? Ui.BLUE : Ui.SUB, i == t);
            tabLabels[i].setTextColor(i == t ? Ui.BLUE : Ui.SUB);
        }
        barTitle.setText(TITLES[t]);
        barTitle.setAlpha(0f);
        pbv.setStrips(t == 3 ? 0 : barH, tabH);
        if (t == 3) {
            refreshDial();
        } else {
            hideKeyboard();
        }
    }

    private void hideKeyboard() {
        try {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            im.hideSoftInputFromWindow(root.getWindowToken(), 0);
        } catch (Throwable ignored) {
            // no keyboard
        }
    }

    private ScrollView scroller(final int index) {
        final ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.setPadding(0, barH, 0, tabH + Cfg.dp(this, 16));
        sv.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
            @Override public void onScrollChanged() {
                if (tab == index) {
                    float a = (sv.getScrollY() - Cfg.dp(LumenPhoneActivity.this, 34)) / (float) Cfg.dp(LumenPhoneActivity.this, 16);
                    barTitle.setAlpha(Math.max(0f, Math.min(1f, a)));
                }
            }
        });
        return sv;
    }

    private LinearLayout column(ScrollView sv, String title) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, title, 34, Ui.FG);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 2), Cfg.dp(this, 20), Cfg.dp(this, 8));
        col.addView(t);
        sv.addView(col, new ViewGroup.LayoutParams(MsgUi.MATCH, MsgUi.WRAP));
        return col;
    }

    private View listRow(String title, String sub, int titleColor, String right, View.OnClickListener l, View.OnClickListener info) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 9), Cfg.dp(this, 10), Cfg.dp(this, 9));
        r.setBackground(Ui.pressed(0x00000000, Ui.PRESS));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, title, 17, titleColor);
        t.setSingleLine(true);
        col.addView(t);
        if (sub != null && sub.length() > 0) {
            col.addView(Ui.text(this, sub, 13, Ui.SUB));
        }
        r.addView(col, new LinearLayout.LayoutParams(0, MsgUi.WRAP, 1f));
        if (right != null) {
            r.addView(Ui.text(this, right, 14, Ui.SUB));
        }
        if (info != null) {
            MsgIcon i = new MsgIcon(this, MsgIcon.INFO, Ui.BLUE);
            i.setOnClickListener(info);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Cfg.dp(this, 40), Cfg.dp(this, 40));
            r.addView(i, ip);
        } else {
            r.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 9), Cfg.dp(this, 20), Cfg.dp(this, 9));
        }
        r.setOnClickListener(l);
        return r;
    }

    private View hint(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 15, l == null ? Ui.SUB : Ui.BLUE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Cfg.dp(this, 24), Cfg.dp(this, 40), Cfg.dp(this, 24), Cfg.dp(this, 24));
        if (l != null) {
            t.setOnClickListener(l);
        }
        return t;
    }

    private View.OnClickListener grant() {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                ensurePerms();
            }
        };
    }

    // ------------------------------------------------------------------ favourites

    private void buildFavourites() {
        favSv = scroller(0);
        favCol = column(favSv, "Favourites");
        pages.addView(favSv, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));
    }

    private void renderFavourites() {
        while (favCol.getChildCount() > 1) {
            favCol.removeViewAt(1);
        }
        if (!has(Manifest.permission.READ_CONTACTS)) {
            favCol.addView(hint("Allow Contacts access to see your favourites", grant()));
            return;
        }
        int n = 0;
        for (final Contact c : contacts) {
            if (!c.starred) {
                continue;
            }
            n++;
            favCol.addView(listRow(c.name, "Favourite", Ui.FG, null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    callContact(c);
                }
            }, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    openDetail(c);
                }
            }));
        }
        if (n == 0) {
            favCol.addView(hint("No favourites yet. Star a contact in your Contacts app.", null));
        }
    }

    // ------------------------------------------------------------------ recents

    private void buildRecents() {
        recSv = scroller(1);
        recCol = column(recSv, "Recents");
        LinearLayout seg = new LinearLayout(this);
        seg.setPadding(Cfg.dp(this, 20), 0, Cfg.dp(this, 20), Cfg.dp(this, 8));
        final TextView all = segment("All", true);
        final TextView missed = segment("Missed", false);
        View.OnClickListener l = new View.OnClickListener() {
            @Override public void onClick(View v) {
                missedOnly = v == missed;
                styleSeg(all, !missedOnly);
                styleSeg(missed, missedOnly);
                renderRecents();
            }
        };
        all.setOnClickListener(l);
        missed.setOnClickListener(l);
        seg.addView(all);
        seg.addView(missed);
        recCol.addView(seg);
        recRows = new LinearLayout(this);
        recRows.setOrientation(LinearLayout.VERTICAL);
        recCol.addView(recRows);
        pages.addView(recSv, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));
    }

    private TextView segment(String s, boolean on) {
        TextView t = Ui.text(this, s, 14, Ui.FG);
        t.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 6), Cfg.dp(this, 16), Cfg.dp(this, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MsgUi.WRAP, MsgUi.WRAP);
        lp.rightMargin = Cfg.dp(this, 8);
        t.setLayoutParams(lp);
        styleSeg(t, on);
        return t;
    }

    private void styleSeg(TextView t, boolean on) {
        t.setBackground(Ui.rounded(on ? (Ui.light ? 0x26000000 : 0x40FFFFFF) : 0x00000000, Cfg.dp(this, 16)));
        t.setTextColor(on ? Ui.FG : Ui.SUB);
    }

    private void renderRecents() {
        recRows.removeAllViews();
        if (!has(Manifest.permission.READ_CALL_LOG)) {
            recRows.addView(hint("Allow Phone access to see your recent calls", grant()));
            return;
        }
        int n = 0;
        for (final Call c : calls) {
            if (missedOnly && c.type != 3) {
                continue;
            }
            n++;
            String title = c.name != null && c.name.length() > 0 ? c.name : (c.number.length() > 0 ? c.number : "Unknown");
            String sub = c.type == 3 ? "Missed" : c.type == 2 ? "Outgoing" : c.type == 1 ? "Incoming" : "Declined";
            recRows.addView(listRow(title, sub, c.type == 3 ? 0xFFFF453A : Ui.FG, MsgUi.stamp(c.date), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    call(c.number);
                }
            }, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    callSheet(c.number);
                }
            }));
        }
        if (n == 0) {
            recRows.addView(hint(missedOnly ? "No missed calls" : "No recent calls", null));
        }
    }

    private void callSheet(final String number) {
        if (number == null || number.length() == 0) {
            return;
        }
        new IosDialog.Builder(this).setTitle(number).setItems(new CharSequence[]{"Call", "Send message"},
                new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            call(number);
                        } else {
                            message(number);
                        }
                    }
                }).show();
    }

    // ------------------------------------------------------------------ contacts

    private void buildContacts() {
        conPage = new FrameLayout(this);
        conSv = scroller(2);
        conCol = column(conSv, "Contacts");
        EditText search = MsgUi.field(this, "Search", "", false);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                query = e.toString().trim().toLowerCase(Locale.getDefault());
                renderContacts();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(MsgUi.MATCH, MsgUi.WRAP);
        sp.setMargins(Cfg.dp(this, 16), 0, Cfg.dp(this, 16), Cfg.dp(this, 6));
        conCol.addView(search, sp);
        conRows = new LinearLayout(this);
        conRows.setOrientation(LinearLayout.VERTICAL);
        conCol.addView(conRows);
        conPage.addView(conSv, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));

        indexCol = new LinearLayout(this);
        indexCol.setOrientation(LinearLayout.VERTICAL);
        indexCol.setGravity(Gravity.CENTER);
        indexCol.setPadding(Cfg.dp(this, 4), 0, Cfg.dp(this, 3), 0);
        indexCol.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                int n = indexCol.getChildCount();
                if (n == 0) {
                    return true;
                }
                int i = (int) (e.getY() / Math.max(1, indexCol.getHeight()) * n);
                i = Math.max(0, Math.min(n - 1, i));
                String letter = String.valueOf(((TextView) indexCol.getChildAt(i)).getText());
                View header = sectionViews.get(letter);
                if (header != null) {
                    int y = 0;
                    View x = header;
                    while (x != null && x != conCol && x.getParent() instanceof View) {
                        y += x.getTop();
                        x = (View) x.getParent();
                    }
                    conSv.scrollTo(0, y);
                }
                return true;
            }
        });
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(Cfg.dp(this, 20), MsgUi.MATCH, Gravity.RIGHT);
        ip.topMargin = barH + Cfg.dp(this, 60);
        ip.bottomMargin = tabH + Cfg.dp(this, 8);
        conPage.addView(indexCol, ip);
        pages.addView(conPage, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));
    }

    private void renderContacts() {
        conRows.removeAllViews();
        indexCol.removeAllViews();
        sectionViews.clear();
        if (!has(Manifest.permission.READ_CONTACTS)) {
            conRows.addView(hint("Allow Contacts access to see your contacts", grant()));
            return;
        }
        String cur = "";
        int n = 0;
        for (final Contact c : contacts) {
            if (query.length() > 0 && !c.name.toLowerCase(Locale.getDefault()).contains(query)) {
                continue;
            }
            n++;
            String letter = c.name.length() == 0 ? "#" : c.name.substring(0, 1).toUpperCase(Locale.getDefault());
            if (!Character.isLetter(letter.charAt(0))) {
                letter = "#";
            }
            if (!letter.equals(cur)) {
                cur = letter;
                TextView hd = Ui.text(this, letter, 14, Ui.SUB);
                hd.setTypeface(null, Typeface.BOLD);
                hd.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 10), 0, Cfg.dp(this, 2));
                conRows.addView(hd);
                sectionViews.put(letter, hd);
                TextView ix = Ui.text(this, letter, 10, Ui.BLUE);
                ix.setGravity(Gravity.CENTER);
                indexCol.addView(ix, new LinearLayout.LayoutParams(MsgUi.MATCH, 0, 1f));
            }
            conRows.addView(listRow(c.name, null, Ui.FG, null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    openDetail(c);
                }
            }, null));
        }
        if (n == 0) {
            conRows.addView(hint("No contacts found", null));
        }
    }

    private void openDetail(final Contact c) {
        if (detail != null) {
            return;
        }
        final List<String[]> nums = numbers(c.id);
        detail = new FrameLayout(this);
        detail.setBackgroundColor(Ui.BG);
        detail.setClickable(true);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(0, barH + Cfg.dp(this, 8), 0, Cfg.dp(this, 40));
        AvatarView av = new AvatarView(this);
        av.setName(c.name);
        col.addView(av, new LinearLayout.LayoutParams(Cfg.dp(this, 96), Cfg.dp(this, 96)));
        TextView nm = Ui.text(this, c.name, 26, Ui.FG);
        nm.setTypeface(null, Typeface.BOLD);
        nm.setGravity(Gravity.CENTER);
        nm.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 12), Cfg.dp(this, 20), Cfg.dp(this, 14));
        col.addView(nm);

        LinearLayout actions = new LinearLayout(this);
        final String first = nums.isEmpty() ? null : nums.get(0)[0];
        actions.addView(actionTile(MsgIcon.CHAT, "message", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (first != null) {
                    message(first);
                }
            }
        }));
        actions.addView(actionTile(MsgIcon.CALL, "call", new View.OnClickListener() {
            @Override public void onClick(View v) {
                call(first);
            }
        }));
        col.addView(actions);

        LinearLayout g = Ui.group(this);
        for (final String[] n : nums) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 11), Cfg.dp(this, 16), Cfg.dp(this, 11));
            r.setBackground(Ui.pressed(0x00000000, Ui.PRESS));
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.addView(Ui.text(this, n[1], 12, Ui.SUB));
            t.addView(Ui.text(this, n[0], 17, Ui.BLUE));
            r.addView(t, new LinearLayout.LayoutParams(0, MsgUi.WRAP, 1f));
            r.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    call(n[0]);
                }
            });
            Ui.addTo(g, r);
        }
        LinearLayout.LayoutParams gl = (LinearLayout.LayoutParams) g.getLayoutParams();
        gl.topMargin = Cfg.dp(this, 20);
        col.addView(g);
        sv.addView(col, new ViewGroup.LayoutParams(MsgUi.MATCH, MsgUi.WRAP));
        detail.addView(sv, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));

        LinearLayout back = new LinearLayout(this);
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setPadding(Cfg.dp(this, 8), MsgUi.topInset(this), Cfg.dp(this, 16), 0);
        back.addView(new MsgIcon(this, MsgIcon.CHEV_BACK, Ui.BLUE), new LinearLayout.LayoutParams(Cfg.dp(this, 26), Cfg.dp(this, 26)));
        back.addView(Ui.text(this, "Back", 17, Ui.BLUE));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeDetail();
            }
        });
        detail.addView(back, new FrameLayout.LayoutParams(MsgUi.WRAP, barH, Gravity.TOP | Gravity.LEFT));
        root.addView(detail, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));
    }

    private View actionTile(int icon, String label, View.OnClickListener l) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 14)));
        c.setPadding(Cfg.dp(this, 22), Cfg.dp(this, 10), Cfg.dp(this, 22), Cfg.dp(this, 8));
        c.addView(new MsgIcon(this, icon, Ui.BLUE), new LinearLayout.LayoutParams(Cfg.dp(this, 26), Cfg.dp(this, 26)));
        TextView t = Ui.text(this, label, 11, Ui.BLUE);
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MsgUi.WRAP, MsgUi.WRAP);
        lp.setMargins(Cfg.dp(this, 6), 0, Cfg.dp(this, 6), 0);
        c.setLayoutParams(lp);
        c.setOnClickListener(l);
        return c;
    }

    private void closeDetail() {
        if (detail != null) {
            root.removeView(detail);
            detail = null;
        }
    }

    // ------------------------------------------------------------------ keypad

    private void buildKeypad() {
        keyPage = new LinearLayout(this);
        keyPage.setOrientation(LinearLayout.VERTICAL);
        keyPage.setGravity(Gravity.CENTER_HORIZONTAL);
        keyPage.setPadding(0, barH, 0, tabH);

        int sw = Insets.screen(this).x;
        int sh = Insets.screen(this).y;
        int gap = Cfg.dp(this, 12);
        int avail = sh - barH - tabH - Cfg.dp(this, 190) - MsgUi.botInset(this);
        int key = Math.min(Cfg.dp(this, 76), Math.min((avail - 3 * gap) / 4, (sw - Cfg.dp(this, 48) - 2 * gap) / 3));
        key = Math.max(key, Cfg.dp(this, 48));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER);
        numberView = Ui.text(this, "", 34, Ui.FG);
        numberView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        numberView.setGravity(Gravity.CENTER);
        numberView.setSingleLine(true);
        numberView.setPadding(Cfg.dp(this, 56), 0, Cfg.dp(this, 56), 0);
        top.addView(numberView);
        nameView = Ui.text(this, "", 14, Ui.SUB);
        nameView.setGravity(Gravity.CENTER);
        top.addView(nameView);
        keyPage.addView(top, new LinearLayout.LayoutParams(MsgUi.MATCH, 0, 1f));

        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                String[] k = KEYS[r * 3 + c];
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(key, key);
                lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
                row.addView(keyView(k[0], k[1]), lp);
            }
            keyPage.addView(row);
        }

        FrameLayout bottom = new FrameLayout(this);
        FrameLayout callBtn = new FrameLayout(this);
        callBtn.setBackground(Ui.rounded(0xFF34C759, key));
        callBtn.addView(new MsgIcon(this, MsgIcon.CALL, 0xFFFFFFFF), new FrameLayout.LayoutParams(Cfg.dp(this, 30), Cfg.dp(this, 30), Gravity.CENTER));
        callBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                call(dial.toString());
            }
        });
        bottom.addView(callBtn, new FrameLayout.LayoutParams(key, key, Gravity.CENTER));
        deleteBtn = new MsgIcon(this, MsgIcon.DELETE, Ui.SUB);
        deleteBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dial.length() > 0) {
                    dial.setLength(dial.length() - 1);
                    refreshDial();
                }
            }
        });
        deleteBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                dial.setLength(0);
                refreshDial();
                return true;
            }
        });
        FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(Cfg.dp(this, 44), Cfg.dp(this, 44), Gravity.CENTER);
        dp.leftMargin = key + gap * 3 + Cfg.dp(this, 40);
        bottom.addView(deleteBtn, dp);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(MsgUi.MATCH, key + gap);
        keyPage.addView(bottom, bp);
        pages.addView(keyPage, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));
    }

    private View keyView(final String digit, String letters) {
        LinearLayout k = new LinearLayout(this);
        k.setOrientation(LinearLayout.VERTICAL);
        k.setGravity(Gravity.CENTER);
        k.setBackground(Ui.rounded(Ui.light ? 0x14000000 : 0x38FFFFFF, Cfg.dp(this, 60)));
        TextView d = Ui.text(this, digit, digit.equals("*") ? 36 : 30, Ui.FG);
        d.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        d.setGravity(Gravity.CENTER);
        d.setIncludeFontPadding(false);
        k.addView(d);
        if (letters.length() > 0) {
            TextView l = Ui.text(this, letters, 9, Ui.FG);
            l.setTypeface(null, Typeface.BOLD);
            l.setGravity(Gravity.CENTER);
            l.setIncludeFontPadding(false);
            k.addView(l);
        }
        k.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    v.setAlpha(0.55f);
                    beep(digit);
                } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    v.setAlpha(1f);
                }
                return false;
            }
        });
        k.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dial.length() < 30) {
                    dial.append(digit);
                    refreshDial();
                }
            }
        });
        if (digit.equals("0")) {
            k.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    if (dial.length() > 0 && dial.charAt(dial.length() - 1) == '0') {
                        dial.setLength(dial.length() - 1);
                    }
                    dial.append('+');
                    refreshDial();
                    return true;
                }
            });
        }
        return k;
    }

    private void beep(String digit) {
        if (tone == null) {
            return;
        }
        try {
            char c = digit.charAt(0);
            int t = c == '*' ? ToneGenerator.TONE_DTMF_S : c == '#' ? ToneGenerator.TONE_DTMF_P : ToneGenerator.TONE_DTMF_0 + (c - '0');
            tone.startTone(t, 90);
        } catch (Throwable ignored) {
            // silent
        }
    }

    private void refreshDial() {
        String s = dial.toString();
        numberView.setText(s);
        numberView.setTextSize(s.length() > 14 ? 22 : s.length() > 10 ? 28 : 34);
        deleteBtn.setVisibility(s.length() == 0 ? View.INVISIBLE : View.VISIBLE);
        nameView.setText(lookupName(s));
    }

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
 main
}
