package com.lumen.launcher;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.DialogInterface;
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

/** Full contact page: big avatar, quick actions, every number and email, call history and contact management. */
public class ContactViewerActivity extends Activity {
    private LinearLayout body;
    private String number = "";
    private String name = "";
    private long contactId = -1;
    private String lookupKey;
    private boolean starred;
    private final List<String> numbers = new ArrayList<String>();
    private final List<String> emails = new ArrayList<String>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        String n = getIntent().getStringExtra("number");
        number = n == null ? "" : n;
        String nm = getIntent().getStringExtra("name");
        name = nm == null ? "" : nm;
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Cfg.dp(this, 16), Insets.statusBar(this) + Cfg.dp(this, 12), Cfg.dp(this, 16), Cfg.dp(this, 40));
        sv.addView(body);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resolve();
        render();
    }

    private void resolve() {
        numbers.clear();
        emails.clear();
        contactId = -1;
        lookupKey = null;
        starred = false;
        if (number.length() == 0) {
            return;
        }
        Cursor c = null;
        try {
            Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
            c = getContentResolver().query(u, new String[]{ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.LOOKUP_KEY,
                    ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.STARRED}, null, null, null);
            if (c != null && c.moveToFirst()) {
                contactId = c.getLong(0);
                lookupKey = c.getString(1);
                if (c.getString(2) != null) {
                    name = c.getString(2);
                }
                starred = c.getInt(3) == 1;
            }
        } catch (Throwable ignored) {
            // no permission or no match
        } finally {
            if (c != null) {
                c.close();
            }
        }
        if (contactId < 0) {
            numbers.add(number);
            return;
        }
        Cursor p = null;
        try {
            p = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=" + contactId, null, null);
            while (p != null && p.moveToNext()) {
                String v = p.getString(0);
                if (v != null && !numbers.contains(v)) {
                    numbers.add(v);
                }
            }
        } catch (Throwable ignored) {
            // skip
        } finally {
            if (p != null) {
                p.close();
            }
        }
        Cursor e = null;
        try {
            e = getContentResolver().query(ContactsContract.CommonDataKinds.Email.CONTENT_URI, new String[]{ContactsContract.CommonDataKinds.Email.ADDRESS},
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID + "=" + contactId, null, null);
            while (e != null && e.moveToNext()) {
                String v = e.getString(0);
                if (v != null && !emails.contains(v)) {
                    emails.add(v);
                }
            }
        } catch (Throwable ignored) {
            // skip
        } finally {
            if (e != null) {
                e.close();
            }
        }
        if (numbers.isEmpty()) {
            numbers.add(number);
        }
    }

    private Uri contactUri() {
        return ContactsContract.Contacts.getLookupUri(contactId, lookupKey);
    }

    private TextView action(String label, int color, View.OnClickListener l) {
        TextView t = Ui.text(this, label, 13, color);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 14)));
        t.setPadding(0, Cfg.dp(this, 14), 0, Cfg.dp(this, 14));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Cfg.dp(this, 4), 0, Cfg.dp(this, 4), 0);
        t.setLayoutParams(lp);
        return t;
    }

    private void render() {
        body.removeAllViews();
        TextView back = Ui.text(this, "‹ Back", 17, Ui.BLUE);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finish();
            }
        });
        body.addView(back);
        AvatarView av = new AvatarView(this);
        String shown = name.length() > 0 ? name : number;
        av.setName(shown);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(Cfg.dp(this, 96), Cfg.dp(this, 96));
        al.gravity = Gravity.CENTER_HORIZONTAL;
        al.topMargin = Cfg.dp(this, 8);
        body.addView(av, al);
        TextView nm = Ui.text(this, shown.length() == 0 ? "Unknown" : shown, 28, Ui.FG);
        nm.setGravity(Gravity.CENTER);
        nm.setPadding(0, Cfg.dp(this, 12), 0, Cfg.dp(this, 16));
        body.addView(nm);

        LinearLayout acts = new LinearLayout(this);
        acts.addView(action("Call", 0xFF34C759, new View.OnClickListener() {
            @Override public void onClick(View v) {
                callNumber(numbers.isEmpty() ? number : numbers.get(0));
            }
        }));
        acts.addView(action("Message", Ui.BLUE, new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(ContactViewerActivity.this, MessageThreadActivity.class).putExtra("address", numbers.isEmpty() ? number : numbers.get(0)));
            }
        }));
        if (contactId >= 0) {
            acts.addView(action(starred ? "Unfavorite" : "Favorite", 0xFFFF9F0A, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    toggleStar();
                }
            }));
            acts.addView(action("Edit", Ui.BLUE, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        startActivity(new Intent(Intent.ACTION_EDIT, contactUri()));
                    } catch (Throwable t) {
                        Ui.toast(ContactViewerActivity.this, "No contact editor found");
                    }
                }
            }));
        } else {
            acts.addView(action("Add contact", Ui.BLUE, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent in = new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI);
                    in.putExtra(ContactsContract.Intents.Insert.PHONE, number);
                    startActivity(in);
                }
            }));
        }
        body.addView(acts);

        body.addView(Ui.header(this, "PHONE"));
        LinearLayout g = Ui.group(this);
        for (final String n : numbers) {
            Ui.addTo(g, Ui.row(this, n, "Tap to call, hold to copy", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    callNumber(n);
                }
            }));
        }
        body.addView(g);
        if (!emails.isEmpty()) {
            body.addView(Ui.header(this, "EMAIL"));
            LinearLayout ge = Ui.group(this);
            for (final String em : emails) {
                Ui.addTo(ge, Ui.row(this, em, null, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + em)));
                    }
                }));
            }
            body.addView(ge);
        }

        body.addView(Ui.header(this, "RECENT CALLS"));
        LinearLayout gh = Ui.group(this);
        addHistory(gh);
        body.addView(gh);

        body.addView(Ui.header(this, "MORE"));
        LinearLayout gm = Ui.group(this);
        if (contactId >= 0) {
            Ui.addTo(gm, Ui.row(this, "Share contact", "Send as a vCard file", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent s = new Intent(Intent.ACTION_SEND).setType(ContactsContract.Contacts.CONTENT_VCARD_TYPE);
                    s.putExtra(Intent.EXTRA_STREAM, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, lookupKey));
                    startActivity(Intent.createChooser(s, "Share contact"));
                }
            }));
        }
        final boolean blocked = MsgStore.isBlocked(this, number);
        Ui.addTo(gm, Ui.row(this, blocked ? "Unblock this number" : "Block this number", "Blocks calls and texts from it", new View.OnClickListener() {
            @Override public void onClick(View v) {
                MsgPrefs.toggle(ContactViewerActivity.this, MsgPrefs.BLOCKED, MsgStore.norm(number));
                render();
            }
        }));
        if (contactId >= 0) {
            Ui.addTo(gm, Ui.row(this, "Delete contact", null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new IosDialog.Builder(ContactViewerActivity.this).setTitle("Delete " + name + "?")
                            .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    try {
                                        getContentResolver().delete(contactUri(), null, null);
                                        MsgContacts.clear();
                                        finish();
                                    } catch (Throwable t) {
                                        Ui.toast(ContactViewerActivity.this, "Could not delete");
                                    }
                                }
                            }).setNegativeButton("Cancel", null).show();
                }
            }));
        }
        body.addView(gm);
    }

    private void callNumber(String n) {
        Cfg.putStr(this, "phone_last_dialed", n);
        try {
            startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(n))));
        } catch (Throwable t) {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n))));
        }
    }

    private void toggleStar() {
        try {
            ContentValues cv = new ContentValues();
            cv.put(ContactsContract.Contacts.STARRED, starred ? 0 : 1);
            ContentResolver r = getContentResolver();
            r.update(contactUri(), cv, null, null);
            starred = !starred;
        } catch (Throwable t) {
            Ui.toast(this, "Could not change favorite");
        }
        render();
    }

    private void addHistory(LinearLayout g) {
        Cursor c = null;
        int shown = 0;
        try {
            StringBuilder sel = new StringBuilder();
            List<String> args = new ArrayList<String>();
            for (String n : numbers) {
                if (sel.length() > 0) {
                    sel.append(" OR ");
                }
                sel.append(CallLog.Calls.NUMBER).append("=?");
                args.add(n);
            }
            if (args.isEmpty()) {
                args.add(number);
                sel.append(CallLog.Calls.NUMBER).append("=?");
            }
            c = getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                    sel.toString(), args.toArray(new String[0]), CallLog.Calls.DATE + " DESC LIMIT 20");
            DateFormat df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
            while (c != null && c.moveToNext()) {
                int type = c.getInt(0);
                String kind = type == CallLog.Calls.MISSED_TYPE ? "Missed call" : type == CallLog.Calls.OUTGOING_TYPE ? "Outgoing call" : "Incoming call";
                long secs = c.getLong(2);
                String dur = type == CallLog.Calls.MISSED_TYPE ? "" : "  •  " + (secs / 60) + "m " + (secs % 60) + "s";
                Ui.addTo(g, Ui.row(this, kind, df.format(new Date(c.getLong(1))) + dur, null));
                shown++;
            }
        } catch (Throwable ignored) {
            // no permission
        } finally {
            if (c != null) {
                c.close();
            }
        }
        if (shown == 0) {
            Ui.addTo(g, Ui.row(this, "No calls yet", null, null));
        }
    }
}
