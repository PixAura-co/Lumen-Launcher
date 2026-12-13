package com.lumen.launcher;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;

/**
 * Wi-Fi / hotspot file transfer. Runs a tiny web server so any phone with a browser can download the picked files
 * and upload files to this phone. Direct Xiaomi Share / Quick Share protocols are proprietary, so the page also
 * offers the normal system share sheet.
 */
public class FileTransferActivity extends Activity {

    static final List<File> SHARED = Collections.synchronizedList(new ArrayList<File>());
    private static final ArrayList<String> LOG = new ArrayList<String>();
    private static FileTransferActivity live;

    private final Handler main = new Handler(Looper.getMainLooper());
    private FileHttpServer server;
    private int port;
    private boolean starting;
    private boolean wantRunning = true;
    private boolean destroyed;
    private LinearLayout body;
    private LinearLayout logBox;

    static File receiveDir() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Lumen Transfer");
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        if (live != null && live != this) {
            live.stopServer();
            live.finish();
        }
        live = this;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        absorb(getIntent());
        render();
        startServer();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        absorb(i);
        render();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        stopServer();
        if (live == this) {
            live = null;
        }
        super.onDestroy();
    }

    private void absorb(Intent i) {
        if (i == null) {
            return;
        }
        String[] paths = i.getStringArrayExtra("paths");
        if (paths == null) {
            return;
        }
        int[] budget = new int[]{2000};
        for (String p : paths) {
            addTree(new File(p), budget);
        }
        i.removeExtra("paths");
    }

    private void addTree(File f, int[] budget) {
        if (budget[0] <= 0) {
            return;
        }
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    addTree(k, budget);
                }
            }
        } else if (f.isFile()) {
            synchronized (SHARED) {
                if (!SHARED.contains(f)) {
                    SHARED.add(f);
                    budget[0]--;
                }
            }
        }
    }

    // ------------------------------------------------------------------ server

    private void stopServer() {
        if (server != null) {
            server.stop();
            server = null;
        }
        port = 0;
    }

    private void startServer() {
        stopServer();
        wantRunning = true;
        starting = true;
        final int want = FilePrefs.getInt(this, FilePrefs.TX_PORT, 8080);
        final String pinVal = Cfg.bool(this, FilePrefs.TX_PIN_ON, false) ? Cfg.str(this, FilePrefs.TX_PIN, "") : null;
        final boolean allowUp = Cfg.bool(this, FilePrefs.TX_UPLOAD, true);
        new Thread(new Runnable() {
            @Override public void run() {
                FileHttpServer s = new FileHttpServer(want, pinVal, SHARED, receiveDir(), allowUp,
                        new FileHttpServer.Listener() {
                            @Override public void onEvent(final String line, final File received) {
                                main.post(new Runnable() {
                                    @Override public void run() {
                                        addLog(line);
                                        if (received != null) {
                                            try {
                                                MediaScannerConnection.scanFile(getApplicationContext(),
                                                        new String[]{received.getAbsolutePath()}, null, null);
                                            } catch (Throwable ignored) {
                                                // not fatal
                                            }
                                        }
                                    }
                                });
                            }
                        });
                int bound = 0;
                String problem = null;
                try {
                    bound = s.start();
                } catch (IOException ioe) {
                    problem = "Could not start the server: " + ioe.getMessage();
                    s = null;
                }
                final FileHttpServer fs = s;
                final int fp = bound;
                final String fe = problem;
                main.post(new Runnable() {
                    @Override public void run() {
                        starting = false;
                        if (fs != null && (destroyed || !wantRunning)) {
                            fs.stop();
                            return;
                        }
                        if (destroyed) {
                            return;
                        }
                        server = fs;
                        port = fp;
                        if (fe != null) {
                            Ui.toastLong(FileTransferActivity.this, fe);
                        }
                        render();
                    }
                });
            }
        }, "lumen-http-start").start();
        render();
    }

    private void restartIfRunning() {
        if (server != null || starting) {
            startServer();
        } else {
            render();
        }
    }

    private void addLog(String line) {
        String t = DateFormat.format("HH:mm:ss", new Date()).toString();
        LOG.add(0, t + "  " + line);
        while (LOG.size() > 40) {
            LOG.remove(LOG.size() - 1);
        }
        refreshLog();
    }

    private void refreshLog() {
        if (logBox == null) {
            return;
        }
        logBox.removeAllViews();
        if (LOG.isEmpty()) {
            Ui.addTo(logBox, Ui.row(this, "Nothing yet", "Sent and received files appear here", null));
            return;
        }
        for (String s : LOG) {
            TextView t = Ui.text(this, s, 12, Ui.FG);
            t.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 9), Cfg.dp(this, 16), Cfg.dp(this, 9));
            Ui.addTo(logBox, t);
        }
    }

    // ------------------------------------------------------------------ addresses

    static ArrayList<String[]> addresses() {
        ArrayList<String[]> out = new ArrayList<String[]>();
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en != null && en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                String nm = ni.getName();
                Enumeration<InetAddress> ads = ni.getInetAddresses();
                while (ads.hasMoreElements()) {
                    InetAddress a = ads.nextElement();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress() && a.isSiteLocalAddress()) {
                        String label = nm.startsWith("wlan") ? "Wi-Fi"
                                : (nm.startsWith("ap") || nm.startsWith("swlan") || nm.startsWith("softap")) ? "Hotspot" : nm;
                        out.add(new String[]{label, a.getHostAddress()});
                    }
                }
            }
        } catch (SocketException ignored) {
            // no addresses
        }
        return out;
    }

    private String primaryUrl() {
        ArrayList<String[]> a = addresses();
        if (server == null || a.isEmpty()) {
            return null;
        }
        return "http://" + a.get(0)[1] + ":" + port;
    }

    // ------------------------------------------------------------------ sharing helpers

    /** Share files through the system share sheet (Quick Share, Xiaomi Share, Bluetooth, apps). */
    static void shareFiles(Activity a, List<File> files) {
        ArrayList<Uri> uris = new ArrayList<Uri>();
        String mime = null;
        for (File f : files) {
            if (!f.isFile()) {
                continue;
            }
            uris.add(Uri.fromFile(f));
            String m = FileTypes.mime(f.getName());
            if (mime == null) {
                mime = m;
            } else if (!mime.equals(m)) {
                int s1 = mime.indexOf('/');
                int s2 = m.indexOf('/');
                if (s1 > 0 && s2 > 0 && mime.substring(0, s1).equals(m.substring(0, s2))) {
                    mime = mime.substring(0, s1) + "/*";
                } else {
                    mime = "*/*";
                }
            }
        }
        if (uris.isEmpty()) {
            Ui.toast(a, "Pick files first. Folders can't be shared directly, zip them first.");
            return;
        }
        Intent it;
        if (uris.size() == 1) {
            it = new Intent(Intent.ACTION_SEND);
            it.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            it = new Intent(Intent.ACTION_SEND_MULTIPLE);
            it.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        it.setType(mime == null ? "*/*" : mime);
        try {
            a.startActivity(Intent.createChooser(it, "Send via"));
        } catch (Throwable t) {
            Ui.toast(a, "No app can share these files");
        }
    }

    // ------------------------------------------------------------------ UI

    private TextView pill(String label, boolean primary, View.OnClickListener l) {
        TextView t = Ui.text(this, label, 14, primary ? 0xFFFFFFFF : Ui.BLUE);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 11), Cfg.dp(this, 14), Cfg.dp(this, 11));
        t.setBackground(Ui.rounded(primary ? Ui.BLUE : Ui.TILE, Cfg.dp(this, 20)));
        t.setOnClickListener(l);
        return t;
    }

    private void render() {
        if (destroyed) {
            return;
        }
        body = Ui.page(this, "Wi-Fi transfer");
        final String url = primaryUrl();

        LinearLayout card = Ui.group(this);
        card.setPadding(Cfg.dp(this, 18), Cfg.dp(this, 16), Cfg.dp(this, 18), Cfg.dp(this, 16));
        if (starting) {
            card.addView(Ui.text(this, "Starting...", 16, Ui.SUB));
        } else if (server == null) {
            card.addView(Ui.text(this, "Transfer is off", 18, Ui.FG));
            card.addView(Ui.text(this, "Turn it on below to get a link for the other phone.", 13, Ui.SUB));
        } else if (url == null) {
            card.addView(Ui.text(this, "No network found", 18, Ui.FG));
            TextView hint = Ui.text(this, "Connect this phone to Wi-Fi, or turn on its hotspot and join it from the other phone.", 13, Ui.SUB);
            hint.setPadding(0, Cfg.dp(this, 4), 0, 0);
            card.addView(hint);
        } else {
            card.addView(Ui.text(this, "On the other phone, open this link in any browser", 13, Ui.SUB));
            TextView big = Ui.text(this, url, 24, Ui.BLUE);
            big.setTypeface(null, android.graphics.Typeface.BOLD);
            big.setTextIsSelectable(true);
            big.setPadding(0, Cfg.dp(this, 10), 0, Cfg.dp(this, 6));
            card.addView(big);
            ArrayList<String[]> all = addresses();
            for (int i = 1; i < all.size(); i++) {
                card.addView(Ui.text(this, all.get(i)[0] + ": http://" + all.get(i)[1] + ":" + port, 13, Ui.SUB));
            }
            if (Cfg.bool(this, FilePrefs.TX_PIN_ON, false)) {
                TextView pt = Ui.text(this, "PIN  " + Cfg.str(this, FilePrefs.TX_PIN, ""), 20, Ui.FG);
                pt.setTypeface(null, android.graphics.Typeface.BOLD);
                pt.setPadding(0, Cfg.dp(this, 8), 0, 0);
                card.addView(pt);
            }
            LinearLayout btns = new LinearLayout(this);
            btns.setPadding(0, Cfg.dp(this, 14), 0, 0);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            bl.rightMargin = Cfg.dp(this, 8);
            btns.addView(pill("Copy link", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("Lumen link", url));
                        Ui.toast(FileTransferActivity.this, "Link copied");
                    } catch (Throwable t) {
                        Ui.toast(FileTransferActivity.this, "Could not copy");
                    }
                }
            }), bl);
            btns.addView(pill("Send link via...", true, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent it = new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "Open this in your browser to get files from my phone: " + url);
                    startActivity(Intent.createChooser(it, "Send link via"));
                }
            }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(btns);
        }
        body.addView(card);

        TextView honest = Ui.text(this, "How it works: this phone becomes a tiny web page. The other phone (for example a Redmi) "
                + "just opens the link in its browser to download your files or to send files here. Both phones must be on the same "
                + "Wi-Fi, or one of them joins the other's hotspot. Lumen cannot talk to Xiaomi Share or Quick Share directly "
                + "because those protocols are closed, but the link works with any phone. Keep this screen open while transferring.",
                12, Ui.SUB);
        honest.setPadding(Cfg.dp(this, 32), Cfg.dp(this, 10), Cfg.dp(this, 24), 0);
        body.addView(honest);

        body.addView(Ui.header(this, "Server"));
        LinearLayout g1 = Ui.group(this);
        Ui.addTo(g1, Ui.switchRow(this, Glyph.WIFI, 0xFF0A84FF, "Transfer server",
                "Share and receive over Wi-Fi", server != null || starting, new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                        if (on && server == null && !starting) {
                            startServer();
                        } else if (!on && (server != null || starting)) {
                            wantRunning = false;
                            stopServer();
                            starting = false;
                            render();
                        }
                    }
                }));
        Ui.addTo(g1, Ui.switchRow(this, Glyph.LOCK, 0xFFFF9F0A, "Require PIN",
                "The other phone must type it first", Cfg.bool(this, FilePrefs.TX_PIN_ON, false),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                        if (on && Cfg.str(FileTransferActivity.this, FilePrefs.TX_PIN, "").length() == 0) {
                            Cfg.putStr(FileTransferActivity.this, FilePrefs.TX_PIN,
                                    String.valueOf(1000 + new SecureRandom().nextInt(9000)));
                        }
                        Cfg.putBool(FileTransferActivity.this, FilePrefs.TX_PIN_ON, on);
                        restartIfRunning();
                    }
                }));
        if (Cfg.bool(this, FilePrefs.TX_PIN_ON, false)) {
            Ui.addTo(g1, Ui.row(this, Glyph.LOCK, 0xFF8E8E93, "Change PIN", Cfg.str(this, FilePrefs.TX_PIN, ""),
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            Ui.input(FileTransferActivity.this, "PIN", "4 to 8 digits",
                                    Cfg.str(FileTransferActivity.this, FilePrefs.TX_PIN, ""), new Ui.StringCallback() {
                                        @Override public void on(String value) {
                                            if (!value.matches("[0-9]{4,8}")) {
                                                Ui.toast(FileTransferActivity.this, "Use 4 to 8 digits");
                                                return;
                                            }
                                            Cfg.putStr(FileTransferActivity.this, FilePrefs.TX_PIN, value);
                                            restartIfRunning();
                                        }
                                    });
                        }
                    }));
        }
        Ui.addTo(g1, Ui.switchRow(this, Glyph.DOWNLOAD, 0xFF30D158, "Allow uploads to this phone",
                "Files from the browser go to Download/Lumen Transfer", Cfg.bool(this, FilePrefs.TX_UPLOAD, true),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton v, boolean on) {
                        Cfg.putBool(FileTransferActivity.this, FilePrefs.TX_UPLOAD, on);
                        restartIfRunning();
                    }
                }));
        Ui.addTo(g1, Ui.row(this, Glyph.GLOBE, 0xFF8E8E93, "Port",
                String.valueOf(FilePrefs.getInt(this, FilePrefs.TX_PORT, 8080)), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Ui.input(FileTransferActivity.this, "Port", "1024 to 65000",
                                String.valueOf(FilePrefs.getInt(FileTransferActivity.this, FilePrefs.TX_PORT, 8080)),
                                new Ui.StringCallback() {
                                    @Override public void on(String value) {
                                        int pv = 0;
                                        try {
                                            pv = Integer.parseInt(value.trim());
                                        } catch (NumberFormatException nfe) {
                                            pv = 0;
                                        }
                                        if (pv < 1024 || pv > 65000) {
                                            Ui.toast(FileTransferActivity.this, "Pick a port between 1024 and 65000");
                                            return;
                                        }
                                        FilePrefs.putInt(FileTransferActivity.this, FilePrefs.TX_PORT, pv);
                                        restartIfRunning();
                                    }
                                });
                    }
                }));
        body.addView(g1);

        body.addView(Ui.header(this, "Files to send"));
        LinearLayout g2 = Ui.group(this);
        ArrayList<File> snapshot;
        synchronized (SHARED) {
            snapshot = new ArrayList<File>(SHARED);
        }
        int shown = 0;
        for (final File f : snapshot) {
            if (shown++ >= 30) {
                Ui.addTo(g2, Ui.row(this, "and " + (snapshot.size() - 30) + " more", null, null));
                break;
            }
            int kind = FileTypes.kind(f);
            Ui.addTo(g2, Ui.row(this, FileTypes.glyph(kind), FileTypes.color(kind), f.getName(),
                    FileTypes.human(f.length()), new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            new IosDialog.Builder(FileTransferActivity.this).setTitle("Stop sharing " + f.getName() + "?")
                                    .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface d, int w) {
                                            SHARED.remove(f);
                                            render();
                                        }
                                    }).setNegativeButton("Cancel", null).show();
                        }
                    }));
        }
        if (snapshot.isEmpty()) {
            Ui.addTo(g2, Ui.row(this, "Nothing picked yet", "The other phone can still send files to you", null));
        }
        Ui.addTo(g2, Ui.row(this, Glyph.FOLDER, 0xFF0A84FF, "Pick files to send", "Open Files, select, then More > Send over Wi-Fi",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(FileTransferActivity.this, FileManagerActivity.class)
                                .putExtra("files_hint_send", true));
                    }
                }));
        if (!snapshot.isEmpty()) {
            Ui.addTo(g2, Ui.row(this, Glyph.GLOBE, 0xFF5E5CE6, "Send via...",
                    "Quick Share, Xiaomi Share, Bluetooth or any app", new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ArrayList<File> copy;
                            synchronized (SHARED) {
                                copy = new ArrayList<File>(SHARED);
                            }
                            shareFiles(FileTransferActivity.this, copy);
                        }
                    }));
            Ui.addTo(g2, Ui.row(this, Glyph.TRASH, 0xFFFF453A, "Clear list", null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    SHARED.clear();
                    render();
                }
            }));
        }
        body.addView(g2);

        body.addView(Ui.header(this, "Received files"));
        LinearLayout g3 = Ui.group(this);
        Ui.addTo(g3, Ui.row(this, Glyph.DOWNLOAD, 0xFF30D158, "Open receive folder", "Download/Lumen Transfer",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        File rd = receiveDir();
                        rd.mkdirs();
                        startActivity(new Intent(FileTransferActivity.this, FileManagerActivity.class)
                                .putExtra("files_open_dir", rd.getAbsolutePath()));
                    }
                }));
        body.addView(g3);

        body.addView(Ui.header(this, "Activity"));
        logBox = Ui.group(this);
        body.addView(logBox);
        refreshLog();
    }
}
