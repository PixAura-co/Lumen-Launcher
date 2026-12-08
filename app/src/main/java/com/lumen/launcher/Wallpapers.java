package com.lumen.launcher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * Original procedural wallpapers: soft gradient meshes, ribbons and skies. Drawn small, blurred with the same
 * Gaussian stack blur the glass uses, then scaled up, so they are smooth, tiny to store and generated on demand.
 */
final class Wallpapers {
    private Wallpapers() {}

    static final String[] NAMES = {"Desert Petals", "Midnight Petals", "Eclipse", "Glow", "Silk", "Ribbons Dark", "Orbs",
            "Aurora", "Nebula", "Spatial", "Ribbons", "Dusk", "Lagoon", "Pastel", "Sky", "Graphite", "Pitch Black"};
    static final boolean[] LIGHT = {false, false, false, false, false, false, false,
            false, false, false, false, false, false, true, true, false, false};
    private static final String[] FILES = {"desert", "midnight", "eclipse", "glow", "silk", "ribbonsdark", "orbs"};

    /** Renders any entry of NAMES at w x h: the first seven are shipped photos, the rest are drawn. */
    static Bitmap render(android.content.Context c, int style, int w, int h) {
        if (style >= FILES.length) {
            return render(style - FILES.length, w, h);
        }
        try {
            java.io.InputStream in = c.getAssets().open("wp/" + FILES[style] + ".jpg");
            Bitmap src = android.graphics.BitmapFactory.decodeStream(in);
            in.close();
            float k = Math.max((float) w / src.getWidth(), (float) h / src.getHeight());
            int sw = Math.round(src.getWidth() * k);
            int sh = Math.round(src.getHeight() * k);
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            cv.drawBitmap(src, null, new android.graphics.Rect((w - sw) / 2, (h - sh) / 2, (w + sw) / 2, (h + sh) / 2),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            return out;
        } catch (Throwable t) {
            return render(0, w, h);
        }
    }

    private static final class B {
        final int color;
        final float x, y, r;

        B(int color, float x, float y, float r) {
            this.color = color;
            this.x = x;
            this.y = y;
            this.r = r;
        }
    }

    static Bitmap render(int style, int w, int h) {
        int sw = Math.max(32, w / 6);
        int sh = Math.max(56, h / 6);
        Bitmap s = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(s);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int blur = 7;
        switch (style) {
            case 0:
                mesh(c, sw, sh, 0xFF0B0B1E, new B[]{new B(0xFFFF2D87, .15f, .75f, .8f), new B(0xFF5E5CE6, .8f, .12f, .9f),
                        new B(0xFF0A84FF, .9f, .6f, .8f), new B(0xFF30D5C8, .4f, .95f, .75f), new B(0xFFFF9F0A, .05f, .3f, .55f)});
                break;
            case 1:
                mesh(c, sw, sh, 0xFF0A0614, new B[]{new B(0xFF8E2DE2, .2f, .2f, .9f), new B(0xFFFF2D87, .85f, .55f, .8f),
                        new B(0xFF3A1C71, .5f, .9f, .9f), new B(0xFF5E5CE6, .9f, .1f, .6f)});
                break;
            case 2:
                p.setShader(new LinearGradient(0, 0, 0, sh, 0xFF14213D, 0xFF000000, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, sw, sh, p);
                p.setShader(null);
                mesh(c, sw, sh, 0x00000000, new B[]{new B(0xFF3B6BFF, .5f, .12f, .75f), new B(0xFF7A5CFF, .15f, .55f, .5f),
                        new B(0xFF1B8CFF, .85f, .85f, .55f)});
                break;
            case 3:
                p.setShader(new LinearGradient(0, 0, sw, sh, 0xFF1B1464, 0xFF05030F, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, sw, sh, p);
                ribbon(c, sw, sh, .30f, 0x99FF2D87, 0x995E5CE6, 1.0f);
                ribbon(c, sw, sh, .46f, 0x990A84FF, 0x9930D5C8, 1.7f);
                ribbon(c, sw, sh, .64f, 0x99BF5AF2, 0x99FF9F0A, 1.2f);
                blur = 3;
                break;
            case 4:
                p.setShader(new LinearGradient(0, 0, 0, sh, new int[]{0xFF1B1B4B, 0xFF7B2D8E, 0xFFFF5E62, 0xFFFFB45E},
                        new float[]{0f, .45f, .78f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, sw, sh, p);
                mesh(c, sw, sh, 0x00000000, new B[]{new B(0xFFFFE2A0, .5f, .92f, .6f)});
                break;
            case 5:
                p.setShader(new LinearGradient(0, 0, 0, sh, 0xFF021B2B, 0xFF00131E, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, sw, sh, p);
                mesh(c, sw, sh, 0x00000000, new B[]{new B(0xFF00B8A9, .25f, .3f, .85f), new B(0xFF0A84FF, .85f, .7f, .8f),
                        new B(0xFF64F0D0, .6f, .1f, .5f)});
                break;
            case 6:
                mesh(c, sw, sh, 0xFFFDF4F0, new B[]{new B(0xFFFFB8A8, .1f, .15f, .8f), new B(0xFFC9B8FF, .9f, .3f, .8f),
                        new B(0xFFB8F0E0, .3f, .95f, .8f), new B(0xFFFFE3A8, .95f, .9f, .55f)});
                break;
            case 7:
                p.setShader(new LinearGradient(0, 0, 0, sh, 0xFF3A8DFF, 0xFFBFE3FF, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, sw, sh, p);
                mesh(c, sw, sh, 0x00000000, new B[]{new B(0xFFFFFFFF, .25f, .62f, .5f), new B(0xFFFFFFFF, .8f, .78f, .6f),
                        new B(0xFFFFFFFF, .5f, .95f, .55f)});
                break;
            case 8:
                p.setShader(new LinearGradient(0, 0, 0, sh, 0xFF3A3A3C, 0xFF0C0C0D, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, sw, sh, p);
                mesh(c, sw, sh, 0x00000000, new B[]{new B(0xFF636366, .3f, .2f, .7f)});
                break;
            default:
                c.drawColor(0xFF000000);
                blur = 0;
        }
        Bitmap soft = blur > 0 ? Blur.stack(s, blur) : s;
        return Bitmap.createScaledBitmap(soft, w, h, true);
    }

    private static void mesh(Canvas c, int w, int h, int base, B[] bl) {
        if ((base >>> 24) != 0) {
            c.drawColor(base);
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (B b : bl) {
            float r = b.r * Math.max(w, h);
            p.setShader(new RadialGradient(b.x * w, b.y * h, r, b.color, b.color & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(b.x * w, b.y * h, r, p);
        }
    }

    private static void ribbon(Canvas c, int w, int h, float yFrac, int c1, int c2, float freq) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w, 0, c1, c2, Shader.TileMode.CLAMP));
        Path path = new Path();
        path.moveTo(0, h);
        for (int x = 0; x <= w; x++) {
            float t = x / (float) w;
            float y = h * yFrac + (float) Math.sin(t * Math.PI * 2 * freq + yFrac * 9) * h * 0.07f
                    + (float) Math.sin(t * Math.PI * 4 * freq) * h * 0.02f;
            path.lineTo(x, y);
        }
        path.lineTo(w, h);
        path.close();
        c.drawPath(path, p);
    }
}
