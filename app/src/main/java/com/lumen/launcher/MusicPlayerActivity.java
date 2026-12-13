package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Now Playing: artwork, seek bar, transport, speed, sleep timer, favourite and download. */
public class MusicPlayerActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private ImageView art;
    private TextView title;
    private TextView artist;
    private TextView cur;
    private TextView total;
    private SeekBar bar;
    private TextView play;
    private TextView heart;
    private TextView speedV;
    private TextView shuf;
    private TextView rep;
    private TextView status;
    private boolean dragging;
    private String artFor = "";
    private Bitmap artBmp;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        MusicPlayer.I.app = getApplicationContext();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Cfg.dp(this, 22), Insets.statusBar(this) + Cfg.dp(this, 8), Cfg.dp(this, 22), Insets.navBar(this) + Cfg.dp(this, 14));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "‹ Back", 17, Ui.BLUE);
        back.setPadding(0, Cfg.dp(this, 8), Cfg.dp(this, 14), Cfg.dp(this, 8));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finish();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView more = Ui.text(this, "Sleep", 15, Ui.BLUE);
        more.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 8), Cfg.dp(this, 6), Cfg.dp(this, 8));
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sleepMenu();
            }
        });
        top.addView(more);
        root.addView(top);
        int side = Math.min(Insets.screen(this).x - Cfg.dp(this, 70), Insets.screen(this).y / 3 + Cfg.dp(this, 20));
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 20)));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(side, side);
        al.setMargins(0, Cfg.dp(this, 14), 0, Cfg.dp(this, 16));
        root.addView(art, al);
        title = Ui.text(this, "", 22, Ui.FG);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        root.addView(title);
        artist = Ui.text(this, "", 16, Ui.SUB);
        artist.setGravity(Gravity.CENTER);
        artist.setSingleLine(true);
        root.addView(artist);
        status = Ui.text(this, "", 13, Ui.SUB);
        status.setGravity(Gravity.CENTER);
        root.addView(status);
        bar = new SeekBar(this);
        bar.setMax(1000);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user) {
                    cur.setText(MusicStore.time(MusicPlayer.I.durMs * p / 1000L));
                }
            }

            @Override public void onStartTrackingTouch(SeekBar s) {
                dragging = true;
            }

            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                MusicPlayer.I.seek(MusicPlayer.I.durMs * s.getProgress() / 1000L);
            }
        });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.setMargins(0, Cfg.dp(this, 12), 0, 0);
        root.addView(bar, bl);
        LinearLayout times = new LinearLayout(this);
        cur = Ui.text(this, "0:00", 12, Ui.SUB);
        total = Ui.text(this, "0:00", 12, Ui.SUB);
        total.setGravity(Gravity.RIGHT);
        times.addView(cur, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        times.addView(total, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(times);
        LinearLayout tr = new LinearLayout(this);
        tr.setGravity(Gravity.CENTER);
        shuf = ctl("⇄", 22, new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlayer.I.shuffle = !MusicPlayer.I.shuffle;
                sync();
            }
        });
        tr.addView(shuf);
        tr.addView(ctl("⏮", 28, new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlayer.I.prev();
            }
        }));
        play = ctl("▶", 38, new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlayer.I.toggle();
            }
        });
        tr.addView(play);
        tr.addView(ctl("⏭", 28, new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlayer.I.next(false);
            }
        }));
        rep = ctl("↻", 22, new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlayer.I.repeat = (MusicPlayer.I.repeat + 1) % 3;
                sync();
            }
        });
        tr.addView(rep);
        root.addView(tr);
        LinearLayout sp = new LinearLayout(this);
        sp.setGravity(Gravity.CENTER);
        sp.setPadding(0, Cfg.dp(this, 12), 0, 0);
        speedV = Ui.text(this, "Speed 1.0x", 14, Ui.SUB);
        speedV.setPadding(0, 0, Cfg.dp(this, 10), 0);
        sp.addView(speedV);
        float[] rates = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
        for (final float r : rates) {
            TextView c = Ui.text(this, fmt(r) + "x", 13, Ui.FG);
            c.setPadding(Cfg.dp(this, 9), Cfg.dp(this, 6), Cfg.dp(this, 9), Cfg.dp(this, 6));
            c.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 12)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Cfg.dp(this, 2), 0, Cfg.dp(this, 2), 0);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    MusicPlayer.I.setSpeed(r);
                    Cfg.putStr(MusicPlayerActivity.this, "mus_speed", String.valueOf(r));
                }
            });
            sp.addView(c, lp);
        }
        root.addView(sp);
        TextView note = Ui.text(this, "Speed changes the pitch too, like a record player.", 11, Ui.SUB);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, Cfg.dp(this, 4), 0, Cfg.dp(this, 6));
        root.addView(note);
        LinearLayout acts = new LinearLayout(this);
        acts.setGravity(Gravity.CENTER);
        heart = ctl("♡", 24, new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicTrack t = MusicPlayer.I.current();
                if (t != null) {
                    MusicStore.toggleFav(MusicPlayerActivity.this, t);
                    sync();
                }
            }
        });
        acts.addView(heart);
        TextView dl = Ui.text(this, "Download", 15, Ui.BLUE);
        dl.setPadding(Cfg.dp(this, 24), Cfg.dp(this, 10), Cfg.dp(this, 24), Cfg.dp(this, 10));
        dl.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                download();
            }
        });
        acts.addView(dl);
        root.addView(acts);
        setContentView(root);
        try {
            MusicPlayer.I.speed = Float.parseFloat(Cfg.str(this, "mus_speed", "1"));
        } catch (Throwable ignored) {
            MusicPlayer.I.speed = 1f;
        }
    }

    private TextView ctl(String s, int sp, View.OnClickListener l) {
        TextView t = Ui.text(this, s, sp, Ui.FG);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 10), Cfg.dp(this, 14), Cfg.dp(this, 10));
        t.setOnClickListener(l);
        return t;
    }

    private static String fmt(float f) {
        return f == (int) f ? String.valueOf((int) f) : String.valueOf(f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        final Runnable tick = new Runnable() {
            @Override public void run() {
                sync();
                main.postDelayed(this, 500);
            }
        };
        main.removeCallbacksAndMessages(null);
        main.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacksAndMessages(null);
    }

    private void sync() {
        MusicPlayer p = MusicPlayer.I;
        MusicTrack t = p.current();
        if (t == null) {
            title.setText("Nothing playing");
            return;
        }
        title.setText(t.title);
        artist.setText(t.artist.length() == 0 ? (t.album.length() > 0 ? t.album : "Unknown artist") : t.artist);
        status.setText(p.error.length() > 0 ? p.error : p.loading ? "Loading " + p.loadPct + "%" : (p.queue.size() > 1 ? (p.index + 1) + " of " + p.queue.size() : ""));
        play.setText(p.playing ? "❚❚" : "▶");
        shuf.setTextColor(p.shuffle ? Ui.BLUE : Ui.FG);
        rep.setTextColor(p.repeat > 0 ? Ui.BLUE : Ui.FG);
        rep.setText(p.repeat == 2 ? "↻1" : "↻");
        boolean f = MusicStore.isFav(this, t);
        heart.setText(f ? "♥" : "♡");
        heart.setTextColor(f ? 0xFFFF375F : Ui.FG);
        speedV.setText("Speed " + fmt(p.speed) + "x");
        if (!dragging) {
            bar.setProgress(p.durMs > 0 ? (int) (p.posMs * 1000L / p.durMs) : 0);
            cur.setText(MusicStore.time(p.posMs));
        }
        total.setText(MusicStore.time(p.durMs));
        if (!artFor.equals(t.id)) {
            artFor = t.id;
            art.setImageBitmap(null);
            if (t.art != null) {
                final String id = t.id;
                final String u = t.art;
                new Thread(new Runnable() {
                    @Override public void run() {
                        final Bitmap b = MusicNet.bitmap(MusicPlayerActivity.this, u);
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (b != null && artFor.equals(id)) {
                                    art.setImageBitmap(b);
                                }
                            }
                        });
                    }
                }).start();
            } else if (!t.online && t.albumId > 0) {
                try {
                    android.net.Uri au = android.content.ContentUris.withAppendedId(android.net.Uri.parse("content://media/external/audio/albumart"), t.albumId);
                    art.setImageURI(au);
                } catch (Throwable ignored) {
                    art.setImageBitmap(null);
                }
            }
        }
    }

    private void download() {
        final MusicTrack t = MusicPlayer.I.current();
        if (t == null) {
            return;
        }
        if (!t.online) {
            Ui.toast(this, "This song is already on your phone");
            return;
        }
        Ui.toast(this, "Downloading...");
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                try {
                    msg = "Saved to Music/Lumen: " + MusicNet.fetch(MusicPlayerActivity.this, t, true, null).getName();
                } catch (Throwable e) {
                    msg = "Download failed";
                }
                final String m = msg;
                main.post(new Runnable() {
                    @Override public void run() {
                        Ui.toast(MusicPlayerActivity.this, m);
                    }
                });
            }
        }).start();
    }

    private void sleepMenu() {
        final int[] mins = {0, 10, 20, 30, 60};
        CharSequence[] items = {"Off", "10 minutes", "20 minutes", "30 minutes", "1 hour"};
        new IosDialog.Builder(this).setTitle("Sleep timer").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                MusicPlayer.I.sleepAt = mins[w] == 0 ? 0 : System.currentTimeMillis() + mins[w] * 60000L;
                Ui.toast(MusicPlayerActivity.this, mins[w] == 0 ? "Sleep timer off" : "Music stops in " + mins[w] + " minutes");
            }
        }).show();
    }
}
