package com.lumen.launcher;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Built-in wallpaper pack (original procedural art) with one-tap set, plus a shortcut to your own photos. */
public class WallpaperStudioActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Wallpaper");
        Point sc = Insets.screen(this);
        final int cardW = (sc.x - Cfg.dp(this, 16 * 2 + 12)) / 2;
        final int cardH = Math.round(cardW * 16f / 10f);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(Cfg.dp(this, 16), 0, Cfg.dp(this, 16), 0);
        body.addView(grid);
        LinearLayout row = null;
        for (int i = 0; i < Wallpapers.NAMES.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                rl.bottomMargin = Cfg.dp(this, 12);
                grid.addView(row, rl);
            }
            row.addView(card(i, cardW, cardH));
        }
        body.addView(Ui.header(this, "Lumen collection"));
        LinearLayout bgrid = new LinearLayout(this);
        bgrid.setOrientation(LinearLayout.VERTICAL);
        bgrid.setPadding(Cfg.dp(this, 16), 0, Cfg.dp(this, 16), 0);
        body.addView(bgrid);
        LinearLayout brow = null;
        for (int i = 0; i < BundledWallpapers.IDS.length; i++) {
            if (i % 2 == 0) {
                brow = new LinearLayout(this);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                rl.bottomMargin = Cfg.dp(this, 12);
                bgrid.addView(brow, rl);
            }
            brow.addView(bundledCard(i, cardW, cardH));
        }
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.row(this, Glyph.PHOTOS, 0xFFFF9F0A, "Choose from my photos", "Opens your gallery",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"));
                    }
                }));
        LinearLayout.LayoutParams gl = (LinearLayout.LayoutParams) g.getLayoutParams();
        gl.topMargin = Cfg.dp(this, 6);
        body.addView(g);
    }

    private View card(final int style, final int w, final int h) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (style % 2 == 0) {
            cl.rightMargin = Cfg.dp(this, 12);
        }
        col.setLayoutParams(cl);
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 14)));
        col.addView(iv, new LinearLayout.LayoutParams(w, h));
        TextView t = Ui.text(this, Wallpapers.NAMES[style], 13, Ui.SUB);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Cfg.dp(this, 6), 0, 0);
        col.addView(t);
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap bmp = Wallpapers.render(WallpaperStudioActivity.this, style, w / 2, h / 2);
                main.post(new Runnable() {
                    @Override public void run() {
                        iv.setImageBitmap(roundTop(bmp));
                    }
                });
            }
        }).start();
        col.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(WallpaperStudioActivity.this).setTitle(Wallpapers.NAMES[style])
                        .setItems(new CharSequence[]{"Set as wallpaper"}, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                apply(style);
                            }
                        }).show();
            }
        });
        return col;
    }

    private View bundledCard(final int idx, final int w, final int h) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (idx % 2 == 0) {
            cl.rightMargin = Cfg.dp(this, 12);
        }
        col.setLayoutParams(cl);
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 14)));
        col.addView(iv, new LinearLayout.LayoutParams(w, h));
        TextView t = Ui.text(this, BundledWallpapers.NAMES[idx], 13, Ui.SUB);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Cfg.dp(this, 6), 0, 0);
        col.addView(t);
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap bmp = BundledWallpapers.decode(WallpaperStudioActivity.this, BundledWallpapers.IDS[idx], w);
                main.post(new Runnable() {
                    @Override public void run() {
                        if (bmp != null) {
                            iv.setImageBitmap(bmp);
                        }
                    }
                });
            }
        }).start();
        col.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.toast(WallpaperStudioActivity.this, "Setting wallpaper...");
                new Thread(new Runnable() {
                    @Override public void run() {
                        final boolean ok = BundledWallpapers.apply(WallpaperStudioActivity.this, BundledWallpapers.IDS[idx]);
                        main.post(new Runnable() {
                            @Override public void run() {
                                Ui.toast(WallpaperStudioActivity.this, ok ? "Wallpaper set" : "Could not set wallpaper");
                            }
                        });
                    }
                }).start();
            }
        });
        return col;
    }

    private static Bitmap roundTop(Bitmap b) {
        return b;
    }

    private void apply(final int style) {
        Ui.toast(this, "Setting wallpaper...");
        final WallpaperManager wm = WallpaperManager.getInstance(this);
        final int w = Math.max(wm.getDesiredMinimumWidth(), Insets.screen(this).x);
        final int h = Math.max(wm.getDesiredMinimumHeight(), Insets.screen(this).y);
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                try {
                    wm.setBitmap(Wallpapers.render(WallpaperStudioActivity.this, style, w, h));
                    Blur.invalidate();
                    msg = "Wallpaper set";
                } catch (Throwable t) {
                    msg = "Could not set wallpaper";
                }
                final String m = msg;
                main.post(new Runnable() {
                    @Override public void run() {
                        Ui.toast(WallpaperStudioActivity.this, m);
                    }
                });
            }
        }).start();
    }
}
