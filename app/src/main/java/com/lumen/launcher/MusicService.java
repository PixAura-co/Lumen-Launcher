package com.lumen.launcher;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.os.IBinder;

/** Keeps music playing in the background with a notification (previous, play/pause, next). */
public class MusicService extends Service {
    static final String PLAY = "com.lumen.launcher.MUSIC_PLAY";
    static final String NEXT = "com.lumen.launcher.MUSIC_NEXT";
    static final String PREV = "com.lumen.launcher.MUSIC_PREV";
    static final String STOP = "com.lumen.launcher.MUSIC_STOP";
    private static final int NID = 7001;
    private Bitmap art;
    private String artFor = "";
    private boolean fg;
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (MusicPlayer.I.playing) {
                MusicPlayer.I.toggle();
            }
        }
    };
    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int f) {
            if ((f == AudioManager.AUDIOFOCUS_LOSS || f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) && MusicPlayer.I.playing) {
                MusicPlayer.I.toggle();
            }
        }
    };

    static void start(Context c) {
        MusicPlayer.I.app = c.getApplicationContext();
        c.startService(new Intent(c, MusicService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        MusicPlayer.I.app = getApplicationContext();
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        ((AudioManager) getSystemService(AUDIO_SERVICE)).requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        MusicPlayer.I.listener = new MusicPlayer.Listener() {
            @Override public void onChange() {
                update();
            }
        };
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (PLAY.equals(a)) {
            MusicPlayer.I.toggle();
        } else if (NEXT.equals(a)) {
            MusicPlayer.I.next(false);
        } else if (PREV.equals(a)) {
            MusicPlayer.I.prev();
        } else if (STOP.equals(a)) {
            MusicPlayer.I.stopAll();
            stopForeground(true);
            fg = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        update();
        return START_NOT_STICKY;
    }

    private PendingIntent act(String a, int code) {
        return PendingIntent.getService(this, code, new Intent(this, MusicService.class).setAction(a), PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void update() {
        final MusicTrack t = MusicPlayer.I.current();
        if (t == null) {
            return;
        }
        if (t.art != null && !t.art.equals(artFor)) {
            artFor = t.art;
            art = null;
            new Thread(new Runnable() {
                @Override public void run() {
                    Bitmap b = MusicNet.bitmap(MusicService.this, t.art);
                    if (b != null && t.art.equals(artFor)) {
                        art = b;
                        update();
                    }
                }
            }).start();
        }
        boolean playing = MusicPlayer.I.playing;
        Notification.Builder b = new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_media_play);
        b.setContentTitle(t.title);
        b.setContentText(t.artist.length() == 0 ? "Lumen Music" : t.artist);
        if (art != null) {
            b.setLargeIcon(art);
        }
        b.setOngoing(playing);
        b.setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MusicPlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT));
        b.addAction(android.R.drawable.ic_media_previous, "Previous", act(PREV, 1));
        b.addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, playing ? "Pause" : "Play", act(PLAY, 2));
        b.addAction(android.R.drawable.ic_media_next, "Next", act(NEXT, 3));
        b.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close", act(STOP, 4));
        Notification n = b.build();
        if (playing && !fg) {
            startForeground(NID, n);
            fg = true;
        } else if (!playing && fg) {
            stopForeground(false);
            fg = false;
            ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NID, n);
        } else {
            ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NID, n);
        }
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(noisy);
        } catch (Throwable ignored) {
            // not registered
        }
        ((AudioManager) getSystemService(AUDIO_SERVICE)).abandonAudioFocus(focus);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
