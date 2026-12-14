package com.lumen.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.media.FaceDetector;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/**
 * Convenience face unlock for KitKat, which has no face API for apps. The front camera finds a face, the face is
 * shrunk to a 24x24 normalised greyscale template, and it is compared with the templates saved at enrolment.
 * This is NOT secure: a photo of you can fool it. It only skips the swipe or PIN on the lock screen.
 */
final class FaceUnlock {
    private FaceUnlock() {}

    static final String ENABLED = "face_unlock";
    private static final String KEY = "face_templates2";
    private static final int N = 32;
    private static final float THRESHOLD = 0.56f;
    private static final int BASE = 5;
    private static final int MAX_TEMPLATES = 10;
    private static volatile int token;

    /** Human-readable outcome of the last attempt, shown on the lock screen so a miss is explained. */
    static volatile String status = "";

    interface Result {
        void done(boolean match);
    }

    static boolean enrolled(Context c) {
        return Cfg.str(c, KEY, "").length() > 0;
    }

    static boolean enabled(Context c) {
        return Cfg.bool(c, ENABLED, false) && enrolled(c);
    }

    static void clear(Context c) {
        Cfg.putStr(c, KEY, "");
        Cfg.putBool(c, ENABLED, false);
    }

    static int frontId() {
        int n = Camera.getNumberOfCameras();
        Camera.CameraInfo ci = new Camera.CameraInfo();
        for (int i = 0; i < n; i++) {
            Camera.getCameraInfo(i, ci);
            if (ci.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
                return i;
            }
        }
        return -1;
    }

    /** Turns an NV21 preview frame into an upright, un-mirrored bitmap. */
    static Bitmap frame(byte[] nv21, int w, int h, int orientation) {
        try {
            android.graphics.YuvImage yuv = new android.graphics.YuvImage(nv21, ImageFormat.NV21, w, h, null);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            yuv.compressToJpeg(new Rect(0, 0, w, h), 80, o);
            byte[] j = o.toByteArray();
            BitmapFactory.Options op = new BitmapFactory.Options();
            op.inSampleSize = Math.max(1, w / 320);
            Bitmap b = BitmapFactory.decodeByteArray(j, 0, j.length, op);
            Matrix m = new Matrix();
            m.postRotate(orientation);
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            if ((r.getWidth() & 1) == 1) {
                r = Bitmap.createBitmap(r, 0, 0, r.getWidth() - 1, r.getHeight());
            }
            return r;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Stretches the brightness so a dim or washed-out frame still has detectable contrast. */
    private static Bitmap stretch(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] px = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);
        int[] hist = new int[256];
        int[] gray = new int[px.length];
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            int g = (int) (0.3f * ((p >> 16) & 255) + 0.59f * ((p >> 8) & 255) + 0.11f * (p & 255));
            gray[i] = g;
            hist[g]++;
        }
        int lo = 0;
        int hi = 255;
        int acc = 0;
        int cut = px.length / 50;
        for (int i = 0; i < 256; i++) {
            acc += hist[i];
            if (acc > cut) {
                lo = i;
                break;
            }
        }
        acc = 0;
        for (int i = 255; i >= 0; i--) {
            acc += hist[i];
            if (acc > cut) {
                hi = i;
                break;
            }
        }
        if (hi - lo < 20) {
            hi = Math.min(255, lo + 20);
        }
        for (int i = 0; i < px.length; i++) {
            int g = Math.max(0, Math.min(255, (gray[i] - lo) * 255 / (hi - lo)));
            px[i] = 0xFF000000 | (g << 16) | (g << 8) | g;
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    private static float lum(Bitmap b, float x, float y) {
        int xi = Math.max(0, Math.min(b.getWidth() - 1, Math.round(x)));
        int yi = Math.max(0, Math.min(b.getHeight() - 1, Math.round(y)));
        int p = b.getPixel(xi, yi);
        return 0.3f * ((p >> 16) & 255) + 0.59f * ((p >> 8) & 255) + 0.11f * (p & 255);
    }

    /** Normalised N x N template of the largest face: levelled by the head tilt, lighting removed, centre weighted. */
    static float[] template(Bitmap upright) {
        try {
            Bitmap g = stretch(upright);
            FaceDetector fd = new FaceDetector(g.getWidth(), g.getHeight(), 1);
            FaceDetector.Face[] faces = new FaceDetector.Face[1];
            if (fd.findFaces(g, faces) < 1 || faces[0] == null || faces[0].confidence() < 0.35f) {
                return null;
            }
            PointF mid = new PointF();
            faces[0].getMidPoint(mid);
            float ed = faces[0].eyesDistance();
            if (ed < 8) {
                return null;
            }
            float tilt = (float) Math.toRadians(faces[0].pose(FaceDetector.Face.EULER_Z));
            float cs = (float) Math.cos(tilt);
            float sn = (float) Math.sin(tilt);
            float half = ed * 1.45f;
            float cx = mid.x;
            float cy = mid.y + half * 0.15f;
            float hw = half;
            float hh = half * 1.05f;
            float[] v = new float[N * N];
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    float acc = 0;
                    for (int sy = 0; sy < 2; sy++) {
                        for (int sx = 0; sx < 2; sx++) {
                            float u = ((x + 0.25f + 0.5f * sx) / N - 0.5f) * 2f * hw;
                            float vv = ((y + 0.25f + 0.5f * sy) / N - 0.5f) * 2f * hh;
                            acc += lum(g, cx + u * cs - vv * sn, cy + u * sn + vv * cs);
                        }
                    }
                    v[y * N + x] = acc / 4f;
                }
            }
            // remove slow lighting gradients: subtract a blurred copy
            float[] hp = new float[v.length];
            int r = 4;
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    float sum = 0;
                    int n = 0;
                    for (int yy = Math.max(0, y - r); yy <= Math.min(N - 1, y + r); yy++) {
                        for (int xx = Math.max(0, x - r); xx <= Math.min(N - 1, x + r); xx++) {
                            sum += v[yy * N + xx];
                            n++;
                        }
                    }
                    hp[y * N + x] = v[y * N + x] - sum / n;
                }
            }
            // centre weighting keeps hair and background out of the comparison
            float var = 0;
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    float dx = (x + 0.5f) / N - 0.5f;
                    float dy = (y + 0.5f) / N - 0.5f;
                    hp[y * N + x] *= (float) Math.exp(-(dx * dx + dy * dy) * 4.0);
                    var += hp[y * N + x] * hp[y * N + x];
                }
            }
            float sd = (float) Math.sqrt(var / hp.length);
            if (sd < 0.5f) {
                return null;
            }
            for (int i = 0; i < hp.length; i++) {
                hp[i] /= sd;
            }
            return hp;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Similarity of two templates, tolerating a one-cell shift in any direction. */
    private static float corr(float[] a, float[] b) {
        float best = -1f;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                float s = 0;
                int cnt = 0;
                for (int y = Math.max(0, -dy); y < Math.min(N, N - dy); y++) {
                    for (int x = Math.max(0, -dx); x < Math.min(N, N - dx); x++) {
                        s += a[y * N + x] * b[(y + dy) * N + (x + dx)];
                        cnt++;
                    }
                }
                s /= cnt;
                if (s > best) {
                    best = s;
                }
            }
        }
        return best;
    }

    /** Average of the two best template matches, so one odd template cannot carry a bad match. */
    private static float score(float[] t, java.util.List<float[]> mine) {
        float b1 = -1f;
        float b2 = -1f;
        for (float[] m : mine) {
            float sc = corr(t, m);
            if (sc > b1) {
                b2 = b1;
                b1 = sc;
            } else if (sc > b2) {
                b2 = sc;
            }
        }
        return mine.size() > 1 ? (b1 + b2) / 2f : b1;
    }

    /** Stops an attempt in progress (screen turned off, lock screen left). */
    static void cancel() {
        token++;
    }

    static void save(Context c, java.util.List<float[]> list) {
        StringBuilder sb = new StringBuilder();
        for (float[] t : list) {
            ByteBuffer bb = ByteBuffer.allocate(t.length * 4);
            for (float f : t) {
                bb.putFloat(f);
            }
            if (sb.length() > 0) {
                sb.append('|');
            }
            sb.append(Base64.encodeToString(bb.array(), Base64.NO_WRAP));
        }
        Cfg.putStr(c, KEY, sb.toString());
    }

    private static java.util.List<float[]> load(Context c) {
        java.util.List<float[]> out = new java.util.ArrayList<float[]>();
        String raw = Cfg.str(c, KEY, "");
        if (raw.length() == 0) {
            return out;
        }
        for (String part : raw.split("\\|")) {
            try {
                ByteBuffer bb = ByteBuffer.wrap(Base64.decode(part, Base64.NO_WRAP));
                float[] f = new float[N * N];
                for (int i = 0; i < f.length; i++) {
                    f[i] = bb.getFloat();
                }
                out.add(f);
            } catch (Throwable ignored) {
                // skip a damaged template
            }
        }
        return out;
    }

    /** Opens the front camera without a visible preview and tries for about nine seconds. */
    static void verify(final Context c, final Result cb) {
        final Handler ui = new Handler(Looper.getMainLooper());
        final java.util.List<float[]> mine = load(c);
        final int id = frontId();
        if (mine.isEmpty() || id < 0) {
            status = id < 0 ? "No front camera" : "Face Unlock needs to be set up again";
            cb.done(false);
            return;
        }
        final Camera cam;
        try {
            cam = Camera.open(id);
        } catch (Throwable t) {
            status = "Camera busy or permission missing";
            cb.done(false);
            return;
        }
        final int mine0 = ++token;
        final Camera.CameraInfo ci = new Camera.CameraInfo();
        Camera.getCameraInfo(id, ci);
        final boolean[] finished = {false};
        final int[] tries = {0};
        final int[] frames = {0};
        final long[] last = {0};
        final float[] bestScore = {-1f};
        final int[] soft = {0};
        
        final float[][] keep = {null};
        status = "";
        final Runnable stop = new Runnable() {
            @Override public void run() {
                try {
                    cam.setPreviewCallback(null);
                    cam.stopPreview();
                    cam.release();
                } catch (Throwable ignored) {
                    // already released
                }
            }
        };
        try {
            Camera.Parameters p = cam.getParameters();
            Camera.Size best = p.getPreviewSize();
            for (Camera.Size s : p.getSupportedPreviewSizes()) {
                if (s.width <= 700 && s.width > best.width || best.width > 700 && s.width < best.width) {
                    best = s;
                }
            }
            p.setPreviewSize(best.width, best.height);
            try {
                java.util.List<String> fm = p.getSupportedFocusModes();
                if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                }
                int maxE = p.getMaxExposureCompensation();
                if (maxE > 0) {
                    p.setExposureCompensation(Math.max(1, maxE / 2));
                }
            } catch (Throwable ignored) {
                // optional tuning
            }
            cam.setParameters(p);
            final int pw = best.width;
            final int ph = best.height;
            cam.setPreviewTexture(new SurfaceTexture(11));
            cam.setPreviewCallback(new Camera.PreviewCallback() {
                @Override public void onPreviewFrame(byte[] data, Camera camera) {
                    long now = System.currentTimeMillis();
                    if (finished[0]) {
                        return;
                    }
                    if (mine0 != token) {
                        finished[0] = true;
                        stop.run();
                        return;
                    }
                    frames[0]++;
                    if (frames[0] < 4 || now - last[0] < 350) {
                        return; // the first frames are dark while exposure settles
                    }
                    last[0] = now;
                    Bitmap up = frame(data, pw, ph, ci.orientation);
                    if (up == null) {
                        return;
                    }
                    float[] t = template(up);
                    tries[0]++;
                    boolean hit = false;
                    if (t != null) {
                        float sc = score(t, mine);
                        if (sc > bestScore[0]) {
                            bestScore[0] = sc;
                            keep[0] = t;
                        }
                        if (sc >= THRESHOLD) {
                            hit = true;
                        } else if (sc >= THRESHOLD - 0.07f && ++soft[0] >= 2) {
                            hit = true;
                        }
                    }
                    status = bestScore[0] < 0 ? "No face seen. Hold the phone at eye level" : "Face not matched (" + Math.round(bestScore[0] * 100) + "%, need " + Math.round(THRESHOLD * 100) + "%)";
                    if (hit || tries[0] >= 18) {
                        finished[0] = true;
                        final boolean res = hit;
                        if (hit && keep[0] != null && bestScore[0] >= THRESHOLD + 0.06f && bestScore[0] < 0.93f) {
                            learn(c, keep[0]);
                        }
                        stop.run();
                        ui.post(new Runnable() {
                            @Override public void run() {
                                cb.done(res);
                            }
                        });
                    }
                }
            });
            cam.startPreview();
            ui.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!finished[0]) {
                        finished[0] = true;
                        stop.run();
                        cb.done(false);
                    }
                }
            }, 9000);
        } catch (Throwable t) {
            stop.run();
            cb.done(false);
        }
    }

    /** A confident unlock adds that look as a template, so lighting and haircut changes are learned over time. */
    private static void learn(Context c, float[] t) {
        try {
            java.util.List<float[]> l = load(c);
            l.add(t);
            while (l.size() > MAX_TEMPLATES) {
                l.remove(BASE);
            }
            save(c, l);
        } catch (Throwable ignored) {
            // learning is optional
        }
    }
}
