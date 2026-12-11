package com.lumen.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.SparseArray;

import java.io.InputStream;
import java.util.Locale;

/** Real iOS 18 style app icons shipped as assets (light and dark variants), mapped onto Lumen and system apps. */
final class IosIcons {
    private IosIcons() {}

    private static final SparseArray<Bitmap> CACHE = new SparseArray<Bitmap>();

    static int own(String cls) {
        String n = cls.substring(cls.lastIndexOf('.') + 1);
        if (n.equals("LumenPhoneActivity")) return 39;
        if (n.equals("LumenMessagesActivity")) return 57;
        if (n.equals("FileManagerActivity")) return 20;
        if (n.equals("CalculatorActivity")) return 11;
        if (n.equals("ClockActivity")) return 15;
        if (n.equals("LumenBrowserActivity")) return 45;
        if (n.equals("NotesActivity")) return 37;
        if (n.equals("BatteryActivity")) return 63;
        if (n.equals("AppStoreActivity")) return 2;
        if (n.equals("LauncherSettingsActivity")) return 3;
        if (n.equals("HiddenActivityExplorer")) return 49;
        if (n.equals("LumiActivity")) return 5;
        return 0;
    }

    static int system(String pkg, String cls) {
        String k = (pkg + " " + cls).toLowerCase(Locale.US);
        if (k.contains("dialer") || k.contains("dialtacts")) return 39;
        if (k.contains("mms") || k.contains("messag") || k.contains("sms")) return 57;
        if (k.contains("contacts") && !k.contains("dialtacts")) return 17;
        if (k.contains("browser") || k.contains("chrome") || k.contains("webview")) return 45;
        if (k.contains("camera")) return 13;
        if (k.contains("gallery") || k.contains("photo") || k.contains("album")) return 40;
        if (k.contains("com.android.settings") || k.contains("vivo.settings") || k.contains("settings")) return 3;
        if (k.contains("clock") || k.contains("alarm")) return 15;
        if (k.contains("calculator")) return 11;
        if (k.contains("calendar")) return 12;
        if (k.contains("filemanager") || k.contains("documentsui") || k.contains("explorer")) return 20;
        if (k.contains("music") || k.contains("audio") || k.contains("player")) return 35;
        if (k.contains("email") || k.contains("mail")) return 32;
        if (k.contains("weather")) return 55;
        if (k.contains("compass")) return 16;
        if (k.contains("recorder") || k.contains("voice")) return 52;
        if (k.contains("note")) return 37;
        if (k.contains("maps")) return 33;
        if (k.contains("wallet") || k.contains("pay")) return 53;
        if (k.contains("health") || k.contains("fit")) return 27;
        if (k.contains("android.vending") || k.contains("appstore") || k.contains("store")) return 2;
        if (k.contains("translate")) return 51;
        if (k.contains("video")) return 60;
        if (k.contains("podcast")) return 41;
        if (k.contains("news")) return 36;
        if (k.contains("book") || k.contains("reader")) return 10;
        if (k.contains("remind") || k.contains("todo") || k.contains("task")) return 43;
        if (k.contains("stock")) return 46;
        if (k.contains("tips") || k.contains("assistant")) return 50;
        if (k.contains("find")) return 23;
        return 0;
    }

    static Bitmap get(Context c, int n, int size) {
        if (n == 0) {
            return null;
        }
        int key = n * 4 + (Ui.light ? 1 : 0) + size * 1000;
        synchronized (CACHE) {
            Bitmap hit = CACHE.get(key);
            if (hit != null) {
                return hit;
            }
        }
        try {
            InputStream in = c.getAssets().open("ios/" + (Ui.light ? "l" : "d") + n + ".png");
            Bitmap raw = BitmapFactory.decodeStream(in);
            in.close();
            Bitmap out = raw.getWidth() == size ? raw : Bitmap.createScaledBitmap(raw, size, size, true);
            synchronized (CACHE) {
                CACHE.put(key, out);
            }
            return out;
        } catch (Throwable t) {
            return null;
        }
    }
}
