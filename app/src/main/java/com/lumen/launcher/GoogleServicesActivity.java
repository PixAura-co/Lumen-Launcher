package com.lumen.launcher;

import android.accounts.AccountManager;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;

/** Google on Lumen: what is installed, how to get the rest, and one-tap opening of Gmail and friends. */
public class GoogleServicesActivity extends Activity {
    private LinearLayout body;

    private static final String[][] CORE = {
            {"Google Play services", "com.google.android.gms", "Needed by almost every Google app"},
            {"Google Services Framework", "com.google.android.gsf", "Lets this phone sign in to Google"},
            {"Google Account Manager", "com.google.android.gsf.login", "Sign-in helper used on Android 4.x"},
            {"Google Play Store", "com.android.vending", "Install and update apps"},
    };
    private static final String[][] APPS = {
            {"Gmail", "com.google.android.gm", "Mail"},
            {"Google Maps", "com.google.android.apps.maps", "Maps and navigation"},
            {"YouTube", "com.google.android.youtube", "Videos"},
            {"Chrome", "com.android.chrome", "Browser"},
            {"Google Drive", "com.google.android.apps.docs", "Files in the cloud"},
            {"Google Photos", "com.google.android.apps.photos", "Photo backup"},
            {"Google Calendar", "com.google.android.calendar", "Events"},
            {"Google Translate", "com.google.android.apps.translate", "Translation"},
            {"Google Keep", "com.google.android.keep", "Notes"},
            {"Google Meet", "com.google.android.apps.meetings", "Video calls"},
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        body = Ui.page(this, "Google");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private PackageInfo info(String pkg) {
        try {
            return getPackageManager().getPackageInfo(pkg, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private void render() {
        body.removeAllViews();
        boolean gms = info("com.google.android.gms") != null;
        boolean gsf = info("com.google.android.gsf") != null;
        boolean store = info("com.android.vending") != null;
        int accounts = 0;
        try {
            accounts = AccountManager.get(this).getAccountsByType("com.google").length;
        } catch (Throwable ignored) {
            // no permission to list accounts
        }
        String state = gms && gsf && store ? (accounts > 0 ? "Ready: signed in" : "Ready: add your Google account")
                : "Setup needed: install the items below in order";
        body.addView(Ui.header(this, "STATUS"));
        LinearLayout g0 = Ui.group(this);
        Ui.addTo(g0, Ui.row(this, "Google on this phone", state, null));
        Ui.addTo(g0, Ui.row(this, "Add Google account", "Opens the system sign-in", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_ACCOUNT_TYPES, new String[]{"com.google"}));
                } catch (Throwable t) {
                    startActivity(new Intent(Settings.ACTION_SYNC_SETTINGS));
                }
            }
        }));
        body.addView(g0);

        body.addView(Ui.header(this, "INSTALL IN THIS ORDER"));
        LinearLayout g1 = Ui.group(this);
        for (final String[] c : CORE) {
            Ui.addTo(g1, appRow(c[0], c[1], c[2]));
        }
        body.addView(g1);

        body.addView(Ui.header(this, "GOOGLE APPS"));
        LinearLayout g2 = Ui.group(this);
        for (final String[] c : APPS) {
            Ui.addTo(g2, appRow(c[0], c[1], c[2]));
        }
        body.addView(g2);

        body.addView(Ui.header(this, "USE ON THE WEB (WORKS NOW, NO INSTALL)"));
        LinearLayout gw = Ui.group(this);
        String[][] web = {
                {"Gmail", "https://mail.google.com/"}, {"Google", "https://www.google.com/"}, {"Google Maps", "https://www.google.com/maps"},
                {"YouTube", "https://m.youtube.com/"}, {"Google Drive", "https://drive.google.com/"}, {"Google Photos", "https://photos.google.com/"},
                {"Google Calendar", "https://calendar.google.com/"}, {"Google Translate", "https://translate.google.com/"},
                {"Google Keep", "https://keep.google.com/"}, {"Google Docs", "https://docs.google.com/"}};
        for (final String[] w : web) {
            Ui.addTo(gw, Ui.row(this, w[0], "Opens in Lumen Browser as its own window. Use the menu there to add it to the home screen", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startActivity(new Intent(GoogleServicesActivity.this, LumenBrowserActivity.class).setAction(Intent.ACTION_VIEW)
                            .setData(Uri.parse(w[1])).putExtra(LumenBrowserActivity.EXTRA_APP, true));
                }
            }));
        }
        body.addView(gw);

        body.addView(Ui.header(this, "GOOD TO KNOW"));
        LinearLayout g3 = Ui.group(this);
        Ui.addTo(g3, Ui.row(this, "Android 4.4 needs older builds",
                "Google dropped KitKat years ago. When you search, pick the newest version that lists Android 4.4 (API 19) and your phone's ARM type. Install Services Framework, Play services, then Play Store.", null));
        Ui.addTo(g3, Ui.row(this, "Lumen can't bundle Google's apps",
                "They are Google's property, so Lumen links you to a download site instead and opens each app once it is installed.", null));
        body.addView(g3);
    }

    private View appRow(final String name, final String pkg, final String sub) {
        final PackageInfo pi = info(pkg);
        String s = pi == null ? sub + " - not installed. Tap to find it" : sub + " - installed" + (pi.versionName == null ? "" : " (" + pi.versionName + ")");
        return Ui.row(this, name, s, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (pi != null) {
                    Intent in = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (in != null) {
                        startActivity(in);
                        return;
                    }
                    Ui.toast(GoogleServicesActivity.this, "Installed. It runs in the background");
                    return;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg)));
                } catch (Throwable t) {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=" + Uri.encode(pkg))));
                }
            }
        });
    }
}
