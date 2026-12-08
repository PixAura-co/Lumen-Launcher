package com.lumen.launcher;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/** Sends Lumen's own installer to another phone through the system share sheet (Vivo Easy Share, Bluetooth, Nearby Share). */
final class ShareApp {
    private ShareApp() {}

    static void send(Context c) {
        try {
            File dir = c.getExternalCacheDir();
            if (dir == null) {
                dir = c.getCacheDir();
            }
            dir.mkdirs();
            File out = new File(dir, "Lumen-Launcher.apk");
            FileInputStream in = new FileInputStream(c.getApplicationInfo().sourceDir);
            FileOutputStream o = new FileOutputStream(out);
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) {
                o.write(buf, 0, n);
            }
            in.close();
            o.close();
            out.setReadable(true, false);
            Intent i = new Intent(Intent.ACTION_SEND).setType("application/vnd.android.package-archive")
                    .putExtra(Intent.EXTRA_STREAM, Uri.fromFile(out))
                    .putExtra(Intent.EXTRA_TEXT, "Install Lumen Launcher, then open Messages > Cloud room to chat with me.");
            Intent chooser = Intent.createChooser(i, "Send Lumen to another phone");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(chooser);
        } catch (Throwable t) {
            Ui.toast(c, "Could not prepare the app file");
        }
    }

    /** Shares just the room code and a short how-to as text. */
    static void sendRoom(Context c, String code) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "Join my Lumen room: " + code + "  (Lumen Messages > Cloud room > Join)");
        Intent chooser = Intent.createChooser(i, "Share room code");
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(chooser);
    }
}
