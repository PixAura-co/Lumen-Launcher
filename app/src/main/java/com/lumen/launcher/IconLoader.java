package com.lumen.launcher;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads launcher icons off the UI thread into a small byte-bounded cache (about 3 MB), so a few hundred
 * apps never push the process past a low-RAM budget. iOS mode renders each icon into a squircle tile
 * with a plain Canvas/BitmapShader: no RenderScript, no blur, nothing that heats a Snapdragon 410.
 */
final class IconLoader {
    private final Context ctx;
    private final PackageManager pm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(3 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) {
            return b.getRowBytes() * b.getHeight();
        }
    };
    private final int density;
    private final boolean ios;
    private final int size;
    private final Path squirclePath;

    IconLoader(Context c, boolean ios) {
        this.ctx = c.getApplicationContext();
        this.pm = ctx.getPackageManager();
        this.ios = ios;
        this.size = Math.round(Cfg.dp(ctx, ios ? 54 : 48) * Cfg.sp(ctx).getInt(Cfg.ICON_SCALE, 100) / 100f);
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        this.density = am.getLauncherLargeIconDensity();
        this.squirclePath = buildSquircle(size);
    }

    int sizePx() {
        return size;
    }

    void shutdown() {
        pool.shutdownNow();
        cache.evictAll();
    }

    void load(final ImageView iv, final ComponentName cn) {
        if (cn == null) {
            iv.setImageDrawable(pm.getDefaultActivityIcon());
            return;
        }
        final String key = (ios ? "i:" : "s:") + cn.flattenToShortString() + ":" + Cfg.str(ctx, Cfg.ICON_PACK, "");
        iv.setTag(key);
        Bitmap hit = cache.get(key);
        if (hit != null) {
            iv.setImageBitmap(hit);
            return;
        }
        iv.setImageDrawable(null);
        try {
            pool.execute(new Runnable() {
                @Override public void run() {
                    final Bitmap b = render(cn);
                    if (b == null) {
                        return;
                    }
                    cache.put(key, b);
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (key.equals(iv.getTag())) {
                                iv.setImageBitmap(b);
                            }
                        }
                    });
                }
            });
        } catch (RuntimeException rejected) {
            // pool already shut down
        }
    }

    private Bitmap render(ComponentName cn) {
        if (ios && Cfg.str(ctx, Cfg.ICON_PACK, "").length() == 0 && Cfg.bool(ctx, Cfg.UNIFIED_ICONS, true)) {
            boolean own = cn.getPackageName().equals(ctx.getPackageName());
            boolean system = own;
            if (!own) {
                try {
                    system = (pm.getApplicationInfo(cn.getPackageName(), 0).flags
                            & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                } catch (Exception ignored) {
                    system = false;
                }
            }
            // Own apps and stock/system apps get the bundled iOS set; Gmail and Chrome are matched even when updated.
            String pkg = cn.getPackageName();
            if (system || pkg.equals("com.google.android.gm") || pkg.equals("com.android.chrome")) {
                String name = IosPack.match(pkg, cn.getClassName());
                if (name != null) {
                    Ui.refresh(ctx);
                    Bitmap pk = IosPack.load(ctx, name, !Ui.light, size);
                    if (pk != null) {
                        return pk;
                    }
                }
            }
        }
        if (cn.getPackageName().equals(ctx.getPackageName())) {
            Bitmap own = BuiltinIcons.draw(ctx, cn.getClassName(), size);
            if (own != null) {
                return own;
            }
        }
        if (ios && Cfg.bool(ctx, Cfg.UNIFIED_ICONS, true) && Cfg.str(ctx, Cfg.ICON_PACK, "").length() == 0) {
            try {
                android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(cn.getPackageName(), 0);
                if ((ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) {
                    Bitmap real = BuiltinIcons.iosSystem(ctx, cn.getPackageName(), cn.getClassName(), size);
                    if (real != null) {
                        return real;
                    }
                    int[] sp = BuiltinIcons.systemSpec(cn.getPackageName(), cn.getClassName());
                    if (sp != null) {
                        return BuiltinIcons.drawSpec(ctx, sp, size);
                    }
                }
            } catch (Exception ignored) {
                // fall through to the app's own icon
            }
        }
        Bitmap raw = fromPack(cn.getPackageName());
        if (raw == null) {
            raw = fromPackage(cn);
        }
        if (raw == null) {
            return null;
        }
        // Unsupported apps keep their real icon; the gradient tile is opt-in.
        return ios && Cfg.bool(ctx, "icon_tile", false) ? squircle(raw) : raw;
    }

    private Bitmap fromPack(String pkg) {
        String pack = Cfg.str(ctx, Cfg.ICON_PACK, "");
        if (pack.length() == 0) {
            return null;
        }
        File f = new File(new File(new File(ctx.getFilesDir(), "iconpacks"), pack), pkg + ".png");
        if (!f.isFile()) {
            return null;
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int s = 1;
        while (o.outWidth / (s * 2) >= size) {
            s *= 2;
        }
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        return b == null ? null : Bitmap.createScaledBitmap(b, size, size, true);
    }

    private Bitmap fromPackage(ComponentName cn) {
        try {
            ActivityInfo ai = pm.getActivityInfo(cn, 0);
            Drawable d = null;
            try {
                Resources res = pm.getResourcesForApplication(ai.applicationInfo);
                int id = ai.getIconResource();
                if (id != 0) {
                    d = res.getDrawableForDensity(id, density);
                }
            } catch (Exception ignored) {
                // fall through to loadIcon
            }
            if (d == null) {
                d = ai.loadIcon(pm);
            }
            return toBitmap(d, size);
        } catch (Exception e) {
            return toBitmap(pm.getDefaultActivityIcon(), size);
        }
    }

    private static Bitmap toBitmap(Drawable d, int s) {
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, s, s);
        d.draw(c);
        return b;
    }

    /** Tile colour from a coarse sample of the opaque pixels, lightened a touch for the top of the gradient. */
    private static int average(Bitmap b) {
        long r = 0, g = 0, bl = 0, n = 0;
        int w = b.getWidth();
        int h = b.getHeight();
        for (int y = h / 8; y < h; y += Math.max(1, h / 8)) {
            for (int x = w / 8; x < w; x += Math.max(1, w / 8)) {
                int p = b.getPixel(x, y);
                if (Color.alpha(p) > 200) {
                    r += Color.red(p);
                    g += Color.green(p);
                    bl += Color.blue(p);
                    n++;
                }
            }
        }
        if (n == 0) {
            return 0xFF3A3A3C;
        }
        return Color.rgb((int) (r / n), (int) (g / n), (int) (bl / n));
    }

    private Bitmap squircle(Bitmap icon) {
        int s = size;
        Bitmap tile = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(tile);
        int avg = average(icon);
        int top = Color.rgb(Math.min(255, Color.red(avg) + 38), Math.min(255, Color.green(avg) + 38),
                Math.min(255, Color.blue(avg) + 38));
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, 0, s, top, avg, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, s, s, bg);
        int inset = Math.round(s * 0.11f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(icon, null, new android.graphics.Rect(inset, inset, s - inset, s - inset), p);

        Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        shaderPaint.setShader(new BitmapShader(tile, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(out).drawPath(squirclePath, shaderPaint);
        tile.recycle();
        return out;
    }

    /** Superellipse |x|^n + |y|^n = 1 with n = 5, the usual squircle approximation. */
    private static Path buildSquircle(int s) {
        Path path = new Path();
        float a = s / 2f;
        double n = 5.0;
        int steps = 72;
        for (int i = 0; i <= steps; i++) {
            double t = 2 * Math.PI * i / steps;
            double ct = Math.cos(t);
            double st = Math.sin(t);
            float x = (float) (a + a * Math.signum(ct) * Math.pow(Math.abs(ct), 2.0 / n));
            float y = (float) (a + a * Math.signum(st) * Math.pow(Math.abs(st), 2.0 / n));
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
        return path;
    }
}
