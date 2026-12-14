package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

/** Lumen Voice Memos: record, play back, rename, share and delete. */
public class VoiceMemosActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private TextView timer;
    private TextView recBtn;
    private MediaRecorder rec;
    private MediaPlayer mp;
    private File playing;
    private File current;
    private long start;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (rec != null) {
                long s = (SystemClock.elapsedRealtime() - start) / 1000;
                int amp = 0;
                try {
                    amp = rec.getMaxAmplitude();
                } catch (Throwable ignored) {
                    amp = 0;
                }
                int bars = Math.min(12, amp / 2500);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 12; i++) {
                    sb.append(i < bars ? "|" : ".");
                }
                timer.setText((s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60) + "\n" + sb);
                main.postDelayed(this, 150);
            }
        }
    };

    static File dir() {
        File d = new File(Environment.getExternalStorageDirectory(), "Lumen/Voice Memos");
        d.mkdirs();
        return d;
    }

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
        TextView title = Ui.text(this, "Voice Memos", 30, Ui.FG);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView set = Ui.text(this, "Settings", 15, Ui.BLUE);
        set.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(VoiceMemosActivity.this, VoiceSettingsActivity.class));
            }
        });
        head.addView(set);
        root.addView(head);
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Cfg.dp(this, 14), 0, Cfg.dp(this, 14), Cfg.dp(this, 12));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(0, Cfg.dp(this, 8), 0, Insets.navBar(this) + Cfg.dp(this, 12));
        timer = Ui.text(this, "", 16, Ui.SUB);
        timer.setGravity(Gravity.CENTER);
        bar.addView(timer);
        recBtn = Ui.text(this, "Record", 16, 0xFFFFFFFF);
        recBtn.setGravity(Gravity.CENTER);
        recBtn.setBackground(Ui.rounded(0xFFFF3B30, Cfg.dp(this, 36)));
        recBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (rec == null) {
                    startRec();
                } else {
                    stopRec();
                }
            }
        });
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(Cfg.dp(this, 72), Cfg.dp(this, 72));
        rl.topMargin = Cfg.dp(this, 8);
        bar.addView(recBtn, rl);
        root.addView(bar);
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (rec != null) {
            stopRec();
        }
        stopPlay();
    }

    private void render() {
        list.removeAllViews();
        File[] fs = dir().listFiles();
        if (fs == null || fs.length == 0) {
            TextView e = Ui.text(this, "No recordings yet.\nTap Record to start.", 16, Ui.SUB);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, Cfg.dp(this, 60), 0, 0);
            list.addView(e);
            return;
        }
        Arrays.sort(fs, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return a.lastModified() < b.lastModified() ? 1 : (a.lastModified() > b.lastModified() ? -1 : 0);
            }
        });
        LinearLayout g = Ui.group(this);
        SimpleDateFormat df = new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault());
        for (final File f : fs) {
            if (!f.getName().endsWith(".m4a")) {
                continue;
            }
            String name = f.getName().substring(0, f.getName().length() - 4);
            LinearLayout r = Ui.row(this, (f.equals(playing) ? "▶  " : "") + name, df.format(new Date(f.lastModified())) + "  •  " + android.text.format.Formatter.formatFileSize(this, f.length()), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (f.equals(playing)) {
                        stopPlay();
                        render();
                    } else {
                        play(f);
                    }
                }
            });
            r.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    menu(f);
                    return true;
                }
            });
            Ui.addTo(g, r);
        }
        list.addView(g);
        TextView hint = Ui.text(this, "Tap to play. Hold for rename, share and delete.", 12, Ui.SUB);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Cfg.dp(this, 10), 0, 0);
        list.addView(hint);
    }

    private void startRec() {
        stopPlay();
        try {
            String stamp = new SimpleDateFormat("d MMM yyyy HH.mm.ss", Locale.getDefault()).format(new Date());
            current = new File(dir(), "Memo " + stamp + ".m4a");
            rec = new MediaRecorder();
            rec.setAudioSource(MediaRecorder.AudioSource.MIC);
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            boolean hi = Cfg.str(this, "vm_quality", "std").equals("high");
            rec.setAudioSamplingRate(hi ? 44100 : 22050);
            rec.setAudioEncodingBitRate(hi ? 128000 : 64000);
            rec.setOutputFile(current.getAbsolutePath());
            rec.prepare();
            rec.start();
            start = SystemClock.elapsedRealtime();
            recBtn.setText("Stop");
            recBtn.setBackground(Ui.rounded(0xFF8E8E93, Cfg.dp(this, 36)));
            main.post(tick);
        } catch (Throwable t) {
            try {
                if (rec != null) {
                    rec.release();
                }
            } catch (Throwable ignored) {
                // released
            }
            rec = null;
            Ui.toast(this, "Could not start recording. The microphone may be in use");
        }
    }

    private void stopRec() {
        main.removeCallbacks(tick);
        boolean ok = true;
        try {
            rec.stop();
        } catch (Throwable t) {
            ok = false;
        }
        try {
            rec.release();
        } catch (Throwable ignored) {
            // released
        }
        rec = null;
        timer.setText("");
        recBtn.setText("Record");
        recBtn.setBackground(Ui.rounded(0xFFFF3B30, Cfg.dp(this, 36)));
        if (ok && current != null) {
            MediaScannerConnection.scanFile(this, new String[]{current.getAbsolutePath()}, null, null);
            Ui.toast(this, "Saved");
        } else if (current != null) {
            current.delete();
            Ui.toast(this, "Too short to save");
        }
        render();
    }

    private void play(File f) {
        stopPlay();
        try {
            mp = new MediaPlayer();
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer m) {
                    stopPlay();
                    render();
                }
            });
            mp.start();
            playing = f;
            render();
        } catch (Throwable t) {
            stopPlay();
            Ui.toast(this, "Could not play this recording");
        }
    }

    private void stopPlay() {
        try {
            if (mp != null) {
                mp.release();
            }
        } catch (Throwable ignored) {
            // released
        }
        mp = null;
        playing = null;
    }

    private void menu(final File f) {
        CharSequence[] items = {"Rename", "Share", "Delete"};
        new IosDialog.Builder(this).setTitle(f.getName().replace(".m4a", "")).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w == 0) {
                    final EditText e = MsgUi.field(VoiceMemosActivity.this, "Name", f.getName().replace(".m4a", ""), false);
                    new IosDialog.Builder(VoiceMemosActivity.this).setTitle("Rename").setView(e).setPositiveButton("Save", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dd, int ww) {
                            String n = e.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "");
                            if (n.length() > 0) {
                                stopPlay();
                                f.renameTo(new File(f.getParentFile(), n + ".m4a"));
                                render();
                            }
                        }
                    }).setNegativeButton("Cancel", null).show();
                } else if (w == 1) {
                    Intent s = new Intent(Intent.ACTION_SEND);
                    s.setType("audio/mp4");
                    s.putExtra(Intent.EXTRA_STREAM, android.net.Uri.fromFile(f));
                    startActivity(Intent.createChooser(s, "Share recording"));
                } else {
                    stopPlay();
                    f.delete();
                    render();
                }
            }
        }).show();
    }
}
