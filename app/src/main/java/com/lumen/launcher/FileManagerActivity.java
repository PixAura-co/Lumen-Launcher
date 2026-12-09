package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.text.DateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;

/** Lumen Files: browse shared storage, open, share, delete, and clean cache with one tap. */
public class FileManagerActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout body;
    private File dir;
    private File root;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = Environment.getExternalStorageDirectory();
        dir = root;
        body = Ui.page(this, "Files");
        render();
    }

    @Override
    public void onBackPressed() {
        if (dir != null && !dir.equals(root) && dir.getParentFile() != null) {
            dir = dir.getParentFile();
            render();
        } else {
            super.onBackPressed();
        }
    }

    private void render() {
        try {
            renderInner();
        } catch (Throwable t) {
            body.removeAllViews();
            TextView e = Ui.text(this, "Files could not load: " + t, 13, Ui.SUB);
            e.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 20), Cfg.dp(this, 20), 0);
            body.addView(e);
        }
    }

    private void renderInner() {
        body.removeAllViews();
        long total = StorageCleaner.totalBytes();
        long free = StorageCleaner.freeBytes();
        if (dir.equals(root)) {
            LinearLayout card = Ui.group(this);
            card.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 14), Cfg.dp(this, 16), Cfg.dp(this, 14));
            card.addView(Ui.text(this, StorageCleaner.human(total - free) + " used of " + StorageCleaner.human(total), 15, Ui.FG));
            IosSlider bar = new IosSlider(this).setMax(1000);
            bar.setValue(total == 0 ? 0 : (int) ((total - free) * 1000 / total));
            bar.setEnabled(false);
            card.addView(bar);
            body.addView(card);
            LinearLayout g = Ui.group(this);
                        Ui.addTo(g, Ui.row(this, Glyph.BOLT, 0xFFFF9F0A, "Clean junk", "Cache and thumbnails from every app", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    clean();
                }
            }));
            body.addView(g);
        }
        TextView path = Ui.text(this, dir.getAbsolutePath(), 12, Ui.SUB);
        path.setPadding(Cfg.dp(this, 32), Cfg.dp(this, 16), Cfg.dp(this, 16), Cfg.dp(this, 6));
        body.addView(path);
        File[] kids = dir.listFiles();
        LinearLayout g = Ui.group(this);
        if (kids == null || kids.length == 0) {
            Ui.addTo(g, Ui.row(this, "Empty", null, null));
        } else {
            Arrays.sort(kids, new Comparator<File>() {
                @Override public int compare(File a, File b2) {
                    if (a.isDirectory() != b2.isDirectory()) {
                        return a.isDirectory() ? -1 : 1;
                    }
                    return a.getName().compareToIgnoreCase(b2.getName());
                }
            });
            int shown = 0;
            for (final File f : kids) {
                if (f.getName().startsWith(".") || ++shown > 400) {
                    continue;
                }
                String sub = f.isDirectory() ? "Folder"
                        : StorageCleaner.human(f.length()) + "  •  " + DateFormat.getDateInstance(DateFormat.SHORT).format(new Date(f.lastModified()));
                LinearLayout row = Ui.row(this, f.isDirectory() ? Glyph.FOLDER : Glyph.NOTE, f.isDirectory() ? 0xFF0A84FF : 0xFF8E8E93,
                        f.getName(), sub, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                open(f);
                            }
                        });
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        menu(f);
                        return true;
                    }
                });
                Ui.addTo(g, row);
            }
        }
        body.addView(g);
    }

    private void open(File f) {
        if (f.isDirectory()) {
            dir = f;
            render();
            return;
        }
        String ext = MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(f).toString());
        String mime = ext == null ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(f), mime == null ? "*/*" : mime));
        } catch (Throwable t) {
            Ui.toast(this, "No app can open this file");
        }
    }

    private void menu(final File f) {
        new IosDialog.Builder(this).setTitle(f.getName()).setItems(new CharSequence[]{"Share", "Delete"},
                new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0 && f.isFile()) {
                            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("*/*")
                                    .putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f)), "Share"));
                        } else if (which == 1) {
                            new IosDialog.Builder(FileManagerActivity.this).setTitle("Delete " + f.getName() + "?")
                                    .setMessage("This cannot be undone.")
                                    .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface dd, int w) {
                                            deleteTree(f);
                                            render();
                                        }
                                    }).setNegativeButton("Cancel", null).show();
                        }
                    }
                }).show();
    }

    private static void deleteTree(File f) {
        File[] k = f.listFiles();
        if (k != null) {
            for (File c : k) {
                deleteTree(c);
            }
        }
        f.delete();
    }

    private void clean() {
        Ui.toast(this, "Scanning...");
        new Thread(new Runnable() {
            @Override public void run() {
                final StorageCleaner.Result r;
                try {
                    r = StorageCleaner.run(FileManagerActivity.this, false);
                } catch (Throwable t) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            Ui.toast(FileManagerActivity.this, "Could not scan");
                        }
                    });
                    return;
                }
                main.post(new Runnable() {
                    @Override public void run() {
                        new IosDialog.Builder(FileManagerActivity.this).setTitle("Clean " + StorageCleaner.human(r.bytes) + "?")
                                .setMessage(r.files + " cache and thumbnail files. Apps rebuild what they need.")
                                .setPositiveButton("Clean", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        new Thread(new Runnable() {
                                            @Override public void run() {
                                                StorageCleaner.run(FileManagerActivity.this, true);
                                                main.post(new Runnable() {
                                                    @Override public void run() {
                                                        Ui.toast(FileManagerActivity.this, "Cleaned");
                                                        render();
                                                    }
                                                });
                                            }
                                        }).start();
                                    }
                                }).setNegativeButton("Cancel", null).show();
                    }
                });
            }
        }).start();
    }
}
