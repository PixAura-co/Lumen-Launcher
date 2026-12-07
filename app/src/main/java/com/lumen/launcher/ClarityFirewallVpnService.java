package com.lumen.launcher;

import android.annotation.TargetApi;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;

import java.io.IOException;
import java.util.Set;

/**
 * Local null-route firewall. It owns a TUN interface whose routes cover all IPv4 and IPv6 traffic and never
 * reads from it. Nothing is forwarded anywhere: the kernel's small interface queue fills and every further
 * packet is dropped, so nothing leaves the phone and the cellular radio is not woken by background traffic.
 * There is no reader thread, no remote server and no packet inspection, so the idle cost is zero CPU
 * (Android opens the TUN non-blocking, so a read loop would either spin or have to poll on a timer).
 *
 * Per-app exceptions: addDisallowedApplication() exists from API 21, so on Lollipop and newer the apps in the
 * allow-list bypass the tunnel and keep working normally. On API 19 (KitKat) the platform cannot exclude apps
 * from a VPN, so the block is all-or-nothing: Clarity pauses the firewall while Internet/Hotspot is open and
 * resumes it when the user returns to the launcher.
 */
public class ClarityFirewallVpnService extends VpnService {

    static final String ACTION_START = "com.lumen.launcher.FW_START";
    static final String ACTION_STOP = "com.lumen.launcher.FW_STOP";
    static final String ACTION_PAUSE = "com.lumen.launcher.FW_PAUSE";
    static final String ACTION_RESUME = "com.lumen.launcher.FW_RESUME";

    private static volatile boolean running;
    private static volatile boolean paused;

    private ParcelFileDescriptor tun;
    private volatile boolean wantEnabled;

    // ------------------------------------------------------------------ static control API

    /** Non-null when the user still has to approve the VPN permission dialog. */
    static Intent consentIntent(Context c) {
        return VpnService.prepare(c);
    }

    static boolean isRunning() {
        return running && !paused;
    }

    static boolean isPaused() {
        return running && paused;
    }

    static void start(Context c) {
        send(c, ACTION_START);
    }

    static void stop(Context c) {
        send(c, ACTION_STOP);
    }

    /** Temporarily opens the network (API 19 cannot whitelist single apps). */
    static void pause(Context c) {
        if (running) {
            send(c, ACTION_PAUSE);
        }
    }

    static void resume(Context c) {
        if (running) {
            send(c, ACTION_RESUME);
        }
    }

    private static void send(Context c, String action) {
        Intent i = new Intent(c, ClarityFirewallVpnService.class);
        i.setAction(action);
        c.startService(i);
    }

    // ------------------------------------------------------------------ service

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(a)) {
            wantEnabled = false;
            teardown();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_PAUSE.equals(a)) {
            paused = true;
            teardown();
            running = wantEnabled;
            return START_STICKY;
        }
        // START, RESUME or a sticky restart.
        wantEnabled = true;
        paused = false;
        if (tun == null) {
            establish();
        }
        return START_STICKY;
    }

    private void establish() {
        try {
            Builder b = new Builder();
            b.setSession("Lumen Clarity Firewall");
            b.addAddress("10.255.0.2", 32);
            b.addRoute("0.0.0.0", 0);
            try {
                b.addAddress("fd00:255::2", 128);
                b.addRoute("::", 0);
            } catch (Throwable ipv6Unsupported) {
                // IPv4-only is still a full block for IPv4 traffic
            }
            b.setMtu(1500);
            applyAllowList(b);
            Intent cfg = new Intent(this, LauncherSettingsActivity.class);
            b.setConfigureIntent(PendingIntent.getActivity(this, 0, cfg, 0));
            tun = b.establish();
            if (tun == null) {
                // Permission was revoked or never granted.
                wantEnabled = false;
                running = false;
                stopSelf();
                return;
            }
            running = true;
        } catch (Throwable t) {
            running = false;
            teardown();
            stopSelf();
        }
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    private void applyAllowList(Builder b) {
        if (Build.VERSION.SDK_INT < 21) {
            return;
        }
        Set<String> allow = Cfg.set(this, Cfg.FW_ALLOW);
        for (String pkg : allow) {
            try {
                b.addDisallowedApplication(pkg);
            } catch (Throwable notInstalled) {
                // skip stale entries
            }
        }
    }

    private void teardown() {
        ParcelFileDescriptor t = tun;
        tun = null;
        if (t != null) {
            try {
                t.close();
            } catch (IOException ignored) {
                // already closed
            }
        }
        if (!wantEnabled) {
            running = false;
        }
    }

    @Override
    public void onRevoke() {
        wantEnabled = false;
        Cfg.putBool(this, Cfg.FW_ENABLED, false);
        teardown();
        running = false;
        stopSelf();
    }

    @Override
    public void onDestroy() {
        wantEnabled = false;
        teardown();
        running = false;
        paused = false;
        super.onDestroy();
    }
}
