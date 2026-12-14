package com.lumen.launcher;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Full-screen photo viewer: pinch to zoom, double-tap, swipe sideways for the next photo. */
public class GalleryViewerActivity extends Activity {
    private List<GalleryStore.Pic> list;
    private int index;
    private ImageView iv;
    private TextView heart;
    private TextView caption;
    private LinearLayout bar;
    private LinearLayout topBar;
    private final Matrix m = new Matrix();
    private Bitmap bmp;
    private float minScale = 1f;
    private float scale = 1f;
    private final PointF last = new PointF();
    private boolean dragging;
    private ScaleGestureDetector sgd;
    private GestureDetector gd;
    private boolean chromeShown = true;
    private int token;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        list = GalleryActivity.shared;
        index = getIntent().getIntExtra("index", 0);
        if (list == null || list.isEmpty() || index >= list.size()) {
            finish();
            return;
        }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.MATRIX);
        root.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sgd = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                zoom(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (scale > minScale * 1.05f) {
                    fit();
                } else {
                    zoom(2.5f, e.getX(), e.getY());
                }
                return true;
            }

            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                chrome(!chromeShown);
                return true;
            }

            @Override public boolean onFling(MotionEvent a, MotionEvent c, float vx, float vy) {
                if (a == null || c == null || scale > minScale * 1.05f) {
                    return false;
                }
                float dx = c.getX() - a.getX();
                if (Math.abs(dx) > Cfg.dp(GalleryViewerActivity.this, 80) && Math.abs(vx) > Math.abs(vy)) {
                    go(dx < 0 ? 1 : -1);
                    return true;
                }
                if (vy > 1500 && Math.abs(vy) > Math.abs(vx) && c.getY() - a.getY() > Cfg.dp(GalleryViewerActivity.this, 120)) {
                    finish();
                    return true;
                }
                return false;
            }
        });
        iv.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                sgd.onTouchEvent(e);
                gd.onTouchEvent(e);
                if (!sgd.isInProgress() && scale > minScale * 1.05f) {
                    if (e.getAction() == MotionEvent.ACTION_DOWN) {
                        last.set(e.getX(), e.getY());
                        dragging = true;
                    } else if (e.getAction() == MotionEvent.ACTION_MOVE && dragging && e.getPointerCount() == 1) {
                        m.postTranslate(e.getX() - last.x, e.getY() - last.y);
                        last.set(e.getX(), e.getY());
                        clamp();
                        iv.setImageMatrix(m);
                    } else if (e.getAction() == MotionEvent.ACTION_UP) {
                        dragging = false;
                    }
                }
                return true;
            }
        });
        topBar = new LinearLayout(this);
        topBar.setBackgroundColor(0x99000000);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(Cfg.dp(this, 8), Cfg.dp(this, 8), Cfg.dp(this, 8), Cfg.dp(this, 8));
        TextView back = Ui.text(this, "‹ Back", 17, 0xFFFFFFFF);
        back.setPadding(Cfg.dp(this, 8), Cfg.dp(this, 6), Cfg.dp(this, 12), Cfg.dp(this, 6));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finish();
            }
        });
        topBar.addView(back);
        caption = Ui.text(this, "", 14, 0xFFDDDDDD);
        caption.setGravity(Gravity.CENTER);
        caption.setSingleLine(true);
        topBar.addView(caption, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        heart = Ui.text(this, "♡", 24, 0xFFFFFFFF);
        heart.setPadding(Cfg.dp(this, 12), 0, Cfg.dp(this, 8), 0);
        heart.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                GalleryStore.toggleFav(GalleryViewerActivity.this, list.get(index));
                updateHeart();
            }
        });
        topBar.addView(heart);
        root.addView(topBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        bar = new LinearLayout(this);
        bar.setBackgroundColor(0x99000000);
        bar.setPadding(0, Cfg.dp(this, 10), 0, Cfg.dp(this, 10) + Insets.navBar(this));
        String[] acts = {"Share", "Info", "Wallpaper", "Delete"};
        for (final String a : acts) {
            TextView t = Ui.text(this, a, 15, a.equals("Delete") ? 0xFFFF453A : 0xFFFFFFFF);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Cfg.dp(this, 8), 0, Cfg.dp(this, 8));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    act(a);
                }
            });
            bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        show();
    }

    private void chrome(boolean on) {
        chromeShown = on;
        topBar.setVisibility(on ? View.VISIBLE : View.GONE);
        bar.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void go(int d) {
        int n = index + d;
        if (n < 0 || n >= list.size()) {
            return;
        }
        index = n;
        show();
    }

    private void updateHeart() {
        boolean f = GalleryStore.isFav(this, list.get(index));
        heart.setText(f ? "♥" : "♡");
        heart.setTextColor(f ? 0xFFFF375F : 0xFFFFFFFF);
    }

    private void show() {
        final GalleryStore.Pic p = list.get(index);
        caption.setText((index + 1) + " of " + list.size());
        updateHeart();
        final int my = ++token;
        final int sw = Insets.screen(this).x;
        final int sh = Insets.screen(this).y;
        new AsyncTask<Void, Void, Bitmap>() {
            @Override protected Bitmap doInBackground(Void... v) {
                try {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(p.path, o);
                    int ss = 1;
                    while (o.outWidth / (ss * 2) >= sw * 1.5f && o.outHeight / (ss * 2) >= sh * 1.5f) {
                        ss *= 2;
                    }
                    Bitmap b = null;
                    for (int tries = 0; tries < 4 && b == null; tries++) {
                        try {
                            o = new BitmapFactory.Options();
                            o.inSampleSize = ss;
                            o.inPreferredConfig = Bitmap.Config.RGB_565;
                            b = BitmapFactory.decodeFile(p.path, o);
                        } catch (OutOfMemoryError oom) {
                            ss *= 2;
                            System.gc();
                        }
                    }
                    int rot = 0;
                    try {
                        int ori = new android.media.ExifInterface(p.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                        rot = ori == 6 ? 90 : ori == 3 ? 180 : ori == 8 ? 270 : 0;
                    } catch (Throwable ignored) {
                        rot = 0;
                    }
                    if (b != null && rot != 0) {
                        try {
                            Matrix r = new Matrix();
                            r.postRotate(rot);
                            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), r, true);
                        } catch (OutOfMemoryError oom) {
                            // show it unrotated rather than crash
                        }
                    }
                    return b;
                } catch (Throwable t) {
                    return null;
                }
            }

            @Override protected void onPostExecute(Bitmap b) {
                if (my != token) {
                    return;
                }
                if (b == null) {
                    Ui.toast(GalleryViewerActivity.this, "Could not open this photo");
                    return;
                }
                bmp = b;
                iv.setImageBitmap(b);
                fit();
            }
        }.execute();
    }

    private void fit() {
        if (bmp == null) {
            return;
        }
        int vw = iv.getWidth() > 0 ? iv.getWidth() : Insets.screen(this).x;
        int vh = iv.getHeight() > 0 ? iv.getHeight() : Insets.screen(this).y;
        float s = Math.min(vw / (float) bmp.getWidth(), vh / (float) bmp.getHeight());
        m.reset();
        m.postScale(s, s);
        m.postTranslate((vw - bmp.getWidth() * s) / 2f, (vh - bmp.getHeight() * s) / 2f);
        minScale = s;
        scale = s;
        iv.setImageMatrix(m);
    }

    private void zoom(float f, float fx, float fy) {
        float ns = Math.max(minScale, Math.min(minScale * 8f, scale * f));
        float real = ns / scale;
        m.postScale(real, real, fx, fy);
        scale = ns;
        clamp();
        iv.setImageMatrix(m);
    }

    private void clamp() {
        if (bmp == null) {
            return;
        }
        float[] v = new float[9];
        m.getValues(v);
        float w = bmp.getWidth() * v[Matrix.MSCALE_X];
        float h = bmp.getHeight() * v[Matrix.MSCALE_Y];
        float vw = iv.getWidth();
        float vh = iv.getHeight();
        float tx = v[Matrix.MTRANS_X];
        float ty = v[Matrix.MTRANS_Y];
        float nx = w <= vw ? (vw - w) / 2f : Math.min(0, Math.max(vw - w, tx));
        float ny = h <= vh ? (vh - h) / 2f : Math.min(0, Math.max(vh - h, ty));
        m.postTranslate(nx - tx, ny - ty);
    }

    private void act(String a) {
        final GalleryStore.Pic p = list.get(index);
        if (a.equals("Share")) {
            try {
                Intent s = new Intent(Intent.ACTION_SEND);
                s.setType("image/*");
                s.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(new java.io.File(p.path)));
                startActivity(Intent.createChooser(s, "Share photo"));
            } catch (Throwable t) {
                Ui.toast(this, "Could not share");
            }
        } else if (a.equals("Info")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(p.path, o);
            String msg = new java.io.File(p.path).getName() + "\n" + o.outWidth + " x " + o.outHeight + "  •  " + android.text.format.Formatter.formatFileSize(this, p.size)
                    + "\n" + new java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(p.taken)) + "\nAlbum: " + p.album + "\n" + p.path;
            new IosDialog.Builder(this).setTitle("Info").setMessage(msg).setPositiveButton("OK", null).show();
        } else if (a.equals("Wallpaper")) {
            try {
                BitmapFactory.Options wo = new BitmapFactory.Options();
                wo.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(p.path, wo);
                int wss = 1;
                while (wo.outWidth / (wss * 2) >= Insets.screen(this).x * 1.5f && wo.outHeight / (wss * 2) >= Insets.screen(this).y) {
                    wss *= 2;
                }
                wo = new BitmapFactory.Options();
                wo.inSampleSize = wss;
                WallpaperManager.getInstance(this).setBitmap(BitmapFactory.decodeFile(p.path, wo));
                Ui.toast(this, "Wallpaper set");
            } catch (OutOfMemoryError oom) {
                Ui.toast(this, "This photo is too big for the wallpaper");
            } catch (Throwable t) {
                Ui.toast(this, "Could not set the wallpaper");
            }
        } else {
            new IosDialog.Builder(this).setTitle("Delete this photo?").setMessage("It is removed from your phone.").setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    if (GalleryStore.delete(GalleryViewerActivity.this, p)) {
                        list.remove(index);
                        if (list.isEmpty()) {
                            finish();
                            return;
                        }
                        index = Math.min(index, list.size() - 1);
                        show();
                    } else {
                        Ui.toast(GalleryViewerActivity.this, "This phone would not let Lumen delete it");
                    }
                }
            }).setNegativeButton("Cancel", null).show();
        }
    }
}
