package com.lumen.launcher;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JsResult;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.ValueCallback;
import android.os.Message;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Lumen Browser: a full-screen WebView browser with an address and search bar, bookmarks, history, desktop mode,
 * downloads, fullscreen video, "Add to Home Screen" (opens the site as its own bar-less app, like a PWA) and a
 * hand-off to Chrome for sites the phone's old web engine cannot run.
 */
public class LumenBrowserActivity extends Activity {
    static final String EXTRA_APP = "app_mode";
    private static final String BOOKMARKS = "br_bookmarks";
    private static final String HISTORY = "br_history";
    private static final String SEARCH = "br_search";
    private static final String DESKTOP = "br_desktop";
    private static final String HOME = "https://duckduckgo.com/";
    private static final String MODERN_UA = "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/96.0.4664.104 Mobile Safari/537.36";
    private static final String DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/96.0.4664.104 Safari/537.36";

    private WebView web;
    private final List<WebView> tabs = new ArrayList<WebView>();
    private TextView tabBtn;
    private ValueCallback<Uri> upOld;
    private ValueCallback<Uri[]> upNew;
    private static final int REQ_UPLOAD = 91;
    private EditText url;
    private View progress;
    private FrameLayout holder;
    private LinearLayout top;
    private LinearLayout bottom;
    private TextView back;
    private TextView fwd;
    private Bitmap favicon;
    private boolean appMode;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        appMode = getIntent().getBooleanExtra(EXTRA_APP, false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.light ? 0xFFF2F2F7 : 0xFF000000);
        root.setPadding(0, Insets.statusBar(this), 0, 0);

        top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 6), Cfg.dp(this, 10), Cfg.dp(this, 6));
        url = new EditText(this);
        url.setSingleLine(true);
        url.setTextSize(15);
        url.setTextColor(Ui.FG);
        url.setHint("Search or enter website");
        url.setHintTextColor(Ui.SUB);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        url.setImeOptions(EditorInfo.IME_ACTION_GO);
        url.setSelectAllOnFocus(true);
        url.setBackground(Ui.rounded(Ui.light ? 0xFFE3E3E8 : 0xFF1C1C1E, Cfg.dp(this, 14)));
        url.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 9), Cfg.dp(this, 14), Cfg.dp(this, 9));
        url.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int a, KeyEvent e) {
                go(url.getText().toString());
                hideKeys();
                return true;
            }
        });
        top.addView(url, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView reload = barBtn("↻", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (web.getProgress() < 100) {
                    web.stopLoading();
                } else {
                    web.reload();
                }
            }
        });
        top.addView(reload);
        if (!appMode) {
            root.addView(top);
        }

        progress = new View(this);
        progress.setBackgroundColor(Ui.BLUE);
        root.addView(progress, new LinearLayout.LayoutParams(0, Cfg.dp(this, 2)));

        holder = new FrameLayout(this);
        web = new WebView(this);
        holder.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(holder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(0, Cfg.dp(this, 4), 0, Cfg.dp(this, 4) + Insets.navBar(this));
        bottom.setBackgroundColor(Ui.light ? 0xFFF9F9FB : 0xFF121214);
        back = barBtn("‹", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (web.canGoBack()) {
                    web.goBack();
                } else if (appMode) {
                    finish();
                }
            }
        });
        fwd = barBtn("›", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (web.canGoForward()) {
                    web.goForward();
                }
            }
        });
        bottom.addView(back, barLp());
        bottom.addView(fwd, barLp());
        bottom.addView(barBtn("☆", new View.OnClickListener() {
            @Override public void onClick(View v) {
                bookmarksMenu();
            }
        }), barLp());
        tabBtn = barBtn("1", new View.OnClickListener() {
            @Override public void onClick(View v) {
                tabsMenu();
            }
        });
        tabBtn.setTextSize(16);
        tabBtn.setBackground(Ui.rounded(0x00000000, 0));
        bottom.addView(tabBtn, barLp());
        bottom.addView(barBtn("⇧", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, web.getUrl() == null ? "" : web.getUrl());
                startActivity(Intent.createChooser(s, "Share page"));
            }
        }), barLp());
        bottom.addView(barBtn("⋯", new View.OnClickListener() {
            @Override public void onClick(View v) {
                menu();
            }
        }), barLp());
        root.addView(bottom);
        setContentView(root);

        setup();
        tabs.add(web);
        updateTabs();
        Uri data = getIntent().getData();
        if (data != null) {
            web.loadUrl(data.toString());
        } else if (b != null && b.getString("u") != null) {
            web.loadUrl(b.getString("u"));
        } else {
            web.loadUrl(HOME);
        }
    }

    private TextView barBtn(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 26, Ui.BLUE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Cfg.dp(this, 12), Cfg.dp(this, 2), Cfg.dp(this, 12), Cfg.dp(this, 2));
        t.setOnClickListener(l);
        return t;
    }

    private LinearLayout.LayoutParams barLp() {
        return new LinearLayout.LayoutParams(0, Cfg.dp(this, 40), 1f);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setup() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(true);
        s.setGeolocationEnabled(true);
        s.setAllowFileAccess(false);
        applyUa(web);
        try {
            CookieManager.getInstance().setAcceptCookie(true);
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
                s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            }
        } catch (Throwable ignored) {
            // cookie manager not ready
        }
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String u) {
                if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("about:") || u.startsWith("data:")) {
                    return false;
                }
                try {
                    Intent in = u.startsWith("intent:") ? Intent.parseUri(u, Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, Uri.parse(u));
                    in.setComponent(null);
                    startActivity(in);
                } catch (Throwable t) {
                    Ui.toast(LumenBrowserActivity.this, "No app can open that link");
                }
                return true;
            }

            @Override public void onPageStarted(WebView v, String u, Bitmap f) {
                if (v == web) {
                    url.setText(u);
                }
                favicon = null;
                updateNav();
            }

            @Override public void onPageFinished(WebView v, String u) {
                updateNav();
                if (u != null && u.startsWith("http")) {
                    addHistory(v.getTitle(), u);
                }
            }

            @Override public void onReceivedSslError(final WebView v, final SslErrorHandler h, SslError e) {
                // Old phones lack newer root certificates. Never continue silently: ask, and only for this load.
                new IosDialog.Builder(LumenBrowserActivity.this).setTitle("Connection not verified")
                        .setMessage("This site's security certificate could not be checked on this phone (" + e.getUrl() + "). Continue only if you trust the site and are not entering passwords.")
                        .setPositiveButton("Continue", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                h.proceed();
                            }
                        }).setNegativeButton("Go back", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                h.cancel();
                            }
                        }).setCancelable(false).show();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) {
                ViewGroup.LayoutParams lp = progress.getLayoutParams();
                lp.width = p >= 100 ? 0 : v.getWidth() * p / 100;
                progress.setLayoutParams(lp);
            }

            @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, Message msg) {
                WebView w = newTab(null, true);
                WebView.WebViewTransport t = (WebView.WebViewTransport) msg.obj;
                t.setWebView(w);
                msg.sendToTarget();
                return true;
            }

            @Override public void onCloseWindow(WebView v) {
                closeTab(v);
            }

            public void openFileChooser(ValueCallback<Uri> cb, String type, String capture) {
                if (upOld != null) {
                    upOld.onReceiveValue(null);
                }
                upOld = cb;
                chooser(type);
            }

            public void openFileChooser(ValueCallback<Uri> cb, String type) {
                openFileChooser(cb, type, null);
            }

            public void openFileChooser(ValueCallback<Uri> cb) {
                openFileChooser(cb, "*/*", null);
            }

            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (upNew != null) {
                    upNew.onReceiveValue(null);
                }
                upNew = cb;
                String[] t = p == null ? null : p.getAcceptTypes();
                chooser(t != null && t.length > 0 && t[0] != null && t[0].length() > 0 ? t[0] : "*/*");
                return true;
            }

            @Override public void onReceivedIcon(WebView v, Bitmap icon) {
                favicon = icon;
            }

            @Override public boolean onJsAlert(WebView v, String u, String m, final JsResult r) {
                new IosDialog.Builder(LumenBrowserActivity.this).setMessage(m).setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        r.confirm();
                    }
                }).setCancelable(false).show();
                return true;
            }

            @Override public boolean onJsConfirm(WebView v, String u, String m, final JsResult r) {
                new IosDialog.Builder(LumenBrowserActivity.this).setMessage(m).setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        r.confirm();
                    }
                }).setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        r.cancel();
                    }
                }).setCancelable(false).show();
                return true;
            }

            @Override public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback cb) {
                cb.invoke(origin, true, false);
            }

            @Override public void onShowCustomView(View v, CustomViewCallback cb) {
                if (customView != null) {
                    cb.onCustomViewHidden();
                    return;
                }
                customView = v;
                customCb = cb;
                holder.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                web.setVisibility(View.GONE);
                top.setVisibility(View.GONE);
                bottom.setVisibility(View.GONE);
                setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            }

            @Override public void onHideCustomView() {
                leaveFullscreen();
            }
        });
        web.setDownloadListener(new DownloadListener() {
            @Override public void onDownloadStart(String u, String ua, String cd, String mime, long len) {
                try {
                    DownloadManager.Request r = new DownloadManager.Request(Uri.parse(u));
                    String name = URLUtil.guessFileName(u, cd, mime);
                    r.setMimeType(mime);
                    r.addRequestHeader("User-Agent", ua);
                    String ck = CookieManager.getInstance().getCookie(u);
                    if (ck != null) {
                        r.addRequestHeader("Cookie", ck);
                    }
                    r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                    ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                    Ui.toast(LumenBrowserActivity.this, "Downloading " + name);
                } catch (Throwable t) {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                }
            }
        });
        web.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                WebView.HitTestResult h = web.getHitTestResult();
                if (h == null || h.getExtra() == null) {
                    return false;
                }
                final String ex = h.getExtra();
                if (h.getType() == WebView.HitTestResult.SRC_ANCHOR_TYPE || h.getType() == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                        || h.getType() == WebView.HitTestResult.IMAGE_TYPE) {
                    new IosDialog.Builder(LumenBrowserActivity.this).setItems(new CharSequence[]{"Open", "Copy link", "Share"}, new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            if (w == 0) {
                                web.loadUrl(ex);
                            } else if (w == 1) {
                                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("link", ex));
                                Ui.toast(LumenBrowserActivity.this, "Copied");
                            } else {
                                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, ex), "Share"));
                            }
                        }
                    }).show();
                    return true;
                }
                return false;
            }
        });
    }

    private void applyUa() {
        for (WebView w : tabs) {
            applyUa(w);
        }
    }

    private void applyUa(WebView w) {
        boolean desk = Cfg.bool(this, DESKTOP, false);
        WebSettings s = w.getSettings();
        s.setUserAgentString(desk ? DESKTOP_UA : MODERN_UA);
        s.setUseWideViewPort(true);
    }

    private void updateNav() {
        back.setAlpha(web.canGoBack() || appMode ? 1f : 0.3f);
        fwd.setAlpha(web.canGoForward() ? 1f : 0.3f);
    }

    private void hideKeys() {
        try {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(), 0);
        } catch (Throwable ignored) {
            // no keyboard
        }
        web.requestFocus();
    }

    private String searchBase() {
        int e = Cfg.sp(this).getInt(SEARCH, 0);
        return e == 1 ? "https://www.google.com/search?q=" : (e == 2 ? "https://www.bing.com/search?q=" : "https://duckduckgo.com/?q=");
    }

    private void go(String in) {
        String t = in.trim();
        if (t.length() == 0) {
            return;
        }
        if (t.startsWith("http://") || t.startsWith("https://") || t.startsWith("file:") || t.startsWith("about:")) {
            web.loadUrl(t);
        } else if (t.indexOf(' ') < 0 && t.indexOf('.') > 0) {
            web.loadUrl("https://" + t);
        } else {
            web.loadUrl(searchBase() + Uri.encode(t));
        }
    }

    private void leaveFullscreen() {
        if (customView == null) {
            return;
        }
        holder.removeView(customView);
        customView = null;
        if (customCb != null) {
            customCb.onCustomViewHidden();
        }
        web.setVisibility(View.VISIBLE);
        if (!appMode) {
            top.setVisibility(View.VISIBLE);
        }
        bottom.setVisibility(View.VISIBLE);
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    // ------------------------------------------------------------------ storage (bookmarks, history)

    private List<String[]> load(String key) {
        List<String[]> out = new ArrayList<String[]>();
        try {
            JSONArray a = new JSONArray(Cfg.str(this, key, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new String[]{o.optString("t"), o.optString("u")});
            }
        } catch (Throwable ignored) {
            // corrupt list: start fresh
        }
        return out;
    }

    private void save(String key, List<String[]> l) {
        JSONArray a = new JSONArray();
        try {
            for (String[] e : l) {
                a.put(new JSONObject().put("t", e[0]).put("u", e[1]));
            }
        } catch (Throwable ignored) {
            // skip
        }
        Cfg.putStr(this, key, a.toString());
    }

    private void addHistory(String title, String u) {
        List<String[]> h = load(HISTORY);
        for (int i = h.size() - 1; i >= 0; i--) {
            if (h.get(i)[1].equals(u)) {
                h.remove(i);
            }
        }
        h.add(0, new String[]{title == null || title.length() == 0 ? u : title, u});
        while (h.size() > 200) {
            h.remove(h.size() - 1);
        }
        save(HISTORY, h);
    }

    private void bookmarksMenu() {
        new IosDialog.Builder(this).setItems(new CharSequence[]{"Add bookmark", "Bookmarks", "History"}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w == 0) {
                    List<String[]> b = load(BOOKMARKS);
                    String u = web.getUrl();
                    if (u != null) {
                        b.add(0, new String[]{web.getTitle() == null ? u : web.getTitle(), u});
                        save(BOOKMARKS, b);
                        Ui.toast(LumenBrowserActivity.this, "Bookmarked");
                    }
                } else {
                    list(w == 1 ? BOOKMARKS : HISTORY, w == 1 ? "Bookmarks" : "History");
                }
            }
        }).show();
    }

    private void list(final String key, final String title) {
        final List<String[]> l = load(key);
        if (l.isEmpty()) {
            Ui.toast(this, "Nothing here yet");
            return;
        }
        CharSequence[] names = new CharSequence[l.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = l.get(i)[0];
        }
        new IosDialog.Builder(this).setTitle(title).setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                web.loadUrl(l.get(w)[1]);
            }
        }).setNegativeButton("Clear all", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                save(key, new ArrayList<String[]>());
            }
        }).show();
    }

    // ------------------------------------------------------------------ menu

    private void menu() {
        final boolean desk = Cfg.bool(this, DESKTOP, false);
        final CharSequence[] items = {
                desk ? "Request mobile site" : "Request desktop site",
                "Add to Home Screen",
                "Find on page",
                "Open in Chrome",
                "Search engine",
                "Clear browsing data",
                appMode ? "Close" : "Home page"};
        new IosDialog.Builder(this).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                switch (w) {
                    case 0:
                        Cfg.putBool(LumenBrowserActivity.this, DESKTOP, !desk);
                        applyUa();
                        web.reload();
                        break;
                    case 1:
                        addToHome();
                        break;
                    case 2:
                        find();
                        break;
                    case 3:
                        openChrome();
                        break;
                    case 4:
                        new IosDialog.Builder(LumenBrowserActivity.this).setTitle("Search engine")
                                .setSingleChoiceItems(new CharSequence[]{"DuckDuckGo", "Google", "Bing"}, Cfg.sp(LumenBrowserActivity.this).getInt(SEARCH, 0),
                                        new DialogInterface.OnClickListener() {
                                            @Override public void onClick(DialogInterface dd, int ww) {
                                                Cfg.sp(LumenBrowserActivity.this).edit().putInt(SEARCH, ww).apply();
                                                dd.dismiss();
                                            }
                                        }).show();
                        break;
                    case 5:
                        web.clearCache(true);
                        web.clearHistory();
                        try {
                            CookieManager.getInstance().removeAllCookie();
                        } catch (Throwable ignored) {
                            // none
                        }
                        save(HISTORY, new ArrayList<String[]>());
                        Ui.toast(LumenBrowserActivity.this, "Cleared");
                        break;
                    default:
                        if (appMode) {
                            finish();
                        } else {
                            web.loadUrl(HOME);
                        }
                }
            }
        }).show();
    }

    private void find() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextColor(Ui.FG);
        new IosDialog.Builder(this).setTitle("Find on page").setView(e).setPositiveButton("Find", new DialogInterface.OnClickListener() {
            @SuppressWarnings("deprecation")
            @Override public void onClick(DialogInterface d, int w) {
                web.findAll(e.getText().toString());
                try {
                    WebView.class.getMethod("setFindIsUp", boolean.class).invoke(web, true);
                } catch (Throwable ignored) {
                    // highlight still works
                }
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void openChrome() {
        String u = web.getUrl();
        if (u == null) {
            return;
        }
        try {
            Intent in = new Intent(Intent.ACTION_VIEW, Uri.parse(u)).setPackage("com.android.chrome");
            startActivity(in);
        } catch (Throwable t) {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_VIEW, Uri.parse(u)), "Open with"));
        }
    }

    /** Puts an icon on the home screen that reopens this site in its own bar-less window, like an installed web app. */
    private void addToHome() {
        String u = web.getUrl();
        if (u == null || !u.startsWith("http")) {
            return;
        }
        String title = web.getTitle() == null || web.getTitle().length() == 0 ? Uri.parse(u).getHost() : web.getTitle();
        if (title.length() > 20) {
            title = title.substring(0, 20);
        }
        Intent open = new Intent(this, LumenBrowserActivity.class).setAction(Intent.ACTION_VIEW).setData(Uri.parse(u))
                .putExtra(EXTRA_APP, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Intent add = new Intent("com.android.launcher.action.INSTALL_SHORTCUT");
        add.putExtra(Intent.EXTRA_SHORTCUT_INTENT, open);
        add.putExtra(Intent.EXTRA_SHORTCUT_NAME, title);
        int sz = Cfg.dp(this, 48);
        Bitmap ic = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(ic);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF0A84FF);
        c.drawRoundRect(new android.graphics.RectF(0, 0, sz, sz), sz * 0.22f, sz * 0.22f, p);
        if (favicon != null) {
            int in = (int) (sz * 0.6f);
            int o = (sz - in) / 2;
            c.drawBitmap(Bitmap.createScaledBitmap(favicon, in, in, true), o, o, null);
        } else {
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            p.setTextSize(sz * 0.55f);
            c.drawText(title.substring(0, 1).toUpperCase(), sz / 2f, sz * 0.7f, p);
        }
        add.putExtra(Intent.EXTRA_SHORTCUT_ICON, ic);
        add.putExtra("duplicate", false);
        sendBroadcast(add);
        Ui.toast(this, "Added \"" + title + "\" to the home screen");
    }

    // ------------------------------------------------------------------ tabs and uploads

    private void chooser(String type) {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(type == null || type.length() == 0 ? "*/*" : type);
            startActivityForResult(Intent.createChooser(i, "Choose a file"), REQ_UPLOAD);
        } catch (Throwable t) {
            deliverUpload(null);
            Ui.toast(this, "No file picker found");
        }
    }

    private void deliverUpload(Uri u) {
        if (upOld != null) {
            upOld.onReceiveValue(u);
            upOld = null;
        }
        if (upNew != null) {
            upNew.onReceiveValue(u == null ? null : new Uri[]{u});
            upNew = null;
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_UPLOAD) {
            deliverUpload(res == RESULT_OK && data != null ? data.getData() : null);
        }
    }

    private WebView newTab(String u, boolean select) {
        WebView prev = web;
        WebView w = new WebView(this);
        web = w;
        setup();
        web = prev;
        tabs.add(w);
        if (select) {
            switchTo(w);
        }
        if (u != null) {
            w.loadUrl(u);
        }
        updateTabs();
        return w;
    }

    private void switchTo(WebView w) {
        if (web != null && web != w) {
            holder.removeView(web);
            try {
                web.onPause();
            } catch (Throwable ignored) {
                // not attached
            }
        }
        web = w;
        if (w.getParent() == null) {
            holder.addView(w, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        try {
            w.onResume();
        } catch (Throwable ignored) {
            // not attached
        }
        url.setText(w.getUrl() == null ? "" : w.getUrl());
        updateNav();
        updateTabs();
    }

    private void closeTab(WebView w) {
        int i = tabs.indexOf(w);
        if (i < 0) {
            return;
        }
        if (tabs.size() == 1) {
            if (appMode) {
                finish();
            } else {
                w.loadUrl(HOME);
            }
            return;
        }
        tabs.remove(i);
        boolean wasCurrent = w == web;
        holder.removeView(w);
        w.destroy();
        if (wasCurrent) {
            web = null;
            switchTo(tabs.get(Math.min(i, tabs.size() - 1)));
        }
        updateTabs();
    }

    private void updateTabs() {
        if (tabBtn != null) {
            tabBtn.setText(String.valueOf(tabs.size()));
        }
    }

    private void tabsMenu() {
        List<CharSequence> items = new ArrayList<CharSequence>();
        items.add("+ New tab");
        items.add("Close this tab");
        for (int i = 0; i < tabs.size(); i++) {
            String t = tabs.get(i).getTitle();
            items.add((tabs.get(i) == web ? "\u2022 " : "") + (t == null || t.length() == 0 ? (tabs.get(i).getUrl() == null ? "New tab" : tabs.get(i).getUrl()) : t));
        }
        new IosDialog.Builder(this).setTitle(tabs.size() + (tabs.size() == 1 ? " tab" : " tabs")).setItems(items.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w == 0) {
                    newTab(HOME, true);
                } else if (w == 1) {
                    closeTab(web);
                } else {
                    switchTo(tabs.get(w - 2));
                }
            }
        }).show();
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        if (web != null && web.getUrl() != null) {
            o.putString("u", web.getUrl());
        }
    }

    @Override
    protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        if (in.getData() != null) {
            web.loadUrl(in.getData().toString());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            web.onPause();
        } catch (Throwable ignored) {
            // not created
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            web.onResume();
        } catch (Throwable ignored) {
            // not created
        }
    }

    @Override
    protected void onDestroy() {
        for (WebView w : tabs) {
            try {
                holder.removeView(w);
                w.destroy();
            } catch (Throwable ignored) {
                // already gone
            }
        }
        tabs.clear();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            leaveFullscreen();
        } else if (web.canGoBack()) {
            web.goBack();
        } else if (tabs.size() > 1) {
            closeTab(web);
        } else {
            super.onBackPressed();
        }
    }
}
