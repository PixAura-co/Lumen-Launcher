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

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        cache = new LruCache<Long, Bitmap>(80);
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
            int cw = tab == 1 && album == null ? sw / 2 - Cfg.dp(GalleryActivity.this, 2) : sw / cols - Cfg.dp(GalleryActivity.this, 2);
            FrameLayout f = new FrameLayout(GalleryActivity.this);
            f.setLayoutParams(new AbsListView.LayoutParams(cw, cw));
            final ImageView iv = new ImageView(GalleryActivity.this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(Ui.SURFACE);
            f.addView(iv, new FrameLayout.LayoutParams(cw, cw));
            if (tab == 1 && album == null) {
                final String name = albumNames.get(i);
                List<GalleryStore.Pic> l = albums.get(name);
                thumb(iv, l.get(0));
                TextView t = Ui.text(GalleryActivity.this, name + "  " + l.size(), 14, 0xFFFFFFFF);
                t.setBackgroundColor(0x88000000);
                t.setPadding(Cfg.dp(GalleryActivity.this, 8), Cfg.dp(GalleryActivity.this, 5), Cfg.dp(GalleryActivity.this, 8), Cfg.dp(GalleryActivity.this, 5));
                t.setSingleLine(true);
                f.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
                f.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        album = name;
                        refresh();
                    }
                });
                return f;
            }
            final GalleryStore.Pic p = shown.get(i);
            thumb(iv, p);
            if (p.video) {
                TextView t = Ui.text(GalleryActivity.this, "▶", 16, 0xFFFFFFFF);
                t.setShadowLayer(4, 0, 1, 0xFF000000);
                f.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT));
            }
            if (GalleryStore.isFav(GalleryActivity.this, p)) {
                TextView h = Ui.text(GalleryActivity.this, "♥", 16, 0xFFFF375F);
                h.setShadowLayer(4, 0, 1, 0xFF000000);
                f.addView(h, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.RIGHT));
            }
            f.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (p.video) {
                        try {
                            Intent vi = new Intent(Intent.ACTION_VIEW, android.net.Uri.fromFile(new java.io.File(p.path)));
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

    private void thumb(final ImageView iv, final GalleryStore.Pic p) {
        Bitmap c = cache.get(p.id);
        if (c != null) {
            iv.setImageBitmap(c);
            return;
        }
        iv.setImageDrawable(null);
        iv.setTag(p.id);
        new AsyncTask<Void, Void, Bitmap>() {
            @Override protected Bitmap doInBackground(Void... v) {
                try {
                    if (p.video) {
                        return MediaStore.Video.Thumbnails.getThumbnail(getContentResolver(), p.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
                    }
                    Bitmap b = MediaStore.Images.Thumbnails.getThumbnail(getContentResolver(), p.id, MediaStore.Images.Thumbnails.MINI_KIND, null);
                    if (b != null) {
                        return b;
                    }
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = 8;
                    return BitmapFactory.decodeFile(p.path, o);
                } catch (Throwable t) {
                    return null;
                }
            }

            @Override protected void onPostExecute(Bitmap b) {
                if (b != null) {
                    cache.put(p.id, b);
                    if (iv.getTag() != null && ((Long) iv.getTag()).longValue() == p.id) {
                        iv.setImageBitmap(b);
                    }
                }
            }
        }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }
}
