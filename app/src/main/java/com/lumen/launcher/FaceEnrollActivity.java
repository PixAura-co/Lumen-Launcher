package com.lumen.launcher;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Records five face templates from the front camera for the lock screen's convenience face unlock. */
public class FaceEnrollActivity extends Activity implements TextureView.SurfaceTextureListener {
    private Camera cam;
    private Camera.CameraInfo info = new Camera.CameraInfo();
    private TextView status;
    private TextView button;
    private final List<float[]> got = new ArrayList<float[]>();
    private int pw, ph;
    private byte[] lastFrame;
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        TextureView tv = new TextureView(this);
        tv.setSurfaceTextureListener(this);
        root.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        col.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 20), Cfg.dp(this, 20), Cfg.dp(this, 30));
        status = Ui.text(this, "Hold the phone at eye level and fill the frame with your face.\nTake 5 shots: straight, then turning a little left, right, up and down. Use good light.", 14, 0xFFFFFFFF);
        status.setGravity(Gravity.CENTER);
        status.setShadowLayer(4, 0, 1, 0xFF000000);
        col.addView(status);
        button = Ui.text(this, "Capture 1 of 5", 17, 0xFFFFFFFF);
        button.setGravity(Gravity.CENTER);
        button.setBackground(Ui.rounded(Ui.BLUE, Cfg.dp(this, 26)));
        button.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                capture();
            }
        });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Cfg.dp(this, 220), Cfg.dp(this, 52));
        bl.topMargin = Cfg.dp(this, 14);
        col.addView(button, bl);
        TextView warn = Ui.text(this, "Convenience only: a photo of you could unlock this. Keep a PIN set.", 11, 0xCCFFFFFF);
        warn.setGravity(Gravity.CENTER);
        warn.setPadding(0, Cfg.dp(this, 10), 0, 0);
        col.addView(warn);
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    private void capture() {
        if (busy || lastFrame == null) {
            return;
        }
        busy = true;
        final byte[] data = lastFrame.clone();
        new Thread(new Runnable() {
            @Override public void run() {
                Bitmap up = FaceUnlock.frame(data, pw, ph, info.orientation);
                final float[] t = up == null ? null : FaceUnlock.template(up);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        if (t == null) {
                            Ui.toast(FaceEnrollActivity.this, "No face found. Move closer and try again");
                            return;
                        }
                        got.add(t);
                        if (got.size() >= 5) {
                            FaceUnlock.save(FaceEnrollActivity.this, got);
                            Cfg.putBool(FaceEnrollActivity.this, FaceUnlock.ENABLED, true);
                            Ui.toast(FaceEnrollActivity.this, "Face unlock is on");
                            finish();
                        } else {
                            button.setText("Capture " + (got.size() + 1) + " of 5");
                        }
                    }
                });
            }
        }).start();
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        int id = FaceUnlock.frontId();
        if (id < 0) {
            status.setText("This phone has no front camera.");
            return;
        }
        try {
            cam = Camera.open(id);
            Camera.getCameraInfo(id, info);
            Camera.Parameters p = cam.getParameters();
            Camera.Size best = p.getPreviewSize();
            for (Camera.Size s : p.getSupportedPreviewSizes()) {
                if (s.width <= 700 && s.width > best.width || best.width > 700 && s.width < best.width) {
                    best = s;
                }
            }
            p.setPreviewSize(best.width, best.height);
            cam.setParameters(p);
            pw = best.width;
            ph = best.height;
            cam.setDisplayOrientation(info.orientation == 270 ? 90 : info.orientation);
            cam.setPreviewTexture(st);
            cam.setPreviewCallback(new Camera.PreviewCallback() {
                @Override public void onPreviewFrame(byte[] data, Camera c) {
                    lastFrame = data;
                }
            });
            cam.startPreview();
        } catch (Throwable t) {
            status.setText("Camera unavailable: " + t.getMessage());
        }
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
        release();
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }

    private void release() {
        try {
            if (cam != null) {
                cam.setPreviewCallback(null);
                cam.stopPreview();
                cam.release();
                cam = null;
            }
        } catch (Throwable ignored) {
            // released
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        release();
    }
}
