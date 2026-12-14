package com.lumen.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.media.CamcorderProfile;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Lumen Camera: photo and video, front and back, flash, timer, grid and tap to focus. */
public class LumenCameraActivity extends Activity implements TextureView.SurfaceTextureListener {
    private final Handler main = new Handler(Looper.getMainLooper());
    private Camera cam;
    private Camera.CameraInfo info = new Camera.CameraInfo();
    private int camId = -1;
    private TextureView tv;
    private SurfaceTexture surface;
    private FrameLayout stage;
    private TextView flashBtn;
    private TextView timerBtn;
    private TextView modeBtn;
    private TextView hint;
    private TextView shutter;
    private ImageView thumb;
    private MediaRecorder rec;
    private boolean recording;
    private boolean video;
    private boolean busy;
    private int flash;
    private int timer;
    private long recStart;
    private String lastPath;
    private int pw;
    private int ph;
    private final Runnable recTick = new Runnable() {
        @Override public void run() {
            if (recording) {
                long s = (SystemClock.elapsedRealtime() - recStart) / 1000;
                hint.setText("● " + (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60));
                main.postDelayed(this, 500);
            }
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        flash = Integer.parseInt(Cfg.str(this, "cam_flash", "0"));
        timer = Integer.parseInt(Cfg.str(this, "cam_timer", "0"));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        int sw = Insets.screen(this).x;
        int pvH = sw * 4 / 3;
        stage = new FrameLayout(this);
        tv = new TextureView(this);
        tv.setSurfaceTextureListener(this);
        stage.addView(tv, new FrameLayout.LayoutParams(sw, pvH));
        stage.addView(new Grid(this), new FrameLayout.LayoutParams(sw, pvH));
        stage.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_UP && cam != null && !recording) {
                    try {
                        cam.autoFocus(null);
                    } catch (Throwable ignored) {
                        // no autofocus
                    }
                }
                return true;
            }
        });
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(sw, pvH, Gravity.TOP);
        sl.topMargin = Insets.statusBar(this) + Cfg.dp(this, 44);
        root.addView(stage, sl);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Cfg.dp(this, 8), Insets.statusBar(this), Cfg.dp(this, 8), 0);
        TextView close = barText("Close");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finish();
            }
        });
        top.addView(close, new LinearLayout.LayoutParams(0, Cfg.dp(this, 44), 1f));
        flashBtn = barText("");
        flashBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                flash = (flash + 1) % 3;
                Cfg.putStr(LumenCameraActivity.this, "cam_flash", String.valueOf(flash));
                applyFlash();
            }
        });
        top.addView(flashBtn, new LinearLayout.LayoutParams(0, Cfg.dp(this, 44), 1f));
        timerBtn = barText("");
        timerBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                timer = timer == 0 ? 3 : timer == 3 ? 10 : 0;
                Cfg.putStr(LumenCameraActivity.this, "cam_timer", String.valueOf(timer));
                label();
            }
        });
        top.addView(timerBtn, new LinearLayout.LayoutParams(0, Cfg.dp(this, 44), 1f));
        TextView set = barText("Settings");
        set.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LumenCameraActivity.this, CameraSettingsActivity.class));
            }
        });
        top.addView(set, new LinearLayout.LayoutParams(0, Cfg.dp(this, 44), 1f));
        root.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        hint = Ui.text(this, "", 16, 0xFFFFFFFF);
        hint.setGravity(Gravity.CENTER);
        hint.setShadowLayer(4, 0, 1, 0xFF000000);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        hl.topMargin = Insets.statusBar(this) + Cfg.dp(this, 52);
        root.addView(hint, hl);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(Cfg.dp(this, 16), 0, Cfg.dp(this, 16), Insets.navBar(this) + Cfg.dp(this, 12));
        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(Ui.rounded(0x33FFFFFF, Cfg.dp(this, 10)));
        thumb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LumenCameraActivity.this, GalleryActivity.class));
            }
        });
        bottom.addView(thumb, new LinearLayout.LayoutParams(Cfg.dp(this, 52), Cfg.dp(this, 52)));
        View sp1 = new View(this);
        bottom.addView(sp1, new LinearLayout.LayoutParams(0, 1, 1f));
        shutter = Ui.text(this, "", 14, 0xFFFFFFFF);
        shutter.setGravity(Gravity.CENTER);
        shutter.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                shutterTap();
            }
        });
        bottom.addView(shutter, new LinearLayout.LayoutParams(Cfg.dp(this, 76), Cfg.dp(this, 76)));
        View sp2 = new View(this);
        bottom.addView(sp2, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView flip = Ui.text(this, "Flip", 15, 0xFFFFFFFF);
        flip.setGravity(Gravity.CENTER);
        flip.setBackground(Ui.rounded(0x33FFFFFF, Cfg.dp(this, 26)));
        flip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (recording || busy) {
                    return;
                }
                camId = (camId + 1) % Camera.getNumberOfCameras();
                reopen();
            }
        });
        bottom.addView(flip, new LinearLayout.LayoutParams(Cfg.dp(this, 52), Cfg.dp(this, 52)));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(bottom, bl);

        modeBtn = Ui.text(this, "", 15, 0xFFFFFFFF);
        modeBtn.setGravity(Gravity.CENTER);
        modeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!recording) {
                    video = !video;
                    label();
                }
            }
        });
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Cfg.dp(this, 36), Gravity.BOTTOM);
        ml.bottomMargin = Insets.navBar(this) + Cfg.dp(this, 100);
        root.addView(modeBtn, ml);
        setContentView(root);
        label();
        refreshThumb();
    }

    private TextView barText(String t) {
        TextView v = Ui.text(this, t, 14, 0xFFFFFFFF);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private void label() {
        flashBtn.setText(flash == 0 ? "Flash off" : flash == 1 ? "Flash on" : "Flash auto");
        timerBtn.setText(timer == 0 ? "Timer off" : "Timer " + timer + "s");
        modeBtn.setText(video ? "PHOTO   [ VIDEO ]" : "[ PHOTO ]   VIDEO");
        shutter.setBackground(Ui.rounded(video ? 0xFFFF3B30 : 0xFFFFFFFF, Cfg.dp(this, 38)));
        shutter.setText(recording ? "Stop" : "");
        shutter.setTextColor(0xFFFFFFFF);
    }

    /** Draws the rule-of-thirds grid when it is switched on. */
    private final class Grid extends View {
        private final Paint p = new Paint();

        Grid(android.content.Context c) {
            super(c);
            p.setColor(0x66FFFFFF);
            p.setStrokeWidth(1.5f);
        }

        @Override protected void onDraw(Canvas c) {
            if (!Cfg.bool(LumenCameraActivity.this, "cam_grid", true)) {
                return;
            }
            float w = getWidth();
            float h = getHeight();
            for (int i = 1; i < 3; i++) {
                c.drawLine(w * i / 3f, 0, w * i / 3f, h, p);
                c.drawLine(0, h * i / 3f, w, h * i / 3f, p);
            }
        }
    }

    // ------------------------------------------------------------ camera

    @Override
    protected void onResume() {
        super.onResume();
        if (surface != null && cam == null) {
            open();
        }
        stage.getChildAt(1).invalidate();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (recording) {
            stopVideo();
        }
        release();
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        surface = st;
        open();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
        release();
        surface = null;
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }

    private void reopen() {
        release();
        open();
    }

    private void open() {
        if (cam != null || surface == null) {
            return;
        }
        try {
            if (camId < 0) {
                camId = 0;
                for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
                    Camera.getCameraInfo(i, info);
                    if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) {
                        camId = i;
                        break;
                    }
                }
            }
            Camera.getCameraInfo(camId, info);
            cam = Camera.open(camId);
            Camera.Parameters p = cam.getParameters();
            float target = 4f / 3f;
            Camera.Size best = null;
            for (Camera.Size s : p.getSupportedPreviewSizes()) {
                if (Math.abs(s.width / (float) s.height - target) < 0.05f && s.width <= 1280 && (best == null || s.width > best.width)) {
                    best = s;
                }
            }
            if (best == null) {
                best = p.getPreviewSize();
            }
            p.setPreviewSize(best.width, best.height);
            pw = best.width;
            ph = best.height;
            Camera.Size pic = null;
            long cap = Cfg.str(this, "cam_quality", "high").equals("high") ? 9000000L : 3200000L;
            for (Camera.Size s : p.getSupportedPictureSizes()) {
                long px = (long) s.width * s.height;
                if (Math.abs(s.width / (float) s.height - target) < 0.05f && px <= cap && (pic == null || px > (long) pic.width * pic.height)) {
                    pic = s;
                }
            }
            if (pic != null) {
                p.setPictureSize(pic.width, pic.height);
            }
            p.setJpegQuality(92);
            List<String> fm = p.getSupportedFocusModes();
            if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            int deg = (info.orientation + (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT ? 0 : 0)) % 360;
            p.setRotation(deg);
            cam.setParameters(p);
            int disp = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT ? (360 - info.orientation) % 360 : info.orientation;
            cam.setDisplayOrientation(disp == 270 || disp == 90 || disp == 0 || disp == 180 ? disp : 90);
            cam.setPreviewTexture(surface);
            cam.startPreview();
            applyFlash();
        } catch (Throwable t) {
            release();
            hint.setText("Camera unavailable");
        }
    }

    private void applyFlash() {
        label();
        if (cam == null) {
            return;
        }
        try {
            Camera.Parameters p = cam.getParameters();
            List<String> fl = p.getSupportedFlashModes();
            if (fl == null) {
                return;
            }
            String m = video ? (flash == 1 ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF)
                    : flash == 0 ? Camera.Parameters.FLASH_MODE_OFF : flash == 1 ? Camera.Parameters.FLASH_MODE_ON : Camera.Parameters.FLASH_MODE_AUTO;
            if (fl.contains(m)) {
                p.setFlashMode(m);
                cam.setParameters(p);
            }
        } catch (Throwable ignored) {
            // no flash on this camera
        }
    }

    private void release() {
        try {
            if (cam != null) {
                cam.stopPreview();
                cam.release();
            }
        } catch (Throwable ignored) {
            // already released
        }
        cam = null;
    }

    // ------------------------------------------------------------ capture

    private File outFile(boolean vid) {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera");
        dir.mkdirs();
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        return new File(dir, (vid ? "VID_" : "IMG_") + stamp + (vid ? ".mp4" : ".jpg"));
    }

    private void shutterTap() {
        if (cam == null || busy) {
            return;
        }
        if (video) {
            if (recording) {
                stopVideo();
            } else {
                countdown(new Runnable() {
                    @Override public void run() {
                        startVideo();
                    }
                });
            }
        } else {
            countdown(new Runnable() {
                @Override public void run() {
                    photo();
                }
            });
        }
    }

    private void countdown(final Runnable then) {
        if (timer == 0) {
            then.run();
            return;
        }
        busy = true;
        tick(timer, then);
    }

    private void tick(final int left, final Runnable then) {
        if (left == 0) {
            hint.setText("");
            busy = false;
            then.run();
            return;
        }
        hint.setText(String.valueOf(left));
        hint.setTextSize(40);
        main.postDelayed(new Runnable() {
            @Override public void run() {
                hint.setTextSize(16);
                tick(left - 1, then);
            }
        }, 1000);
    }

    private void photo() {
        if (cam == null) {
            return;
        }
        busy = true;
        try {
            cam.takePicture(Cfg.bool(this, "cam_sound", true) ? new Camera.ShutterCallback() {
                @Override public void onShutter() {
                }
            } : null, null, new Camera.PictureCallback() {
                @Override public void onPictureTaken(final byte[] data, Camera c) {
                    final File f = outFile(false);
                    new Thread(new Runnable() {
                        @Override public void run() {
                            try {
                                FileOutputStream o = new FileOutputStream(f);
                                o.write(data);
                                o.close();
                                MediaScannerConnection.scanFile(LumenCameraActivity.this, new String[]{f.getAbsolutePath()}, null, null);
                                lastPath = f.getAbsolutePath();
                            } catch (Throwable t) {
                                lastPath = null;
                            }
                            main.post(new Runnable() {
                                @Override public void run() {
                                    busy = false;
                                    if (lastPath == null) {
                                        Ui.toast(LumenCameraActivity.this, "Could not save the photo");
                                    }
                                    refreshThumb();
                                    try {
                                        if (cam != null) {
                                            cam.startPreview();
                                        }
                                    } catch (Throwable ignored) {
                                        // preview stopped
                                    }
                                }
                            });
                        }
                    }).start();
                }
            });
        } catch (Throwable t) {
            busy = false;
            Ui.toast(this, "Could not take the photo");
        }
    }

    private void startVideo() {
        try {
            cam.unlock();
            rec = new MediaRecorder();
            rec.setCamera(cam);
            rec.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
            rec.setVideoSource(MediaRecorder.VideoSource.CAMERA);
            CamcorderProfile pr = null;
            int[] qs = Cfg.str(this, "cam_vq", "720").equals("720") ? new int[]{CamcorderProfile.QUALITY_720P, CamcorderProfile.QUALITY_480P, CamcorderProfile.QUALITY_HIGH}
                    : new int[]{CamcorderProfile.QUALITY_480P, CamcorderProfile.QUALITY_HIGH};
            for (int q : qs) {
                if (CamcorderProfile.hasProfile(camId, q)) {
                    pr = CamcorderProfile.get(camId, q);
                    break;
                }
            }
            if (pr == null) {
                pr = CamcorderProfile.get(camId, CamcorderProfile.QUALITY_LOW);
            }
            rec.setProfile(pr);
            File f = outFile(true);
            lastPath = f.getAbsolutePath();
            rec.setOutputFile(lastPath);
            rec.setOrientationHint(info.orientation);
            rec.setPreviewDisplay(new Surface(surface));
            rec.prepare();
            rec.start();
            recording = true;
            recStart = SystemClock.elapsedRealtime();
            label();
            main.post(recTick);
        } catch (Throwable t) {
            killRecorder();
            recording = false;
            lastPath = null;
            Ui.toast(this, "Could not start recording");
            try {
                cam.lock();
            } catch (Throwable ignored) {
                // camera gone
            }
            label();
        }
    }

    private void killRecorder() {
        try {
            if (rec != null) {
                rec.reset();
                rec.release();
            }
        } catch (Throwable ignored) {
            // released
        }
        rec = null;
    }

    private void stopVideo() {
        boolean ok = true;
        try {
            rec.stop();
        } catch (Throwable t) {
            ok = false;
        }
        killRecorder();
        recording = false;
        try {
            cam.lock();
        } catch (Throwable ignored) {
            // camera gone
        }
        hint.setText("");
        if (ok && lastPath != null) {
            MediaScannerConnection.scanFile(this, new String[]{lastPath}, null, null);
        } else {
            Ui.toast(this, "Recording was too short");
        }
        label();
        refreshThumb();
        try {
            if (cam != null) {
                cam.startPreview();
            }
        } catch (Throwable ignored) {
            // preview stopped
        }
    }

    private void refreshThumb() {
        new Thread(new Runnable() {
            @Override public void run() {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera");
                File[] fs = dir.listFiles();
                File newest = null;
                if (fs != null) {
                    for (File f : fs) {
                        if (newest == null || f.lastModified() > newest.lastModified()) {
                            newest = f;
                        }
                    }
                }
                Bitmap b = null;
                try {
                    if (newest != null && newest.getName().endsWith(".jpg")) {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inSampleSize = 16;
                        o.inPreferredConfig = Bitmap.Config.RGB_565;
                        b = BitmapFactory.decodeFile(newest.getAbsolutePath(), o);
                    } else if (newest != null) {
                        b = android.media.ThumbnailUtils.createVideoThumbnail(newest.getAbsolutePath(), android.provider.MediaStore.Video.Thumbnails.MICRO_KIND);
                    }
                } catch (Throwable ignored) {
                    b = null;
                }
                final Bitmap fb = b;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (fb != null) {
                            thumb.setImageBitmap(fb);
                        }
                    }
                });
            }
        }).start();
    }
}
