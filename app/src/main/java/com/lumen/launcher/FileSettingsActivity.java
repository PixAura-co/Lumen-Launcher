package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Settings page for Lumen Files. */
public class FileSettingsActivity extends Activity {

    private static final String[] VIEWS = {"List", "Grid"};
    private static final String[] SORTS = {"Name", "Date modified", "Size", "Type"};
    private static final String[] STARTS = {"Home", "Internal storage"};
    private static final String[] DAY_LABELS = {"Never delete automatically", "After 7 days", "After 14 days",
            "After 30 days", "After 60 days", "After 90 days"};
    private static final int[] DAY_VALUES = {0, 7, 14, 30, 60, 90};

    private LinearLayout trashRow;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        LinearLayout body = Ui.page(this, "Files settings");

        body.addView(Ui.header(this, "Browsing"));
        LinearLayout g1 = Ui.group(this);
        Ui.addTo(g1, choiceRow(Glyph.GRID, 0xFF0A84FF, "Default view", FilePrefs.VIEW, VIEWS, 0));
        Ui.addTo(g1, choiceRow(Glyph.FOLDER, 0xFF3395FF, "Open Files to", FilePrefs.START, STARTS, 0));
        Ui.addTo(g1, switchRow(Glyph.EYEOFF, 0xFF8E8E93, "Show hidden files", "Names that start with a dot",
                FilePrefs.HIDDEN, false));
        Ui.addTo(g1, switchRow(Glyph.PHOTOS, 0xFFFF9F0A, "Thumbnails", "Previews for photos, videos and APK icons",
                FilePrefs.THUMBS, true));
        body.addView(g1);

        body.addView(Ui.header(this, "Sorting"));
        LinearLayout g2 = Ui.group(this);
        Ui.addTo(g2, choiceRow(Glyph.SEARCH, 0xFF5E5CE6, "Sort by", FilePrefs.SORT, SORTS, 0));
        Ui.addTo(g2, switchRow(Glyph.CHEVRON, 0xFF8E8E93, "Descending order", "Z to A, newest or largest first",
                FilePrefs.DESC, false));
        Ui.addTo(g2, switchRow(Glyph.FOLDER, 0xFF3395FF, "Folders first", "Keep folders above files",
                FilePrefs.DIRS_FIRST, true));
        body.addView(g2);

        body.addView(Ui.header(this, "Deleting"));
        LinearLayout g3 = Ui.group(this);
        Ui.addTo(g3, switchRow(Glyph.TRASH, 0xFFFF453A, "Use Trash", "Deleted items can be restored",
                FilePrefs.TRASH_ON, true));
        Ui.addTo(g3, retentionRow());
        Ui.addTo(g3, switchRow(Glyph.INFO, 0xFFFF9F0A, "Ask before deleting", "Show a confirmation first",
                FilePrefs.CONFIRM, true));
        trashRow = Ui.row(this, Glyph.TRASH, 0xFF8E8E93, "Empty Trash now", "Calculating...", new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(FileSettingsActivity.this).setTitle("Empty Trash?")
                        .setMessage("Everything in Trash is deleted for good.")
                        .setPositiveButton("Empty", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                new Thread(new Runnable() {
                                    @Override public void run() {
                                        FileTrash.empty(getApplicationContext());
                                        runOnUiThread(new Runnable() {
                                            @Override public void run() {
                                                Ui.toast(FileSettingsActivity.this, "Trash emptied");
                                                refreshTrashSize();
                                            }
                                        });
                                    }
                                }).start();
                            }
                        }).setNegativeButton("Cancel", null).show();
            }
        });
        Ui.addTo(g3, trashRow);
        body.addView(g3);

        body.addView(Ui.header(this, "Wi-Fi transfer"));
        LinearLayout g4 = Ui.group(this);
        Ui.addTo(g4, switchRow(Glyph.LOCK, 0xFFFF9F0A, "Require PIN", "Ask for a PIN in the browser",
                FilePrefs.TX_PIN_ON, false));
        Ui.addTo(g4, switchRow(Glyph.DOWNLOAD, 0xFF30D158, "Allow uploads", "Let the other phone send files here",
                FilePrefs.TX_UPLOAD, true));
        Ui.addTo(g4, Ui.row(this, Glyph.WIFI, 0xFF0A84FF, "Open Wi-Fi transfer", "Start sharing now", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new android.content.Intent(FileSettingsActivity.this, FileTransferActivity.class));
            }
        }));
        body.addView(g4);

        body.addView(Ui.header(this, "Reset"));
        LinearLayout g5 = Ui.group(this);
        Ui.addTo(g5, Ui.row(this, Glyph.POWER, 0xFF8E8E93, "Reset Files settings", "Restore every option above", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String[] keys = {FilePrefs.VIEW, FilePrefs.SORT, FilePrefs.DESC, FilePrefs.DIRS_FIRST, FilePrefs.HIDDEN,
                        FilePrefs.THUMBS, FilePrefs.TRASH_ON, FilePrefs.TRASH_DAYS, FilePrefs.CONFIRM, FilePrefs.START,
                        FilePrefs.TX_PIN_ON, FilePrefs.TX_UPLOAD, FilePrefs.TX_PORT};
                android.content.SharedPreferences.Editor ed = Cfg.sp(FileSettingsActivity.this).edit();
                for (String k : keys) {
                    ed.remove(k);
                }
                ed.apply();
                Ui.toast(FileSettingsActivity.this, "Files settings reset");
                recreate();
            }
        }));
        body.addView(g5);

        TextView foot = Ui.text(this, "Lumen Files keeps deleted items in a hidden .LumenTrash folder on internal storage.", 12, Ui.SUB);
        foot.setPadding(Cfg.dp(this, 32), Cfg.dp(this, 10), Cfg.dp(this, 24), 0);
        body.addView(foot);
        refreshTrashSize();
    }

    private void refreshTrashSize() {
        new Thread(new Runnable() {
            @Override public void run() {
                final int count = FileTrash.list(getApplicationContext()).size();
                final long size = FileTrash.totalSize(getApplicationContext());
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        setSub(trashRow, count + (count == 1 ? " item, " : " items, ") + FileTypes.human(size));
                    }
                });
            }
        }).start();
    }

    private static void setSub(LinearLayout row, String text) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View ch = row.getChildAt(i);
            if (ch instanceof LinearLayout) {
                LinearLayout col = (LinearLayout) ch;
                if (col.getChildCount() > 1 && col.getChildAt(1) instanceof TextView) {
                    ((TextView) col.getChildAt(1)).setText(text);
                }
                return;
            }
        }
    }

    private LinearLayout switchRow(int glyph, int color, String title, String sub, final String key, boolean def) {
        return Ui.switchRow(this, glyph, color, title, sub, Cfg.bool(this, key, def),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                        Cfg.putBool(FileSettingsActivity.this, key, on);
                    }
                });
    }

    private LinearLayout choiceRow(int glyph, int color, final String title, final String key, final String[] options,
                                   final int def) {
        int cur = FilePrefs.getInt(this, key, def);
        if (cur < 0 || cur >= options.length) {
            cur = def;
        }
        final LinearLayout[] holder = new LinearLayout[1];
        holder[0] = Ui.row(this, glyph, color, title, options[cur], new View.OnClickListener() {
            @Override public void onClick(View v) {
                int now = FilePrefs.getInt(FileSettingsActivity.this, key, def);
                new IosDialog.Builder(FileSettingsActivity.this).setTitle(title)
                        .setSingleChoiceItems(options, now, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                FilePrefs.putInt(FileSettingsActivity.this, key, which);
                                setSub(holder[0], options[which]);
                            }
                        }).show();
            }
        });
        return holder[0];
    }

    private LinearLayout retentionRow() {
        final LinearLayout[] holder = new LinearLayout[1];
        holder[0] = Ui.row(this, Glyph.CLOCK, 0xFF8E8E93, "Empty Trash automatically", dayLabel(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                int cur = 3;
                int days = FilePrefs.getInt(FileSettingsActivity.this, FilePrefs.TRASH_DAYS, 30);
                for (int i = 0; i < DAY_VALUES.length; i++) {
                    if (DAY_VALUES[i] == days) {
                        cur = i;
                    }
                }
                new IosDialog.Builder(FileSettingsActivity.this).setTitle("Delete Trash items")
                        .setSingleChoiceItems(DAY_LABELS, cur, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                FilePrefs.putInt(FileSettingsActivity.this, FilePrefs.TRASH_DAYS, DAY_VALUES[which]);
                                setSub(holder[0], dayLabel());
                            }
                        }).show();
            }
        });
        return holder[0];
    }

    private String dayLabel() {
        int days = FilePrefs.getInt(this, FilePrefs.TRASH_DAYS, 30);
        for (int i = 0; i < DAY_VALUES.length; i++) {
            if (DAY_VALUES[i] == days) {
                return DAY_LABELS[i];
            }
        }
        return days + " days";
    }
}
