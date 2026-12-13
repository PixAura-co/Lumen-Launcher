package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lumen Music: your songs, online songs, favourites, and a mini player. */
public class MusicActivity extends Activity {
    private int tab;
    private LinearLayout list;
    private LinearLayout chips;
    private LinearLayout mini;
    private TextView miniTitle;
    private TextView miniBtn;
    private EditText search;
    private List<MusicTrack> local = new ArrayList<MusicTrack>();
    private List<MusicTrack> online = new ArrayList<MusicTrack>();
    private String onlineMsg = "";
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        MusicPlayer.I.app = getApplicationContext();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(0, Insets.statusBar(this), 0, 0);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 6), Cfg.dp(this, 16), Cfg.dp(this, 4));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "Music", 30, Ui.FG);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView link = Ui.text(this, "Link", 15, Ui.BLUE);
        link.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 8), Cfg.dp(this, 10), Cfg.dp(this, 8));
        link.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playLink();
            }
        });
        row.addView(link);
        TextView set = Ui.text(this, "Settings", 15, Ui.BLUE);
        set.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 8), 0, Cfg.dp(this, 8));
        set.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MusicActivity.this, MusicSettingsActivity.class));
            }
        });
        row.addView(set);
        head.addView(row);
        chips = new LinearLayout(this);
        head.addView(chips);
        search = MsgUi.field(this, "Search", "", false);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int a, KeyEvent e) {
                if (tab == 1) {
                    searchOnline(search.getText().toString().trim());
                } else {
                    render();
                }
                return true;
            }
        });
        head.addView(search);
        root.addView(head);
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Cfg.dp(this, 14), 0, Cfg.dp(this, 14), Cfg.dp(this, 12));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mini = new LinearLayout(this);
        mini.setGravity(Gravity.CENTER_VERTICAL);
        mini.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 16)));
        mini.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 10), Cfg.dp(this, 8), Cfg.dp(this, 10));
        miniTitle = Ui.text(this, "", 15, Ui.FG);
        miniTitle.setSingleLine(true);
        miniTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mini.addView(miniTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        miniBtn = Ui.text(this, "❚❚", 20, Ui.FG);
        miniBtn.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 6), Cfg.dp(this, 14), Cfg.dp(this, 6));
        miniBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlayer.I.toggle();
            }
        });
        mini.addView(miniBtn);
        TextView nx = Ui.text(this, "▶▶", 16, Ui.FG);
        nx.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 6), Cfg.dp(this, 10), Cfg.dp(this, 6));
        nx.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlayer.I.next(false);
            }
        });
        mini.addView(nx);
        mini.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MusicActivity.this, MusicPlayerActivity.class));
            }
        });
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.setMargins(Cfg.dp(this, 12), Cfg.dp(this, 4), Cfg.dp(this, 12), Insets.navBar(this) + Cfg.dp(this, 10));
        root.addView(mini, ml);
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        new AsyncTask<Void, Void, List<MusicTrack>>() {
            @Override protected List<MusicTrack> doInBackground(Void... v) {
                return MusicStore.library(MusicActivity.this);
            }

            @Override protected void onPostExecute(List<MusicTrack> r) {
                local = r;
                render();
            }
        }.execute();
        final Runnable tick = new Runnable() {
            @Override public void run() {
                syncMini();
                main.postDelayed(this, 700);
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

    private void syncMini() {
        MusicTrack t = MusicPlayer.I.current();
        mini.setVisibility(t == null ? View.GONE : View.VISIBLE);
        if (t != null) {
            miniTitle.setText(t.title + (t.artist.length() > 0 ? "  •  " + t.artist : "") + (MusicPlayer.I.loading ? "  (loading " + MusicPlayer.I.loadPct + "%)" : ""));
            miniBtn.setText(MusicPlayer.I.playing ? "❚❚" : "▶");
        }
    }

    private void render() {
        chips.removeAllViews();
        String[] names = {"My songs", "Online", "Favourites"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView c = Ui.text(this, names[i], 14, i == tab ? 0xFFFFFFFF : Ui.FG);
            c.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 7), Cfg.dp(this, 14), Cfg.dp(this, 7));
            c.setBackground(Ui.rounded(i == tab ? Ui.BLUE : Ui.SURFACE, Cfg.dp(this, 16)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, Cfg.dp(this, 8), Cfg.dp(this, 8), Cfg.dp(this, 4));
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tab = idx;
                    search.setHint(idx == 1 ? "Search songs online" : "Search");
                    if (idx == 1 && online.isEmpty()) {
                        searchOnline("");
                    }
                    render();
                }
            });
            chips.addView(c, lp);
        }
        list.removeAllViews();
        String q = search.getText().toString().trim().toLowerCase(Locale.US);
        List<MusicTrack> src = tab == 0 ? local : tab == 1 ? online : MusicStore.favs(this);
        final List<MusicTrack> shown = new ArrayList<MusicTrack>();
        for (MusicTrack t : src) {
            if (tab == 1 || q.length() == 0 || (t.title + " " + t.artist + " " + t.album).toLowerCase(Locale.US).contains(q)) {
                shown.add(t);
            }
        }
        if (shown.isEmpty()) {
            TextView e = Ui.text(this, tab == 1 ? (onlineMsg.length() > 0 ? onlineMsg : "Search above to find songs") : tab == 2 ? "No favourites yet. Tap the heart in the player." : "No music found on this phone.\nTry the Online tab.", 15, Ui.SUB);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, Cfg.dp(this, 50), 0, 0);
            list.addView(e);
            return;
        }
        LinearLayout g = Ui.group(this);
        if (tab != 1 || true) {
            Ui.addTo(g, Ui.row(this, "Shuffle all", shown.size() + " songs", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    MusicPlayer.I.shuffle = true;
                    startQueue(shown, (int) (Math.random() * shown.size()));
                }
            }));
        }
        int n = 0;
        for (int i = 0; i < shown.size() && n < 400; i++, n++) {
            final int idx = i;
            final MusicTrack t = shown.get(i);
            String sub = (t.artist.length() > 0 ? t.artist : "Unknown artist") + "  •  " + MusicStore.time(t.durationMs) + (t.online ? "  •  online" : "");
            LinearLayout r = Ui.row(this, t.title, sub, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startQueue(shown, idx);
                }
            });
            r.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    trackMenu(t);
                    return true;
                }
            });
            Ui.addTo(g, r);
        }
        list.addView(g);
    }

    private void startQueue(List<MusicTrack> l, int i) {
        MusicService.start(this);
        MusicPlayer.I.setQueue(l, i);
        startActivity(new Intent(this, MusicPlayerActivity.class));
    }

    private void trackMenu(final MusicTrack t) {
        final boolean fav = MusicStore.isFav(this, t);
        CharSequence[] items = {fav ? "Remove from favourites" : "Add to favourites", t.online ? "Download to my phone" : "Play next", "Share"};
        new IosDialog.Builder(this).setTitle(t.title).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w == 0) {
                    MusicStore.toggleFav(MusicActivity.this, t);
                    render();
                } else if (w == 1) {
                    if (t.online) {
                        download(t);
                    } else {
                        int at = Math.min(MusicPlayer.I.queue.size(), MusicPlayer.I.index + 1);
                        MusicPlayer.I.queue.add(at, t);
                        Ui.toast(MusicActivity.this, "Will play next");
                    }
                } else {
                    Intent s = new Intent(Intent.ACTION_SEND);
                    if (t.online) {
                        s.setType("text/plain");
                        s.putExtra(Intent.EXTRA_TEXT, t.title + " - " + t.artist);
                    } else {
                        s.setType("audio/*");
                        s.putExtra(Intent.EXTRA_STREAM, android.net.Uri.fromFile(new java.io.File(t.path)));
                    }
                    startActivity(Intent.createChooser(s, "Share"));
                }
            }
        }).show();
    }

    private void download(final MusicTrack t) {
        Ui.toast(this, "Downloading " + t.title + "...");
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                try {
                    java.io.File f = MusicNet.fetch(MusicActivity.this, t, true, null);
                    msg = "Saved to Music/Lumen: " + f.getName();
                } catch (Throwable e) {
                    msg = "Download failed";
                }
                final String m = msg;
                main.post(new Runnable() {
                    @Override public void run() {
                        Ui.toast(MusicActivity.this, m);
                    }
                });
            }
        }).start();
    }

    private void searchOnline(final String q) {
        onlineMsg = "Searching...";
        online = new ArrayList<MusicTrack>();
        render();
        new AsyncTask<Void, Void, Object>() {
            @Override protected Object doInBackground(Void... v) {
                try {
                    return MusicNet.search(MusicActivity.this, q);
                } catch (Throwable e) {
                    return "Could not reach the music service. Check your internet.";
                }
            }

            @SuppressWarnings("unchecked")
            @Override protected void onPostExecute(Object r) {
                if (r instanceof String) {
                    onlineMsg = (String) r;
                } else {
                    online = (List<MusicTrack>) r;
                    onlineMsg = online.isEmpty() ? "Nothing found" : "";
                }
                render();
            }
        }.execute();
    }

    private void playLink() {
        final EditText e = MsgUi.field(this, "https://... mp3 link", "", false);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new IosDialog.Builder(this).setTitle("Play from a link").setView(e).setPositiveButton("Play", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                String u = e.getText().toString().trim();
                if (u.length() == 0) {
                    return;
                }
                MusicTrack t = new MusicTrack();
                t.id = "url_" + Math.abs(u.hashCode());
                t.title = u.substring(u.lastIndexOf('/') + 1);
                t.url = u;
                t.online = true;
                List<MusicTrack> l = new ArrayList<MusicTrack>();
                l.add(t);
                startQueue(l, 0);
            }
        }).setNegativeButton("Cancel", null).show();
    }
}
