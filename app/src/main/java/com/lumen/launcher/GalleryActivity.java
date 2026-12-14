package com.lumen.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.AsyncTask;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lumen Gallery: all photos, albums and favourites in a grid. Tap a photo for the full-screen viewer. */
public class GalleryActivity extends Activity {
    static List<GalleryStore.Pic> shared = new ArrayList<GalleryStore.Pic>();
    private int tab;
    private String album;
    private List<GalleryStore.Pic> all = new ArrayList<GalleryStore.Pic>();
    private List<GalleryStore.Pic> shown = new ArrayList<GalleryStore.Pic>();
    private List<String> albumNames = new ArrayList<String>();
    private Map<String, List<GalleryStore.Pic>> albums = new LinkedHashMap<String, List<GalleryStore.Pic>>();
    private LinearLayout head;
    private LinearLayout chips;
    private TextView title;
    private TextView empty;
    private GridView grid;
    private BaseAdapter adapter;
    private int cols = 3;
    private LruCache<Long, Bitmap> cache;
    private static final java.util.concurrent.Executor POOL = java.util.concurrent.Executors.newFixedThreadPool(2);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        int mem = ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryClass();
        cache = new LruCache<Long, Bitmap>(Math.max(2, mem / 8) * 1024 * 1024) {
            @Override protected int sizeOf(Long k, Bitmap b) {
                return b.getRowBytes() * b.getHeight();
            }
        };
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Insets.statusBar(this), 0, 0);
        head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 6), Cfg.dp(this, 16), Cfg.dp(this, 6));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        title = Ui.text(this, "Photos", 30, Ui.FG);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView set = Ui.text(this, "Settings", 15, Ui.BLUE);
        set.setPadding(Cfg.dp(this, 8), Cfg.dp(this, 8), 0, Cfg.dp(this, 8));
        set.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(GalleryActivity.this, GallerySettingsActivity.class));
            }
        });
        row.addView(set);
        head.addView(row);
        chips = new LinearLayout(this);
        head.addView(chips);
        col.addView(head);
        grid = new GridView(this);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(Cfg.dp(this, 2));
        grid.setHorizontalSpacing(Cfg.dp(this, 2));
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        grid.setPadding(0, 0, 0, Insets.navBar(this));
        grid.setClipToPadding(false);
        adapter = new Adapter();
        grid.setAdapter(adapter);
        col.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(col);
        empty = Ui.text(this, "", 16, Ui.SUB);
        empty.setGravity(Gravity.CENTER);
        root.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        cols = Math.max(2, Math.min(5, Integer.parseInt(Cfg.str(this, "gal_cols", "3"))));
        grid.setNumColumns(cols);
        new AsyncTask<Void, Void, List<GalleryStore.Pic>>() {
            @Override protected List<GalleryStore.Pic> doInBackground(Void... v) {
                return GalleryStore.load(GalleryActivity.this, Cfg.bool(GalleryActivity.this, "gal_videos", true));
            }

            @Override protected void onPostExecute(List<GalleryStore.Pic> r) {
                all = r;
                albums.clear();
                for (GalleryStore.Pic p : r) {
                    List<GalleryStore.Pic> l = albums.get(p.album);
                    if (l == null) {
                        l = new ArrayList<GalleryStore.Pic>();
                        albums.put(p.album, l);
                    }
                    l.add(p);
                }
                albumNames = new ArrayList<String>(albums.keySet());
                refresh();
            }
        }.execute();
    }

    @Override
    public void onBackPressed() {
        if (album != null) {
            album = null;
            refresh();
            return;
        }
        super.onBackPressed();
    }

    private void refresh() {
        chips.removeAllViews();
        String[] names = {"All", "Albums", "Favourites"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView c = Ui.text(this, names[i], 14, i == tab ? 0xFFFFFFFF : Ui.FG);
            c.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 7), Cfg.dp(this, 14), Cfg.dp(this, 7));
            c.setBackground(Ui.rounded(i == tab ? Ui.BLUE : Ui.SURFACE, Cfg.dp(this, 16)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, Cfg.dp(this, 8), Cfg.dp(this, 8), Cfg.dp(this, 6));
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tab = idx;
                    album = null;
                    refresh();
                }
            });
            chips.addView(c, lp);
        }
        shown = new ArrayList<GalleryStore.Pic>();
        if (tab == 1 && album == null) {
            title.setText("Albums");
            grid.setNumColumns(2);
        } else {
            grid.setNumColumns(cols);
            if (tab == 2) {
                title.setText("Favourites");
                for (GalleryStore.Pic p : all) {
                    if (GalleryStore.isFav(this, p)) {
                        shown.add(p);
                    }
                }
            } else if (album != null) {
                title.setText(album);
                shown = albums.get(album) == null ? shown : albums.get(album);
            } else {
                title.setText("Photos");
                shown = all;
            }
        }
        boolean albumList = tab == 1 && album == null;
        int n = albumList ? albumNames.size() : shown.size();
        empty.setText(n == 0 ? (tab == 2 ? "No favourites yet. Tap the heart in a photo." : "No photos found") : "");
        adapter.notifyDataSetChanged();
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() {
            return tab == 1 && album == null ? albumNames.size() : shown.size();
        }

        @Override public Object getItem(int i) {
            return null;
        }

        @Override public long getItemId(int i) {
            return i;
        }

        @Override public View getView(final int i, View cv, ViewGroup parent) {
            int sw = Insets.screen(GalleryActivity.this).x;
            boolean albumMode = tab == 1 && album == null;
            int cw = albumMode ? sw / 2 - Cfg.dp(GalleryActivity.this, 2) : sw / cols - Cfg.dp(GalleryActivity.this, 2);
            FrameLayout f;
            ImageView iv;
            TextView over;
            TextView badgeL;
            TextView badgeR;
            if (cv == null) {
                f = new FrameLayout(GalleryActivity.this);
                iv = new ImageView(GalleryActivity.this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundColor(Ui.SURFACE);
                f.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                over = Ui.text(GalleryActivity.this, "", 14, 0xFFFFFFFF);
                over.setBackgroundColor(0x88000000);
                over.setPadding(Cfg.dp(GalleryActivity.this, 8), Cfg.dp(GalleryActivity.this, 5), Cfg.dp(GalleryActivity.this, 8), Cfg.dp(GalleryActivity.this, 5));
                over.setSingleLine(true);
                f.addView(over, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
                badgeL = Ui.text(GalleryActivity.this, "\u25B6", 16, 0xFFFFFFFF);
                badgeL.setShadowLayer(4, 0, 1, 0xFF000000);
                f.addView(badgeL, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT));
                badgeR = Ui.text(GalleryActivity.this, "\u2665", 16, 0xFFFF375F);
                badgeR.setShadowLayer(4, 0, 1, 0xFF000000);
                f.addView(badgeR, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.RIGHT));
                f.setTag(new View[]{iv, over, badgeL, badgeR});
            } else {
                f = (FrameLayout) cv;
            }
            View[] parts = (View[]) f.getTag();
            iv = (ImageView) parts[0];
            over = (TextView) parts[1];
            badgeL = (TextView) parts[2];
            badgeR = (TextView) parts[3];
            f.setLayoutParams(new AbsListView.LayoutParams(cw, cw));
            if (albumMode) {
                final String name = albumNames.get(i);
                List<GalleryStore.Pic> l = albums.get(name);
                thumb(iv, l.get(0), cw);
                over.setText(name + "  " + l.size());
                over.setVisibility(View.VISIBLE);
                badgeL.setVisibility(View.GONE);
                badgeR.setVisibility(View.GONE);
                f.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        album = name;
                        refresh();
                    }
                });
                return f;
            }
            final GalleryStore.Pic p = shown.get(i);
            thumb(iv, p, cw);
            over.setVisibility(View.GONE);
            badgeL.setVisibility(p.video ? View.VISIBLE : View.GONE);
            badgeR.setVisibility(GalleryStore.isFav(GalleryActivity.this, p) ? View.VISIBLE : View.GONE);
            f.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (p.video) {
                        try {
                            Intent vi = new Intent(Intent.ACTION_VIEW);
                            vi.setDataAndType(android.net.Uri.fromFile(new java.io.File(p.path)), "video/*");
                            startActivity(vi);
                        } catch (Throwable t) {
                            Ui.toast(GalleryActivity.this, "No video player found");
                        }
                        return;
                    }
                    shared = shown;
                    startActivity(new Intent(GalleryActivity.this, GalleryViewerActivity.class).putExtra("index", i));
                }
            });
            return f;
        }
    }

    /** Small decode sized to the cell, RGB_565, on a two-thread pool, so a big library cannot run the phone out of memory. */
    private void thumb(final ImageView iv, final GalleryStore.Pic p, final int cell) {
        final long key = p.video ? -p.id : p.id;
        Bitmap c = cache.get(key);
        iv.setTag(R_KEY, Long.valueOf(key));
        if (c != null) {
            iv.setImageBitmap(c);
            return;
        }
        iv.setImageDrawable(null);
        POOL.execute(new Runnable() {
            @Override public void run() {
                Bitmap b = null;
                try {
                    if (p.video) {
                        b = MediaStore.Video.Thumbnails.getThumbnail(getContentResolver(), p.id, MediaStore.Video.Thumbnails.MICRO_KIND, null);
                    } else {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        BitmapFactory.decodeFile(p.path, o);
                        int ss = 1;
                        while (o.outWidth / (ss * 2) >= cell && o.outHeight / (ss * 2) >= cell) {
                            ss *= 2;
                        }
                        o = new BitmapFactory.Options();
                        o.inSampleSize = ss;
                        o.inPreferredConfig = Bitmap.Config.RGB_565;
                        b = BitmapFactory.decodeFile(p.path, o);
                    }
                } catch (Throwable t) {
                    b = null;
                }
                final Bitmap fb = b;
                if (fb != null) {
                    cache.put(key, fb);
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        Object t = iv.getTag(R_KEY);
                        if (fb != null && t != null && ((Long) t).longValue() == key) {
                            iv.setImageBitmap(fb);
                        }
                    }
                });
            }
        });
    }

    private static final int R_KEY = 0x7f0f0001;
}
