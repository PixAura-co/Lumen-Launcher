package com.lumen.launcher;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Lumen Music engine. Decodes with MediaCodec and plays through AudioTrack so the speed can be changed on
 * Android 4.4 (MediaPlayer cannot). Speed works like a record player: slower is lower, faster is higher.
 */
final class MusicPlayer {
    interface Listener {
        void onChange();
    }

    static final MusicPlayer I = new MusicPlayer();

    final List<MusicTrack> queue = new ArrayList<MusicTrack>();
    int index = -1;
    volatile boolean playing;
    volatile boolean loading;
    volatile String error = "";
    volatile int loadPct;
    volatile long posMs;
    volatile long durMs;
    float speed = 1f;
    boolean shuffle;
    int repeat; // 0 off, 1 all, 2 one
    long sleepAt;
    Listener listener;
    Context app;

    private volatile Thread thread;
    private volatile boolean stop;
    private volatile boolean paused;
    private volatile long seekMs = -1;
    private volatile AudioTrack track;
    private int sampleRate = 44100;
    private final Random rnd = new Random();

    private MusicPlayer() {}

    MusicTrack current() {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    private void changed() {
        Listener l = listener;
        if (l != null) {
            l.onChange();
        }
    }

    void setQueue(List<MusicTrack> l, int start) {
        queue.clear();
        queue.addAll(l);
        play(start);
    }

    void play(int i) {
        if (i < 0 || i >= queue.size()) {
            return;
        }
        index = i;
        final MusicTrack t = queue.get(i);
        halt();
        error = "";
        posMs = 0;
        durMs = t.durationMs;
        loading = true;
        playing = false;
        loadPct = 0;
        stop = false;
        paused = false;
        changed();
        final int mine = i;
        thread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String src = t.path;
                    if (t.online) {
                        File f = MusicNet.fetch(app, t, false, new MusicNet.ProgressCb() {
                            @Override public void progress(int p) {
                                loadPct = p;
                            }
                        });
                        src = f.getAbsolutePath();
                    }
                    if (stop) {
                        return;
                    }
                    decode(src);
                } catch (Throwable e) {
                    if (!stop) {
                        error = "Could not play this song";
                    }
                }
                loading = false;
                playing = false;
                boolean natural = !stop;
                changed();
                if (natural && error.length() == 0 && index == mine) {
                    next(true);
                }
            }
        }, "lumen-music");
        thread.start();
    }

    private void halt() {
        stop = true;
        paused = false;
        Thread t = thread;
        if (t != null && t != Thread.currentThread()) {
            synchronized (this) {
                notifyAll();
            }
            try {
                t.join(2000);
            } catch (InterruptedException ignored) {
                // moving on
            }
        }
        thread = null;
    }

    void toggle() {
        if (current() == null) {
            return;
        }
        if (thread == null || !thread.isAlive()) {
            play(index);
            return;
        }
        paused = !paused;
        playing = !paused;
        synchronized (this) {
            notifyAll();
        }
        changed();
    }

    void next(boolean auto) {
        if (queue.isEmpty()) {
            return;
        }
        if (auto && repeat == 2) {
            play(index);
            return;
        }
        int n;
        if (shuffle && queue.size() > 1) {
            do {
                n = rnd.nextInt(queue.size());
            } while (n == index);
        } else {
            n = index + 1;
            if (n >= queue.size()) {
                if (repeat == 0 && auto) {
                    return;
                }
                n = 0;
            }
        }
        play(n);
    }

    void prev() {
        if (posMs > 3000) {
            seek(0);
            return;
        }
        play(index - 1 < 0 ? queue.size() - 1 : index - 1);
    }

    void seek(long ms) {
        seekMs = Math.max(0, ms);
        posMs = seekMs;
    }

    void setSpeed(float s) {
        speed = Math.max(0.5f, Math.min(2f, s));
        applyRate();
        changed();
    }

    private void applyRate() {
        AudioTrack t = track;
        if (t != null) {
            try {
                t.setPlaybackRate((int) (sampleRate * speed));
            } catch (Throwable ignored) {
                // rate refused
            }
        }
    }

    void stopAll() {
        halt();
        playing = false;
        loading = false;
        changed();
    }

    private void decode(String path) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        AudioTrack tr = null;
        try {
            ex.setDataSource(path);
            int ti = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    ti = i;
                    fmt = f;
                    break;
                }
            }
            if (ti < 0) {
                throw new Exception("no audio");
            }
            ex.selectTrack(ti);
            if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                durMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L;
            }
            sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();
            int chCfg = ch == 1 ? AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
            int min = AudioTrack.getMinBufferSize(sampleRate, chCfg, AudioFormat.ENCODING_PCM_16BIT);
            tr = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate, chCfg, AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 4, 32768), AudioTrack.MODE_STREAM);
            track = tr;
            applyRate();
            tr.play();
            loading = false;
            playing = true;
            changed();
            ByteBuffer[] in = codec.getInputBuffers();
            ByteBuffer[] out = codec.getOutputBuffers();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inEos = false;
            long lastPush = 0;
            while (!stop) {
                if (seekMs >= 0) {
                    long s = seekMs;
                    seekMs = -1;
                    ex.seekTo(s * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                    codec.flush();
                    tr.pause();
                    tr.flush();
                    if (!paused) {
                        tr.play();
                    }
                    inEos = false;
                    posMs = s;
                }
                if (paused) {
                    tr.pause();
                    synchronized (this) {
                        while (paused && !stop && seekMs < 0) {
                            try {
                                wait(300);
                            } catch (InterruptedException ignored) {
                                // loop again
                            }
                        }
                    }
                    if (stop) {
                        break;
                    }
                    tr.play();
                    continue;
                }
                if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
                    sleepAt = 0;
                    stop = true;
                    break;
                }
                if (!inEos) {
                    int ii = codec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        int n = ex.readSampleData(in[ii], 0);
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inEos = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10000);
                if (oi >= 0) {
                    if (info.size > 0) {
                        byte[] chunk = new byte[info.size];
                        ByteBuffer ob = out[oi];
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob.get(chunk);
                        tr.write(chunk, 0, chunk.length);
                        posMs = info.presentationTimeUs / 1000L;
                        long now = System.currentTimeMillis();
                        if (now - lastPush > 400) {
                            lastPush = now;
                            changed();
                        }
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break;
                    }
                } else if (oi == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) {
                    out = codec.getOutputBuffers();
                }
            }
            if (!stop) {
                tr.stop();
            }
        } finally {
            track = null;
            try {
                if (tr != null) {
                    tr.release();
                }
            } catch (Throwable ignored) {
                // released
            }
            try {
                if (codec != null) {
                    codec.stop();
                    codec.release();
                }
            } catch (Throwable ignored) {
                // released
            }
            ex.release();
        }
    }
}
