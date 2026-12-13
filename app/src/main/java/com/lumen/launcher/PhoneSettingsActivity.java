package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.ContactsContract;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Settings for Lumen Phone. Keys are the "phone_*" entries read by the Phone screens. */
public class PhoneSettingsActivity extends Activity {
    private LinearLayout body;
    private static final String[] TABS = {"Favorites", "Recents", "Contacts", "Keypad"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Phone");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private LinearLayout sw(String t, String sub, final String key, boolean def) {
        return Ui.switchRow(this, t, sub, Cfg.bool(this, key, def), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                Cfg.putBool(PhoneSettingsActivity.this, key, on);
            }
        });
    }

    private void render() {
        body.removeAllViews();
        body.addView(Ui.header(this, "CALLS"));
        LinearLayout g1 = Ui.group(this);
        Ui.addTo(g1, sw("Lumen call screen", "Shows Lumen's own incoming and in-call screen over the system one. Needs 'display over other apps' permission on newer Android", "phone_overlay", true));
        Ui.addTo(g1, sw("Confirm before calling", "Asks first when you tap a number", "phone_confirm", false));
        Ui.addTo(g1, sw("Block calls from blocked numbers", "Uses the same list as Messages", "phone_block", true));
        body.addView(g1);

        body.addView(Ui.header(this, "KEYPAD"));
        LinearLayout g2 = Ui.group(this);
        Ui.addTo(g2, sw("Smart search (T9)", "Finds contacts while you type digits", "phone_t9", true));
        Ui.addTo(g2, sw("Keypad tones", "Plays a tone for each key", "phone_sound", true));
        Ui.addTo(g2, sw("Vibrate on key press", null, "phone_haptic", true));
        Ui.addTo(g2, Ui.row(this, "Speed dial", "Hold keys 2 to 9 on the keypad to call", new View.OnClickListener() {
            @Override public void onClick(View v) {
                speedDial();
            }
        }));
        body.addView(g2);

        body.addView(Ui.header(this, "CONTACTS"));
        LinearLayout g3 = Ui.group(this);
        Ui.addTo(g3, Ui.row(this, "Opening tab", TABS[Math.max(0, Math.min(3, Cfg.sp(this).getInt("phone_tab", 3)))], new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickTab();
            }
        }));
        Ui.addTo(g3, sw("Sort by last name", null, "phone_sort_last", false));
        Ui.addTo(g3, Ui.row(this, "Blocked numbers", MsgStore.blockedList(this).size() + " blocked", new View.OnClickListener() {
            @Override public void onClick(View v) {
                blocked();
            }
        }));
        Ui.addTo(g3, Ui.row(this, "Export contacts", "Saves a .vcf file in Download", new View.OnClickListener() {
            @Override public void onClick(View v) {
                exportVcf();
            }
        }));
        Ui.addTo(g3, Ui.row(this, "Import contacts", "Opens the newest .vcf file in Download", new View.OnClickListener() {
            @Override public void onClick(View v) {
                importVcf();
            }
        }));
        body.addView(g3);
    }

    private void pickTab() {
        CharSequence[] items = new CharSequence[TABS.length];
        for (int i = 0; i < items.length; i++) {
            items[i] = TABS[i];
        }
        new IosDialog.Builder(this).setTitle("Opening tab").setSingleChoiceItems(items, Cfg.sp(this).getInt("phone_tab", 3), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                Cfg.sp(PhoneSettingsActivity.this).edit().putInt("phone_tab", w).apply();
                d.dismiss();
                render();
            }
        }).show();
    }

    private void speedDial() {
        CharSequence[] items = new CharSequence[8];
        for (int i = 0; i < 8; i++) {
            String n = Cfg.str(this, "phone_sd_" + (i + 2), "");
            items[i] = (i + 2) + "   " + (n.length() == 0 ? "Not set" : n);
        }
        new IosDialog.Builder(this).setTitle("Speed dial").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                final int key = w + 2;
                final EditText e = MsgUi.field(PhoneSettingsActivity.this, "Phone number", Cfg.str(PhoneSettingsActivity.this, "phone_sd_" + key, ""), false);
                e.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
                new IosDialog.Builder(PhoneSettingsActivity.this).setTitle("Key " + key).setView(e).setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dd, int ww) {
                        Cfg.putStr(PhoneSettingsActivity.this, "phone_sd_" + key, e.getText().toString().trim());
                    }
                }).setNegativeButton("Cancel", null).show();
            }
        }).show();
    }

    private void blocked() {
        final List<String> l = MsgStore.blockedList(this);
        if (l.isEmpty()) {
            Ui.toast(this, "No blocked numbers");
            return;
        }
        new IosDialog.Builder(this).setTitle("Tap to unblock").setItems(l.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                MsgPrefs.remove(PhoneSettingsActivity.this, MsgPrefs.BLOCKED, l.get(w));
                render();
            }
        }).show();
    }

    private void exportVcf() {
        Ui.toast(this, "Exporting...");
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                try {
                    List<String> keys = new ArrayList<String>();
                    Cursor c = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI, new String[]{ContactsContract.Contacts.LOOKUP_KEY}, null, null, null);
                    while (c != null && c.moveToNext()) {
                        if (c.getString(0) != null) {
                            keys.add(c.getString(0));
                        }
                    }
                    if (c != null) {
                        c.close();
                    }
                    StringBuilder sb = new StringBuilder();
                    for (String k : keys) {
                        if (sb.length() > 0) {
                            sb.append(':');
                        }
                        sb.append(k);
                    }
                    Uri u = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_MULTI_VCARD_URI, Uri.encode(sb.toString()));
                    InputStream in = getContentResolver().openInputStream(u);
                    File out = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Lumen_contacts.vcf");
                    OutputStream os = new FileOutputStream(out);
                    byte[] buf = new byte[16384];
                    int n;
                    while (in != null && (n = in.read(buf)) > 0) {
                        os.write(buf, 0, n);
                    }
                    os.close();
                    if (in != null) {
                        in.close();
                    }
                    msg = "Saved " + keys.size() + " contacts to Download/Lumen_contacts.vcf";
                } catch (Throwable t) {
                    msg = "Export failed: " + t.getMessage();
                }
                final String fm = msg;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        Ui.toastLong(PhoneSettingsActivity.this, fm);
                    }
                });
            }
        }).start();
    }

    private void importVcf() {
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File[] fs = dir.listFiles();
        File best = null;
        if (fs != null) {
            for (File f : fs) {
                if (f.getName().toLowerCase(java.util.Locale.US).endsWith(".vcf") && (best == null || f.lastModified() > best.lastModified())) {
                    best = f;
                }
            }
        }
        if (best == null) {
            Ui.toast(this, "No .vcf file found in Download");
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(best), "text/x-vcard"));
        } catch (Throwable t) {
            Ui.toast(this, "No app can import that file");
        }
    }
}
