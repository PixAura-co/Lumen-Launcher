package com.lumen.launcher;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * First-run Setup Assistant: a multi-language "Hello", then mode, display, lock PIN and permissions, one clear
 * step per screen. Skippable at any point; Settings has the same switches.
 */
public class SetupWizardActivity extends Activity {

    private static final String[] HELLO = {"Hello", "Báwo ni", "Sannu", "Ndewo", "Hola", "Bonjour", "你好",
            "こんにちは", "مرحبا", "Hallo", "Olá", "Привет", "안녕하세요", "Ciao"};

    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout stage;
    private int step;
    private int helloIdx;
    private TextView helloText;
    private final Runnable helloTick = new Runnable() {
        @Override public void run() {
            if (helloText == null) {
                return;
            }
            helloIdx = (helloIdx + 1) % HELLO.length;
            ObjectAnimator out = ObjectAnimator.ofFloat(helloText, "alpha", 1f, 0f);
            out.setDuration(280);
            out.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    if (helloText != null) {
                        helloText.setText(HELLO[helloIdx]);
                        ObjectAnimator.ofFloat(helloText, "alpha", 0f, 1f).setDuration(280).start();
                    }
                }
            });
            out.start();
            h.postDelayed(this, 1300);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        stage = new FrameLayout(this);
        stage.setBackgroundColor(Ui.BG);
        stage.setPadding(Cfg.dp(this, 20), Insets.statusBar(this) + Cfg.dp(this, 16), Cfg.dp(this, 20),
                Insets.navBar(this) + Cfg.dp(this, 20));
        setContentView(stage);
        show(0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (step == 4) {
            show(4); // permission statuses may have changed
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacks(helloTick);
        helloText = null;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        return c;
    }

    private TextView button(String label, View.OnClickListener l) {
        TextView t = Ui.text(this, label, 17, 0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.rounded(Ui.BLUE, Cfg.dp(this, 26)));
        t.setPadding(0, Cfg.dp(this, 14), 0, Cfg.dp(this, 14));
        t.setOnClickListener(l);
        return t;
    }

    private void show(int s) {
        step = s;
        h.removeCallbacks(helloTick);
        helloText = null;
        stage.removeAllViews();
        LinearLayout c = column();
        c.setAlpha(0f);
        switch (s) {
            case 0: hello(c); break;
            case 1: mode(c); break;
            case 2: display(c); break;
            case 3: pin(c); break;
            default: permissions(c); break;
        }
        stage.addView(c, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        ObjectAnimator.ofFloat(c, "alpha", 0f, 1f).setDuration(260).start();
    }

    private void nav(LinearLayout c, String next, final int to) {
        c.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        c.addView(button(next, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (to < 0) {
                    finishSetup();
                } else {
                    show(to);
                }
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView skip = Ui.text(this, "Skip setup", 14, Ui.SUB);
        skip.setGravity(Gravity.CENTER);
        skip.setPadding(0, Cfg.dp(this, 14), 0, Cfg.dp(this, 4));
        skip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finishSetup();
            }
        });
        c.addView(skip);
    }

    private void finishSetup() {
        Cfg.putBool(this, Cfg.WIZARD_DONE, true);
        finish();
    }

    private void title(LinearLayout c, String t, String sub) {
        TextView a = Ui.text(this, t, 30, Ui.FG);
        a.setTypeface(null, Typeface.BOLD);
        a.setGravity(Gravity.CENTER);
        a.setPadding(0, Cfg.dp(this, 24), 0, Cfg.dp(this, 8));
        c.addView(a);
        TextView b = Ui.text(this, sub, 15, Ui.SUB);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Cfg.dp(this, 8), 0, Cfg.dp(this, 8), Cfg.dp(this, 20));
        c.addView(b);
    }

    private void hello(LinearLayout c) {
        c.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        helloText = Ui.text(this, HELLO[0], 56, Ui.FG);
        helloText.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        helloText.setGravity(Gravity.CENTER);
        c.addView(helloText);
        TextView sub = Ui.text(this, "Welcome to LumenOS 27", 16, Ui.SUB);
        sub.setPadding(0, Cfg.dp(this, 10), 0, 0);
        c.addView(sub);
        helloIdx = 0;
        h.postDelayed(helloTick, 1300);
        nav(c, "Get started", 1);
    }

    private void mode(final LinearLayout c) {
        title(c, "Choose your look", "You can switch any time in Settings.");
        final boolean ios = Cfg.ios(this);
        c.addView(Ui.row(this, Glyph.SPARK, 0xFF5E5CE6, "LumenOS 27 Glass", "Frosted glass dock, drawer and cards",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Cfg.putBool(SetupWizardActivity.this, Cfg.IOS, true);
                        show(2);
                    }
                }));
        c.addView(Ui.row(this, Glyph.GRID, 0xFF30B0C7, "Stock Android", "Plain, fast, pitch-black",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Cfg.putBool(SetupWizardActivity.this, Cfg.IOS, false);
                        show(2);
                    }
                }));
        nav(c, "Continue", 2);
    }

    private void display(LinearLayout c) {
        title(c, "Display", "Pitch black saves battery on AMOLED and looks sharper at night.");
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.switchRow(this, Glyph.MOON, 0xFF5E5CE6, "Force Dark Mode", "Pure #000000 surfaces",
                Cfg.bool(this, Cfg.FORCE_DARK, false), new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                        Cfg.putBool(SetupWizardActivity.this, Cfg.FORCE_DARK, on);
                    }
                }));
        Ui.addTo(g, Ui.sliderRow(this, Glyph.SPARK, 0xFF0A84FF, "Glass blur", Cfg.sp(this).getInt(Cfg.BLUR, 55), 100,
                new IosSlider.Listener() {
                    @Override public void onChange(int v, boolean u) {
                        Cfg.sp(SetupWizardActivity.this).edit().putInt(Cfg.BLUR, v).apply();
                        Blur.invalidate();
                    }
                }));
        c.addView(g);
        nav(c, "Continue", 3);
    }

    private void pin(LinearLayout c) {
        title(c, "Lock screen PIN", "Lumen replaces the system lock screen. Set Android's own lock to None first.");
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, Ui.row(this, Glyph.LOCK, 0xFF34C759, LockState.hasPin(this) ? "Change PIN" : "Set a 4-digit PIN",
                "Stored as a salted SHA-256 hash", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        final EditText e = new EditText(SetupWizardActivity.this);
                        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
                        e.setHint("4 digits");
                        new IosDialog.Builder(SetupWizardActivity.this).setTitle("New PIN").setView(e)
                                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        String p = e.getText().toString();
                                        if (p.length() == 4) {
                                            LockState.setPin(SetupWizardActivity.this, p);
                                            Cfg.putBool(SetupWizardActivity.this, LockState.ENABLED, true);
                                            show(3);
                                        } else {
                                            Ui.toast(SetupWizardActivity.this, "Use exactly 4 digits");
                                        }
                                    }
                                }).setNegativeButton("Cancel", null).show();
                    }
                }));
        c.addView(g);
        nav(c, "Continue", 4);
    }

    private void permissions(LinearLayout c) {
        title(c, "Permissions", "Each opens its Android screen. Come back here when done.");
        LinearLayout g = Ui.group(this);
        Ui.addTo(g, perm(Glyph.HOME, 0xFF0A84FF, "Default Home app", isDefaultHome(), new Runnable() {
            @Override public void run() {
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        }));
        Ui.addTo(g, perm(Glyph.SHIELD, 0xFF5E5CE6, "Accessibility (Neutralizer)",
                SystemNeutralizerService.isEnabled(this), new Runnable() {
                    @Override public void run() {
                        startActivity(SystemNeutralizerService.settingsIntent());
                    }
                }));
        Ui.addTo(g, perm(Glyph.BELL, 0xFFFF453A, "Notification access",
                LumenNotificationListener.isEnabled(this), new Runnable() {
                    @Override public void run() {
                        try {
                            startActivity(LumenNotificationListener.settingsIntent());
                        } catch (Throwable t) {
                            Ui.toast(SetupWizardActivity.this, "Not available on this ROM");
                        }
                    }
                }));
        Ui.addTo(g, perm(Glyph.MOON, 0xFF30B0C7, "Draw over other apps (Night Shield)", NightShield.canDraw(this),
                new Runnable() {
                    @Override public void run() {
                        try {
                            startActivity(NightShield.permissionIntent(SetupWizardActivity.this));
                        } catch (Throwable t) {
                            Ui.toast(SetupWizardActivity.this, "Granted by default on this Android version");
                        }
                    }
                }));
        Ui.addTo(g, perm(Glyph.LOCK, 0xFF34C759, "Device admin (auto-sleep)",
                LauncherDeviceAdminReceiver.isActive(this), new Runnable() {
                    @Override public void run() {
                        startActivity(LauncherDeviceAdminReceiver.enableIntent(SetupWizardActivity.this));
                    }
                }));
        c.addView(g);
        nav(c, "Finish", -1);
    }

    private boolean isDefaultHome() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(i,
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
    }

    private View perm(int glyph, int color, String title, boolean ok, final Runnable go) {
        return Ui.row(this, glyph, color, title, ok ? "Done" : "Tap to grant", ok ? null : new View.OnClickListener() {
            @Override public void onClick(View v) {
                go.run();
            }
        });
    }
}
