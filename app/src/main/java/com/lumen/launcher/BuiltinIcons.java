package com.lumen.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/** Glass-style squircle icons for Lumen's own apps, drawn from the line glyphs so they need no bitmaps. */
final class BuiltinIcons {
    private BuiltinIcons() {}

    private static int[] spec(String cls) {
        String n = cls.substring(cls.lastIndexOf('.') + 1);
        if (n.equals("LumenPhoneActivity")) return new int[]{Glyph.PHONE, 0xFF34C759, 0xFF248A3D};
        if (n.equals("LumenMessagesActivity")) return new int[]{Glyph.CHAT, 0xFF0A84FF, 0xFF0040DD};
        if (n.equals("FileManagerActivity")) return new int[]{Glyph.FOLDER, 0xFF64D2FF, 0xFF0A84FF};
        if (n.equals("CalculatorActivity")) return new int[]{Glyph.CALC, 0xFFFF9F0A, 0xFFFF6A00};
        if (n.equals("ClockActivity")) return new int[]{Glyph.CLOCK, 0xFF3A3A3C, 0xFF000000};
        if (n.equals("LumenBrowserActivity")) return new int[]{Glyph.COMPASS, 0xFF5AC8FA, 0xFF0A63E0};
        if (n.equals("GalleryActivity")) return new int[]{Glyph.PHOTOS, 0xFFFFB340, 0xFFFF375F};
        if (n.equals("CalendarActivity")) return new int[]{Glyph.GRID, 0xFFFF6B6B, 0xFFFF3B30};
        if (n.equals("MusicActivity")) return new int[]{Glyph.MUSIC, 0xFFFF5E7E, 0xFFD6003C};
        if (n.equals("LumenCameraActivity")) return new int[]{Glyph.PHOTOS, 0xFF8E8E93, 0xFF3A3A3C};
        if (n.equals("WeatherActivity")) return new int[]{Glyph.SUN, 0xFF4FA3FF, 0xFF1C6EE6};
        if (n.equals("VoiceMemosActivity")) return new int[]{Glyph.VOLUME, 0xFF3A3A3C, 0xFF1C1C1E};
        if (n.equals("RemindersActivity")) return new int[]{Glyph.CHECK, 0xFFFF9F0A, 0xFFFF6A00};
        if (n.equals("TranslateActivity")) return new int[]{Glyph.GLOBE, 0xFF0A84FF, 0xFF5E5CE6};
        if (n.equals("AppUpdatesActivity")) return new int[]{Glyph.DOWNLOAD, 0xFF30D158, 0xFF1A7F37};
        if (n.equals("NotesActivity")) return new int[]{Glyph.NOTE, 0xFFFFD60A, 0xFFFFA500};
        if (n.equals("BatteryActivity")) return new int[]{Glyph.BATTERY, 0xFF30D158, 0xFF1A7F37};
        if (n.equals("AppStoreActivity")) return new int[]{Glyph.DOWNLOAD, 0xFF5AC8FA, 0xFF0A84FF};
        if (n.equals("LauncherSettingsActivity")) return new int[]{Glyph.GEAR, 0xFF8E8E93, 0xFF48484A};
        if (n.equals("HiddenActivityExplorer")) return new int[]{Glyph.WRENCH, 0xFF7D7AFF, 0xFF5E5CE6};
        return null;
    }

    /** Maps stock Android and Vivo system apps (by package/class words) onto the unified icon set. */
    static int[] systemSpec(String pkg, String cls) {
        String k = (pkg + " " + cls).toLowerCase(java.util.Locale.US);
        if (k.contains("dialer") || k.contains("contacts.activities.dialtacts")) return new int[]{Glyph.PHONE, 0xFF4CD964, 0xFF1FA83A};
        if (k.contains("mms") || k.contains("messag") || k.contains("sms")) return new int[]{Glyph.CHAT, 0xFF5AE36B, 0xFF1FA83A};
        if (k.contains("browser") || k.contains("webview")) return new int[]{Glyph.COMPASS, 0xFF5AC8FA, 0xFF0A63E0};
        if (k.contains("camera")) return new int[]{Glyph.CAMERA, 0xFF9A9AA0, 0xFF3A3A3C};
        if (k.contains("gallery") || k.contains("photo") || k.contains("album")) return new int[]{Glyph.PHOTOS, 0xFFFFB340, 0xFFFF375F};
        if (k.contains("com.android.settings") || k.contains("vivo.settings")) return new int[]{Glyph.GEAR, 0xFF9A9AA0, 0xFF48484A};
        if (k.contains("clock") || k.contains("alarm")) return new int[]{Glyph.CLOCK, 0xFF3A3A3C, 0xFF000000};
        if (k.contains("calculator")) return new int[]{Glyph.CALC, 0xFFFFA62B, 0xFFFF6A00};
        if (k.contains("filemanager") || k.contains("documentsui") || k.contains("explorer")) return new int[]{Glyph.FOLDER, 0xFF64D2FF, 0xFF0A84FF};
        if (k.contains("music") || k.contains("audio")) return new int[]{Glyph.MUSIC, 0xFFFF5E7E, 0xFFD6003C};
        return null;
    }

    static Bitmap drawSpec(Context c, int[] s, int size) {
        return render(c, s, size);
    }

    /** Real iOS icon for a system app, or null when none matches. */
    static Bitmap iosSystem(Context c, String pkg, String cls, int size) {
        return IosIcons.get(c, IosIcons.system(pkg, cls), size);
    }

    static boolean has(String cls) {
        return spec(cls) != null;
    }

    static Bitmap draw(Context c, String cls, int size) {
        Bitmap real = IosIcons.get(c, IosIcons.own(cls), size);
        if (real != null) {
            return real;
        }
        int[] s = spec(cls);
        return s == null ? null : render(c, s, size);
    }

    private static Bitmap render(Context c, int[] s, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF r = new RectF(0, 0, size, size);
        p.setShader(new LinearGradient(0, 0, 0, size, s[1], s[2], Shader.TileMode.CLAMP));
        cv.drawRoundRect(r, size * 0.225f, size * 0.225f, p);
        p.setShader(new LinearGradient(0, 0, 0, size * 0.55f, 0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        Path top = new Path();
        top.addRoundRect(r, size * 0.225f, size * 0.225f, Path.Direction.CW);
        cv.save();
        cv.clipPath(top);
        cv.drawRect(0, 0, size, size * 0.55f, p);
        cv.restore();
        Glyph g = new Glyph(c, s[0], Color.WHITE, 0);
        int pad = Math.round(size * 0.16f);
        g.measure(View_exact(size - 2 * pad), View_exact(size - 2 * pad));
        g.layout(0, 0, size - 2 * pad, size - 2 * pad);
        cv.save();
        cv.translate(pad, pad);
        g.draw(cv);
        cv.restore();
        return b;
    }

    private static int View_exact(int v) {
        return android.view.View.MeasureSpec.makeMeasureSpec(v, android.view.View.MeasureSpec.EXACTLY);
    }
}
