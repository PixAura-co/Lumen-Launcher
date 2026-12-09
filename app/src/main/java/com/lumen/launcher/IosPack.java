package com.lumen.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.InputStream;
import java.util.Locale;

/** Bundled iOS-style app icon set (light and dark variants) matched to apps by package / class keywords. */
final class IosPack {
    private IosPack() {}

    // keyword (in "package class", lower case) -> asset base name
    private static final String[][] MAP = {
            {"lumenphone", "phone"}, {"dialer", "phone"}, {"dialtacts", "phone"}, {"incallui", "phone"},
            {"lumenmessages", "messages"}, {"mms", "messages"}, {"messag", "messages"}, {"sms", "messages"},
            {"contacts", "contacts"}, {"camera", "camera"}, {"gallery", "photos"}, {"photo", "photos"}, {"album", "photos"},
            {"launchersettings", "settings"}, {"com.android.settings", "settings"}, {"vivo.settings", "settings"},
            {"clock", "clock"}, {"alarm", "clock"}, {"calculator", "calculator"}, {"calendar", "calendar"},
            {"notes", "notes"}, {"notepad", "notes"}, {"browser", "safari"}, {"chrome", "safari"}, {"webview", "safari"},
            {"gm.android.gm", "mail"}, {"android.gm", "mail"}, {"email", "mail"}, {"maps", "maps"},
            {"music", "music"}, {"audio", "music"}, {"filemanager", "files"}, {"documentsui", "files"}, {"explorer", "files"},
            {"weather", "weather"}, {"appstore", "store"}, {"vending", "store"}, {"compass", "compass"},
            {"recorder", "voicememos"}, {"sound", "voicememos"}, {"battery", "battery"}, {"video", "tv"},
            {"podcast", "podcasts"}, {"wallet", "wallet"}, {"reminder", "reminders"}, {"stock", "stocks"},
            {"translate", "translate"}, {"health", "health"}, {"fitness", "fitness"}, {"books", "books"},
            {"hiddenactivity", "tips"}, {"bbkmusic", "music"}, {"gamecenter", "arcade"}, {"gamecube", "arcade"}, {"news", "news"}, {"password", "passwords"}, {"smarthome", "home"}, {"measure", "measure"}, {"ruler", "measure"}, {"safari", "safari"}, {"gallery3d", "photos"}, {"smsmms", "messages"}, {"com.android.contacts", "contacts"}, {"vivo.weather", "weather"}, {"calendar", "calendar"}, {"bbk.calendar", "calendar"}, {"soundrecorder", "voicememos"}, {"fileexplorer", "files"}, {"easyshare", "files"}, {"facetime", "facetime"}, {"duo", "facetime"}, {"findmy", "findmy"},
    };

    static String match(String pkg, String cls) {
        String k = (pkg + " " + cls).toLowerCase(Locale.US);
        for (String[] m : MAP) {
            if (k.contains(m[0])) {
                return m[1];
            }
        }
        return null;
    }

    static Bitmap load(Context c, String name, boolean dark, int size) {
        InputStream in = null;
        try {
            in = c.getAssets().open("icons/" + name + (dark ? "_d" : "_l") + ".png");
            Bitmap b = BitmapFactory.decodeStream(in);
            if (b == null) {
                return null;
            }
            return b.getWidth() == size ? b : Bitmap.createScaledBitmap(b, size, size, true);
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                    // closed
                }
            }
        }
    }
}
