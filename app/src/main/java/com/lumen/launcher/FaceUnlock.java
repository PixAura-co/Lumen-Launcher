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
    private static final String KEY = "face_templates";
    private static final int N = 24;
    private static final float THRESHOLD = 0.62f;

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

    /** Normalised 24x24 template of the largest face, or null when there is no face. */
    static float[] template(Bitmap upright) {
        try {
            Bitmap f565 = upright.copy(Bitmap.Config.RGB_565, false);
            FaceDetector fd = new FaceDetector(f565.getWidth(), f565.getHeight(), 1);
            FaceDetector.Face[] faces = new FaceDetector.Face[1];
            if (fd.findFaces(f565, faces) < 1 || faces[0] == null || faces[0].confidence() < 0.4f) {
                return null;
            }
            PointF mid = new PointF();
            faces[0].getMidPoint(mid);
            float ed = faces[0].eyesDistance();
            float half = ed * 1.45f;
            int l = Math.max(0, Math.round(mid.x - half));
            int t = Math.max(0, Math.round(mid.y - half * 0.9f));
            int r = Math.min(upright.getWidth(), Math.round(mid.x + half));
            int b = Math.min(upright.getHeight(), Math.round(mid.y + half * 1.2f));
            if (r - l < 16 || b - t < 16) {
                return null;
            }
            Bitmap crop = Bitmap.createBitmap(upright, l, t, r - l, b - t);
            Bitmap sm = Bitmap.createScaledBitmap(crop, N, N, true);
            float[] v = new float[N * N];
            float mean = 0;
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    int p = sm.getPixel(x, y);
                    float g = 0.3f * ((p >> 16) & 255) + 0.59f * ((p >> 8) & 255) + 0.11f * (p & 255);
                    v[y * N + x] = g;
                    mean += g;
                }
            }
            mean /= v.length;
            float var = 0;
            for (int i = 0; i < v.length; i++) {
                v[i] -= mean;
                var += v[i] * v[i];
            }
            float sd = (float) Math.sqrt(var / v.length);
            if (sd < 3f) {
                return null;
            }
            for (int i = 0; i < v.length; i++) {
                v[i] /= sd;
            }
            return v;
        } catch (Throwable t) {
            return null;
        }
    }

    private static float corr(float[] a, float[] b) {
        float s = 0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * b[i];
        }
        return s / a.length;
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

    /** Opens the front camera without a visible preview and tries for about five seconds. */
    static void verify(final Context c, final Result cb) {
        final Handler ui = new Handler(Looper.getMainLooper());
        final java.util.List<float[]> mine = load(c);
        final int id = frontId();
        if (mine.isEmpty() || id < 0) {
            status = id < 0 ? "No front camera" : "Face Unlock is not set up";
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
        final Camera.CameraInfo ci = new Camera.CameraInfo();
        Camera.getCameraInfo(id, ci);
        final boolean[] finished = {false};
        final int[] tries = {0};
        final long[] last = {0};
        final float[] bestScore = {-1f};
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
            cam.setParameters(p);
            final int pw = best.width;
            final int ph = best.height;
            cam.setPreviewTexture(new SurfaceTexture(11));
            cam.setPreviewCallback(new Camera.PreviewCallback() {
                @Override public void onPreviewFrame(byte[] data, Camera camera) {
                    long now = System.currentTimeMillis();
                    if (finished[0] || now - last[0] < 450) {
                        return;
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
                        for (float[] m : mine) {
                            float sc = corr(t, m);
                            if (sc > bestScore[0]) bestScore[0] = sc;
                            if (sc >= THRESHOLD) {
                                hit = true;
                            }
                        }
                    }
                    status = bestScore[0] < 0 ? "No face seen. Hold the phone at eye level" : "Face not matched (" + Math.round(bestScore[0] * 100) + "%, need " + Math.round(THRESHOLD * 100) + "%)";
                    if (hit || tries[0] >= 14) {
                        finished[0] = true;
                        final boolean res = hit;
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
            }, 8000);
        } catch (Throwable t) {
            stop.run();
            cb.done(false);
        }
    }
}
