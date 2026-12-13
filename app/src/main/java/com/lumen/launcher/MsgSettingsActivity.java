package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Settings for Lumen Messages. */
public class MsgSettingsActivity extends Activity {
    private LinearLayout body;
    private static final int[] DAYS = {0, 30, 90, 180, 365};
    private static final String[] DAY_NAMES = {"Never", "30 days", "90 days", "6 months", "1 year"};
    private static final int[] SIZES = {13, 14, 16, 18, 20};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        body = Ui.page(this, "Messages");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        if (getIntent().getBooleanExtra("blocked", false)) {
            getIntent().removeExtra("blocked");
            blockedDialog();
        }
    }

    private LinearLayout sw(String t, String sub, final String key, boolean def) {
        return Ui.switchRow(this, t, sub, Cfg.bool(this, key, def), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                Cfg.putBool(MsgSettingsActivity.this, key, on);
            }
        });
    }

    private void render() {
        body.removeAllViews();
        boolean def = MsgStore.isDefault(this);
        body.addView(Ui.header(this, "DEFAULT APP"));
        LinearLayout g0 = Ui.group(this);
        Ui.addTo(g0, Ui.row(this, def ? "Lumen Messages is your default SMS app" : "Not the default SMS app",
                def ? "Sending, receiving and deleting work fully" : "Tap to make it default so you can delete and send", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!MsgStore.isDefault(MsgSettingsActivity.this)) {
                            try {
                                startActivity(MsgStore.changeDefaultIntent(MsgSettingsActivity.this));
                            } catch (Throwable t) {
                                Ui.toast(MsgSettingsActivity.this, "Could not open the chooser");
                            }
                        }
                    }
                }));
        body.addView(g0);

        body.addView(Ui.header(this, "NOTIFICATIONS"));
        LinearLayout g1 = Ui.group(this);
        Ui.addTo(g1, sw("Notifications", "Banner for each new message", MsgPrefs.NOTIF, true));
        Ui.addTo(g1, sw("Show message preview", "Off hides the text on the lock screen", MsgPrefs.PREVIEW, true));
        Ui.addTo(g1, sw("Copy one-time codes", "Puts login codes on the clipboard", MsgPrefs.OTP, true));
        Ui.addTo(g1, sw("Delivery reports", "Shows when a message was delivered", MsgPrefs.DLR, false));
        body.addView(g1);

        body.addView(Ui.header(this, "CONVERSATIONS"));
        LinearLayout g2 = Ui.group(this);
        Ui.addTo(g2, sw("Group by contact", "One thread per person even with several numbers", MsgPrefs.GROUP, true));
        Ui.addTo(g2, sw("Spam and promotions filter", "Sorts bulk senders into Promos", MsgPrefs.SPAM, true));
        Ui.addTo(g2, sw("Enter key sends", "Off makes Enter start a new line", MsgPrefs.ENTER, false));
        Ui.addTo(g2, Ui.row(this, "Swipe left", MsgPrefs.ACTION_NAMES[MsgPrefs.swipeLeft(this)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickAction(MsgPrefs.SWIPE_L, "Swipe left");
            }
        }));
        Ui.addTo(g2, Ui.row(this, "Swipe right", MsgPrefs.ACTION_NAMES[MsgPrefs.swipeRight(this)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickAction(MsgPrefs.SWIPE_R, "Swipe right");
            }
        }));
        Ui.addTo(g2, Ui.row(this, "Delete old messages", DAY_NAMES[dayIndex()], new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickDays();
            }
        }));
        body.addView(g2);

        body.addView(Ui.header(this, "APPEARANCE"));
        LinearLayout g3 = Ui.group(this);
        Ui.addTo(g3, Ui.row(this, "Bubble style", MsgPrefs.BUBBLE_NAMES[clamp(MsgPrefs.bubbleStyle(this), MsgPrefs.BUBBLE_NAMES.length)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                pick("Bubble style", MsgPrefs.BUBBLE_NAMES, MsgPrefs.bubbleStyle(MsgSettingsActivity.this), MsgPrefs.BUBBLE);
            }
        }));
        Ui.addTo(g3, Ui.row(this, "Bubble colour", MsgPrefs.COLOR_NAMES[clamp(MsgPrefs.getInt(this, MsgPrefs.COLOR, 0), MsgPrefs.COLOR_NAMES.length)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                pick("Bubble colour", MsgPrefs.COLOR_NAMES, MsgPrefs.getInt(MsgSettingsActivity.this, MsgPrefs.COLOR, 0), MsgPrefs.COLOR);
            }
        }));
        Ui.addTo(g3, Ui.row(this, "Text size", MsgPrefs.textSize(this) + " sp", new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickSize();
            }
        }));
        body.addView(g3);

        body.addView(Ui.header(this, "PEOPLE AND TEXT"));
        LinearLayout g4 = Ui.group(this);
        Ui.addTo(g4, Ui.row(this, "Blocked senders", MsgStore.blockedList(this).size() + " blocked", new View.OnClickListener() {
            @Override public void onClick(View v) {
                blockedDialog();
            }
        }));
        Ui.addTo(g4, Ui.row(this, "Quick replies", "Edit your saved reply templates", new View.OnClickListener() {
            @Override public void onClick(View v) {
                templatesDialog();
            }
        }));
        body.addView(g4);

        body.addView(Ui.header(this, "BACKUP"));
        LinearLayout g5 = Ui.group(this);
        Ui.addTo(g5, Ui.row(this, "Back up messages", "Saves a file in the Download folder", new View.OnClickListener() {
            @Override public void onClick(View v) {
                backup();
            }
        }));
        Ui.addTo(g5, Ui.row(this, "Restore from backup", "Needs Lumen Messages as the default app", new View.OnClickListener() {
            @Override public void onClick(View v) {
                restore();
            }
        }));
        body.addView(g5);

        body.addView(Ui.header(this, "CLOUD ROOM"));
        LinearLayout g6 = Ui.group(this);
        MsgSettings.addRows(this, g6, new Runnable() {
            @Override public void run() {
                render();
            }
        });
        Ui.addTo(g6, Ui.row(this, "Open Cloud room", "Photos, files and text between phones", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MsgSettingsActivity.this, CloudRoomActivity.class));
            }
        }));
        body.addView(g6);
    }

    private int clamp(int v, int n) {
        return Math.max(0, Math.min(n - 1, v));
    }

    private int dayIndex() {
        int d = MsgPrefs.autoDelete(this);
        for (int i = 0; i < DAYS.length; i++) {
            if (DAYS[i] == d) {
                return i;
            }
        }
        return 0;
    }

    private void pick(String title, String[] names, int cur, final String key) {
        CharSequence[] items = new CharSequence[names.length];
        for (int i = 0; i < names.length; i++) {
            items[i] = names[i];
        }
        new IosDialog.Builder(this).setTitle(title).setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                MsgPrefs.putInt(MsgSettingsActivity.this, key, w);
                d.dismiss();
                render();
            }
        }).show();
    }

    private void pickAction(final String key, String title) {
        pick(title, MsgPrefs.ACTION_NAMES, MsgPrefs.getInt(this, key, MsgPrefs.A_DELETE), key);
    }

    private void pickDays() {
        CharSequence[] items = new CharSequence[DAY_NAMES.length];
        for (int i = 0; i < items.length; i++) {
            items[i] = DAY_NAMES[i];
        }
        new IosDialog.Builder(this).setTitle("Delete old messages").setMessage("Only works when Lumen is the default SMS app")
                .setSingleChoiceItems(items, dayIndex(), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        MsgPrefs.putInt(MsgSettingsActivity.this, MsgPrefs.AUTODEL, DAYS[w]);
                        d.dismiss();
                        render();
                    }
                }).show();
    }

    private void pickSize() {
        CharSequence[] items = new CharSequence[SIZES.length];
        int cur = 2;
        for (int i = 0; i < SIZES.length; i++) {
            items[i] = SIZES[i] + " sp";
            if (SIZES[i] == MsgPrefs.textSize(this)) {
                cur = i;
            }
        }
        new IosDialog.Builder(this).setTitle("Text size").setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                MsgPrefs.putInt(MsgSettingsActivity.this, MsgPrefs.TEXT, SIZES[w]);
                d.dismiss();
                render();
            }
        }).show();
    }

    private void blockedDialog() {
        final List<String> l = MsgStore.blockedList(this);
        if (l.isEmpty()) {
            Ui.toast(this, "No blocked senders");
            return;
        }
        CharSequence[] items = l.toArray(new CharSequence[0]);
        new IosDialog.Builder(this).setTitle("Tap to unblock").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                MsgPrefs.remove(MsgSettingsActivity.this, MsgPrefs.BLOCKED, l.get(w));
                Ui.toast(MsgSettingsActivity.this, "Unblocked");
                render();
            }
        }).show();
    }

    private void templatesDialog() {
        final EditText e = MsgUi.field(this, "One reply per line", join(MsgPrefs.templates(this)), true);
        new IosDialog.Builder(this).setTitle("Quick replies").setView(e).setPositiveButton("Save", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                List<String> out = new ArrayList<String>();
                for (String line : e.getText().toString().split("\n")) {
                    if (line.trim().length() > 0) {
                        out.add(line.trim());
                    }
                }
                MsgPrefs.putTemplates(MsgSettingsActivity.this, out);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(s);
        }
        return sb.toString();
    }

    private void backup() {
        Ui.toast(this, "Backing up...");
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                try {
                    File f = MsgBackup.export(MsgSettingsActivity.this);
                    msg = "Saved " + f.getName() + " in Download";
                } catch (Throwable t) {
                    msg = "Backup failed: " + t.getMessage();
                }
                final String fm = msg;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        Ui.toastLong(MsgSettingsActivity.this, fm);
                    }
                });
            }
        }).start();
    }

    private void restore() {
        if (!MsgStore.isDefault(this)) {
            Ui.toastLong(this, "Make Lumen Messages the default SMS app first");
            return;
        }
        final List<File> fs = MsgBackup.backups();
        if (fs.isEmpty()) {
            Ui.toast(this, "No backups in the Download folder");
            return;
        }
        CharSequence[] items = new CharSequence[fs.size()];
        for (int i = 0; i < items.length; i++) {
            items[i] = fs.get(i).getName();
        }
        new IosDialog.Builder(this).setTitle("Restore which backup?").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                final File pick = fs.get(w);
                new Thread(new Runnable() {
                    @Override public void run() {
                        String msg;
                        try {
                            int n = MsgBackup.restore(MsgSettingsActivity.this, pick);
                            msg = "Restored " + n + " messages";
                        } catch (Throwable t) {
                            msg = "Restore failed: " + t.getMessage();
                        }
                        final String fm = msg;
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                Ui.toastLong(MsgSettingsActivity.this, fm);
                            }
                        });
                    }
                }).start();
            }
        }).show();
    }
}
