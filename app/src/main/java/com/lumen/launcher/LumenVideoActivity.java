package com.lumen.launcher;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

/** Lumen's own video player, used by Photos and Files so videos never need another app. */
public class LumenVideoActivity extends Activity {
    private VideoView vv;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String path = getIntent().getStringExtra("path");
        Uri data = getIntent().getData();
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        vv = new VideoView(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        root.addView(vv, lp);
        final TextView msg = Ui.text(this, "", 15, 0xFFFFFFFF);
        msg.setGravity(Gravity.CENTER);
        root.addView(msg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        TextView back = Ui.text(this, "‹ Back", 17, 0xFFFFFFFF);
        back.setShadowLayer(4, 0, 1, 0xFF000000);
        back.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 14), Cfg.dp(this, 16), Cfg.dp(this, 14));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finish();
            }
        });
        root.addView(back, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
        setContentView(root);
        MediaController mc = new MediaController(this);
        mc.setAnchorView(vv);
        vv.setMediaController(mc);
        vv.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
            @Override public boolean onError(android.media.MediaPlayer m, int w, int e) {
                msg.setText("This video can't be played on this phone");
                return true;
            }
        });
        vv.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() {
            @Override public void onCompletion(android.media.MediaPlayer m) {
                vv.seekTo(0);
            }
        });
        if (path != null) {
            vv.setVideoPath(path);
        } else if (data != null) {
            vv.setVideoURI(data);
        } else {
            msg.setText("No video");
            return;
        }
        vv.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (vv != null) {
            vv.pause();
        }
    }
}
