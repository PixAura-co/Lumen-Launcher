package com.lumen.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lumen Files: storage browser with categories, trash, multi-select, zip, search, analyzer and Wi-Fi transfer.
 * UI is built in code to match the rest of Lumen OS (floating pill bar and action button).
 */
public class FileManagerActivity extends Activity {

    private static final int M_HOME = 0, M_DIR = 1, M_CAT = 2, M_TRASH = 3, M_SEARCH = 4;
    private static final int CAT_RECENT = 100, CAT_DOWNLOADS = 101;
    private static final int REQ_STORAGE = 71;

    private final Handler main = new Handler(Looper.getMainLooper());

    // navigation state
    private int mode = M_HOME;
    private File dir;
    private int cat;
    private int filter = -1;
    private String query = "";
    private int prevMode = M_HOME;
    private File prevDir;
    private int prevCat;
    private File searchRoot;
    private int loadGen;
    private boolean loading;
    private String loadError;
    private boolean started;
    private boolean jobRunning;

    // data
    private final ArrayList<Row> items = new ArrayList<Row>();
    private final LinkedHashSet<String> sel = new LinkedHashSet<String>();
    private ArrayList<File> clip = new ArrayList<File>();
    private boolean clipMove;
    private boolean gridMode;
    private int gridCols = 3;

    // views
    private FrameLayout rootFrame;
    private Glyph backBtn;
    private TextView titleView;
    private LinearLayout actions;
    private LinearLayout selControls;
    private View searchIcon;
    private Glyph viewIcon;
    private LinearLayout searchRow;
    private EditText searchEdit;
    private HorizontalScrollView crumbScroll;
    private LinearLayout crumbRow;
    private TextView infoLine;
    private ScrollView homeScroll;
    private LinearLayout homeBody;
    private ListView listView;
    private TextView emptyView;
    private LinearLayout pillBar;
    private FrameLayout fab;
    private LinearLayout banner;
    private TextView bannerText;
    private LinearLayout progressCard;
    private TextView progTitle;
    private TextView progName;
    private FileBar progBar;
    private RowAdapter adapter;
    private final Runnable searchRun = new Runnable() {
        @Override public void run() {
            query = searchEdit.getText().toString().trim();
            load();
        }
    };

    // ------------------------------------------------------------------ model

    private static final class Row {
        File f;
        String name;
        String ext;
        boolean dir;
        long size;
        long mod;
        int kind;
        int count;
        FileTrash.Entry trash;
    }

    private static final class Loaded {
        final ArrayList<Row> rows = new ArrayList<Row>();
        String error;
    }

    private static final class Scan {
        final long[] bytes = new long[8];
        final int[] counts = new int[8];
        long downloads;
        ArrayList<Row> recent = new ArrayList<Row>();
        long when;
        int walked;
    }

    private static volatile Scan lastScan;
    private static volatile boolean scanning;

    private static Row makeRow(File f, String displayName, boolean withCount) {
        Row r = new Row();
        r.f = f;
        r.name = displayName == null ? f.getName() : displayName;
        r.dir = f.isDirectory();
        r.ext = FileTypes.ext(r.name);
        r.mod = f.lastModified();
        r.kind = r.dir ? FileTypes.FOLDER : FileTypes.kindOfName(r.name);
        if (r.dir) {
            if (withCount) {
                String[] l = f.list();
                r.count = l == null ? 0 : l.length;
            }
        } else {
            r.size = f.length();
        }
        return r;
    }

    private int dp(int v) {
        return Cfg.dp(this, v);
    }

    // ------------------------------------------------------------------ storage volumes

    static ArrayList<File> volumes() {
        ArrayList<File> v = new ArrayList<File>();
        File prim = Environment.getExternalStorageDirectory();
        v.add(prim);
        ArrayList<String> cand = new ArrayList<String>();
        String secEnv = System.getenv("SECONDARY_STORAGE");
        if (secEnv != null) {
            for (String s : secEnv.split(":")) {
                if (s.length() > 0) {
                    cand.add(s);
                }
            }
        }
        String[] names = new File("/storage").list();
        if (names != null) {
            for (String n : names) {
                if (n.equals("emulated") || n.equals("self") || n.equals("sdcard0")) {
                    continue;
                }
                cand.add("/storage/" + n);
            }
        }
        cand.add("/mnt/extSdCard");
        cand.add("/mnt/sdcard2");
        cand.add("/mnt/external_sd");
        for (String path : cand) {
            File f = new File(path);
            if (!f.isDirectory() || !f.canRead() || f.list() == null) {
                continue;
            }
            boolean dup = false;
            for (File have : v) {
                if (FileOps.isInside(have, f) && FileOps.isInside(f, have)) {
                    dup = true;
                }
            }
            if (!dup) {
                v.add(f);
            }
        }
        return v;
    }

    private static String volumeName(File root, File primary) {
        return root.equals(primary) ? "Internal storage" : "SD card";
    }

    private File volumeRootOf(File f) {
        ArrayList<File> vols = volumes();
        File best = null;
        for (File v : vols) {
            if (FileOps.isInside(v, f) && (best == null || v.getAbsolutePath().length() > best.getAbsolutePath().length())) {
                best = v;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
        }
        gridMode = FilePrefs.getInt(this, FilePrefs.VIEW, 0) == 1;
        buildUi();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    FileTrash.purge(getApplicationContext(), FilePrefs.getInt(getApplicationContext(), FilePrefs.TRASH_DAYS, 30));
                } catch (Throwable ignored) {
                    // not fatal
                }
            }
        }).start();
        handleIntent(getIntent());
        started = true;
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleIntent(i);
    }

    private void handleIntent(Intent i) {
        String open = i == null ? null : i.getStringExtra("files_open_dir");
        if (open != null) {
            File f = new File(open);
            if (f.isDirectory()) {
                navigate(f);
                return;
            }
        }
        if (i != null && i.getBooleanExtra("files_hint_send", false)) {
            Ui.toastLong(this, "Long-press files to select them, then tap More > Send over Wi-Fi");
        }
        if (FilePrefs.getInt(this, FilePrefs.START, 0) == 1 && mode == M_HOME && !started) {
            navigate(Environment.getExternalStorageDirectory());
            return;
        }
        showHome();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_STORAGE) {
            refreshCurrent();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (started && !jobRunning) {
            refreshCurrent();
        }
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void refreshCurrent() {
        if (mode == M_HOME) {
            buildHome();
            ensureScan();
        } else {
            load();
        }
    }

    @Override
    public void onBackPressed() {
        if (!sel.isEmpty()) {
            clearSelection();
            return;
        }
        if (mode == M_SEARCH) {
            exitSearch();
            return;
        }
        if (mode == M_DIR && dir != null) {
            File root = volumeRootOf(dir);
            File parent = dir.getParentFile();
            if (root != null && !dir.equals(root) && parent != null && parent.canRead()) {
                navigate(parent);
            } else {
                showHome();
            }
            return;
        }
        if (mode != M_HOME) {
            showHome();
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ building the screen

    private LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private void buildUi() {
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(Ui.BG);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        rootFrame.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // header
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(12), dp(4));
        backBtn = new Glyph(this, Glyph.BACK, Ui.BLUE, 0);
        backBtn.setVisibility(View.GONE);
        backBtn.setPadding(dp(2), dp(2), dp(2), dp(2));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                onBackPressed();
            }
        });
        LinearLayout.LayoutParams bp = lp(dp(30), dp(30));
        bp.rightMargin = dp(8);
        header.addView(backBtn, bp);
        titleView = Ui.text(this, "Files", 30, Ui.FG);
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        Glyph sIcon = new Glyph(this, Glyph.SEARCH, Ui.BLUE, 0);
        searchIcon = sIcon;
        sIcon.setPadding(dp(4), dp(4), dp(4), dp(4));
        sIcon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                enterSearch();
            }
        });
        LinearLayout.LayoutParams ip = lp(dp(36), dp(36));
        actions.addView(sIcon, ip);
        viewIcon = new Glyph(this, gridMode ? Glyph.NOTE : Glyph.GRID, Ui.BLUE, 0);
        viewIcon.setPadding(dp(5), dp(5), dp(5), dp(5));
        viewIcon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleView();
            }
        });
        actions.addView(viewIcon, lp(dp(36), dp(36)));
        TextView dots = Ui.text(this, "•••", 17, Ui.BLUE);
        dots.setTypeface(null, Typeface.BOLD);
        dots.setGravity(Gravity.CENTER);
        dots.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showMenu();
            }
        });
        actions.addView(dots, lp(dp(44), dp(36)));
        header.addView(actions);

        selControls = new LinearLayout(this);
        selControls.setGravity(Gravity.CENTER_VERTICAL);
        selControls.setVisibility(View.GONE);
        TextView allBtn = Ui.text(this, "All", 16, Ui.BLUE);
        allBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
        allBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                selectAll();
            }
        });
        selControls.addView(allBtn);
        TextView doneBtn = Ui.text(this, "Done", 16, Ui.BLUE);
        doneBtn.setTypeface(null, Typeface.BOLD);
        doneBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
        doneBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                clearSelection();
            }
        });
        selControls.addView(doneBtn);
        header.addView(selControls);
        column.addView(header);

        // search row
        searchRow = new LinearLayout(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(16), dp(4), dp(8), dp(6));
        searchRow.setVisibility(View.GONE);
        searchEdit = new EditText(this);
        searchEdit.setSingleLine(true);
        searchEdit.setHint("Search files");
        searchEdit.setTextColor(Ui.FG);
        searchEdit.setHintTextColor(Ui.SUB);
        searchEdit.setTextSize(16);
        searchEdit.setInputType(InputType.TYPE_CLASS_TEXT);
        searchEdit.setPadding(dp(14), dp(8), dp(14), dp(8));
        searchEdit.setBackground(Ui.rounded(Ui.TILE, dp(12)));
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(Editable e) {
                main.removeCallbacks(searchRun);
                main.postDelayed(searchRun, 350);
            }
        });
        searchRow.addView(searchEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView cancel = Ui.text(this, "Cancel", 16, Ui.BLUE);
        cancel.setPadding(dp(12), dp(8), dp(8), dp(8));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                exitSearch();
            }
        });
        searchRow.addView(cancel);
        column.addView(searchRow);

        // breadcrumb
        crumbScroll = new HorizontalScrollView(this);
        crumbScroll.setHorizontalScrollBarEnabled(false);
        crumbScroll.setVisibility(View.GONE);
        crumbRow = new LinearLayout(this);
        crumbRow.setGravity(Gravity.CENTER_VERTICAL);
        crumbRow.setPadding(dp(16), dp(2), dp(16), dp(6));
        crumbScroll.addView(crumbRow);
        column.addView(crumbScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        infoLine = Ui.text(this, "", 12, Ui.SUB);
        infoLine.setPadding(dp(20), dp(0), dp(16), dp(6));
        infoLine.setVisibility(View.GONE);
        infoLine.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (filter >= 0) {
                    filter = -1;
                    load();
                }
            }
        });
        column.addView(infoLine);

        // content
        FrameLayout content = new FrameLayout(this);
        column.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        homeScroll = new ScrollView(this);
        homeScroll.setVerticalScrollBarEnabled(false);
        homeBody = new LinearLayout(this);
        homeBody.setOrientation(LinearLayout.VERTICAL);
        homeScroll.addView(homeBody, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(homeScroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(new ColorDrawable(0));
        listView.setCacheColorHint(0);
        listView.setVerticalScrollBarEnabled(false);
        listView.setClipToPadding(false);
        listView.setPadding(0, 0, 0, dp(150));
        listView.setVisibility(View.GONE);
        content.addView(listView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = Ui.text(this, "", 15, Ui.SUB);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(32), dp(40), dp(32), dp(120));
        emptyView.setVisibility(View.GONE);
        content.addView(emptyView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // floating pieces
        pillBar = new LinearLayout(this);
        pillBar.setGravity(Gravity.CENTER);
        pillBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        pillBar.setBackground(Ui.rounded(Ui.light ? 0xF5FFFFFF : 0xF52C2C2E, dp(32)));
        if (Build.VERSION.SDK_INT >= 21) {
            pillBar.setElevation(dp(10));
        }
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        pl.bottomMargin = dp(16);
        rootFrame.addView(pillBar, pl);

        fab = new FrameLayout(this);
        fab.setBackground(Ui.rounded(Ui.BLUE, dp(30)));
        if (Build.VERSION.SDK_INT >= 21) {
            fab.setElevation(dp(8));
        }
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                onFab();
            }
        });
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.RIGHT);
        fl.rightMargin = dp(18);
        fl.bottomMargin = dp(92);
        fab.setVisibility(View.GONE);
        rootFrame.addView(fab, fl);

        banner = new LinearLayout(this);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setPadding(dp(16), dp(8), dp(10), dp(8));
        banner.setBackground(Ui.rounded(Ui.light ? 0xF5FFFFFF : 0xF52C2C2E, dp(22)));
        if (Build.VERSION.SDK_INT >= 21) {
            banner.setElevation(dp(8));
        }
        bannerText = Ui.text(this, "", 13, Ui.FG);
        banner.addView(bannerText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pasteBtn = Ui.text(this, "Paste here", 14, 0xFFFFFFFF);
        pasteBtn.setTypeface(null, Typeface.BOLD);
        pasteBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        pasteBtn.setBackground(Ui.rounded(Ui.BLUE, dp(16)));
        pasteBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                paste();
            }
        });
        banner.addView(pasteBtn);
        TextView clearClip = Ui.text(this, "Clear", 14, Ui.BLUE);
        clearClip.setPadding(dp(12), dp(8), dp(8), dp(8));
        clearClip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                clip.clear();
                updateChrome();
            }
        });
        banner.addView(clearClip);
        banner.setVisibility(View.GONE);
        FrameLayout.LayoutParams bnl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        bnl.leftMargin = dp(16);
        bnl.rightMargin = dp(16);
        bnl.bottomMargin = dp(92);
        rootFrame.addView(banner, bnl);

        progressCard = new LinearLayout(this);
        progressCard.setOrientation(LinearLayout.VERTICAL);
        progressCard.setPadding(dp(16), dp(12), dp(16), dp(12));
        progressCard.setBackground(Ui.rounded(Ui.light ? 0xFAFFFFFF : 0xFA2C2C2E, dp(20)));
        if (Build.VERSION.SDK_INT >= 21) {
            progressCard.setElevation(dp(12));
        }
        LinearLayout progTop = new LinearLayout(this);
        progTop.setGravity(Gravity.CENTER_VERTICAL);
        progTitle = Ui.text(this, "Working", 15, Ui.FG);
        progTitle.setTypeface(null, Typeface.BOLD);
        progTop.addView(progTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView stop = Ui.text(this, "Cancel", 14, Ui.BLUE);
        stop.setPadding(dp(8), dp(4), dp(0), dp(4));
        progTop.addView(stop);
        progressCard.addView(progTop);
        progBar = new FileBar(this);
        LinearLayout.LayoutParams pbp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        pbp.topMargin = dp(8);
        pbp.bottomMargin = dp(6);
        progressCard.addView(progBar, pbp);
        progName = Ui.text(this, "", 12, Ui.SUB);
        progName.setSingleLine(true);
        progName.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        progressCard.addView(progName);
        progressCard.setVisibility(View.GONE);
        final FileOps.Job[] jobHolder = new FileOps.Job[1];
        progressCard.setTag(jobHolder);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (jobHolder[0] != null) {
                    jobHolder[0].cancel = true;
                    progTitle.setText("Cancelling...");
                }
            }
        });
        FrameLayout.LayoutParams prl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        prl.leftMargin = dp(16);
        prl.rightMargin = dp(16);
        prl.bottomMargin = dp(92);
        rootFrame.addView(progressCard, prl);

        setContentView(rootFrame);
        rebuildAdapter();
        updateChrome();
    }

    private void rebuildAdapter() {
        gridMode = FilePrefs.getInt(this, FilePrefs.VIEW, 0) == 1;
        gridCols = Math.max(3, Insets.screen(this).x / dp(112));
        adapter = new RowAdapter();
        listView.setAdapter(adapter);
        viewIcon.setVisibility(mode == M_HOME ? View.GONE : View.VISIBLE);
    }

    private void toggleView() {
        FilePrefs.putInt(this, FilePrefs.VIEW, gridMode ? 0 : 1);
        rebuildAdapter();
        viewIcon = replaceViewIcon();
        updateChrome();
    }

    private Glyph replaceViewIcon() {
        int index = actions.indexOfChild(viewIcon);
        actions.removeView(viewIcon);
        Glyph g = new Glyph(this, gridMode ? Glyph.NOTE : Glyph.GRID, Ui.BLUE, 0);
        g.setPadding(dp(5), dp(5), dp(5), dp(5));
        g.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleView();
            }
        });
        actions.addView(g, index, lp(dp(36), dp(36)));
        return g;
    }

    // ------------------------------------------------------------------ chrome (title, crumbs, bar, fab)

    private boolean selecting() {
        return !sel.isEmpty();
    }

    private String titleForMode() {
        switch (mode) {
            case M_DIR:
                if (dir == null) {
                    return "Files";
                }
                File root = volumeRootOf(dir);
                if (root != null && dir.equals(root)) {
                    return volumeName(root, Environment.getExternalStorageDirectory());
                }
                return dir.getName();
            case M_CAT:
                if (cat == CAT_RECENT) {
                    return "Recent";
                }
                return FileTypes.label(cat);
            case M_TRASH:
                return "Trash";
            case M_SEARCH:
                return "Search";
            default:
                return "Files";
        }
    }

    private void updateChrome() {
        boolean selectingNow = selecting();
        boolean home = mode == M_HOME;
        titleView.setText(selectingNow ? sel.size() + " selected" : titleForMode());
        backBtn.setVisibility(home && !selectingNow ? View.GONE : View.VISIBLE);
        actions.setVisibility(selectingNow ? View.GONE : View.VISIBLE);
        selControls.setVisibility(selectingNow ? View.VISIBLE : View.GONE);
        searchIcon.setVisibility(mode == M_DIR || mode == M_CAT ? View.VISIBLE : View.GONE);
        viewIcon.setVisibility(home ? View.GONE : View.VISIBLE);
        searchRow.setVisibility(mode == M_SEARCH ? View.VISIBLE : View.GONE);
        crumbScroll.setVisibility(mode == M_DIR && !selectingNow ? View.VISIBLE : View.GONE);
        homeScroll.setVisibility(home ? View.VISIBLE : View.GONE);
        listView.setVisibility(home ? View.GONE : View.VISIBLE);
        buildCrumbs();
        updateInfo();
        updateEmpty();
        rebuildBar();
        updateFab();
        updateBanner();
    }

    private void buildCrumbs() {
        crumbRow.removeAllViews();
        if (mode != M_DIR || dir == null) {
            return;
        }
        File root = volumeRootOf(dir);
        ArrayList<File> chain = new ArrayList<File>();
        File cur = dir;
        while (cur != null) {
            chain.add(0, cur);
            if (root != null && cur.equals(root)) {
                break;
            }
            cur = cur.getParentFile();
            if (chain.size() > 40) {
                break;
            }
        }
        File primary = Environment.getExternalStorageDirectory();
        for (int i = 0; i < chain.size(); i++) {
            final File target = chain.get(i);
            boolean last = i == chain.size() - 1;
            String label = (root != null && target.equals(root)) ? volumeName(root, primary)
                    : (target.getName().length() == 0 ? "/" : target.getName());
            TextView t = Ui.text(this, label, 13, last ? Ui.FG : Ui.BLUE);
            if (last) {
                t.setTypeface(null, Typeface.BOLD);
            }
            t.setPadding(dp(6), dp(6), dp(6), dp(6));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    navigate(target);
                }
            });
            crumbRow.addView(t);
            if (!last) {
                crumbRow.addView(Ui.text(this, "›", 15, Ui.SUB));
            }
        }
        crumbScroll.post(new Runnable() {
            @Override public void run() {
                crumbScroll.fullScroll(View.FOCUS_RIGHT);
            }
        });
    }

    private void updateInfo() {
        if (mode == M_HOME || selecting()) {
            infoLine.setVisibility(View.GONE);
            return;
        }
        StringBuilder sb = new StringBuilder();
        if (!loading) {
            sb.append(items.size()).append(items.size() == 1 ? " item" : " items");
        }
        if (mode == M_TRASH) {
            int days = FilePrefs.getInt(this, FilePrefs.TRASH_DAYS, 30);
            sb.append(days > 0 ? "  •  Deleted after " + days + " days" : "  •  Kept until you empty Trash");
        }
        if (filter >= 0) {
            sb.append("  •  Filter: ").append(FileTypes.label(filter)).append(" (tap to clear)");
        }
        infoLine.setText(sb.toString());
        infoLine.setVisibility(sb.length() > 0 ? View.VISIBLE : View.GONE);
    }

    private void updateEmpty() {
        if (mode == M_HOME) {
            emptyView.setVisibility(View.GONE);
            return;
        }
        String msg = null;
        if (loading && items.isEmpty()) {
            msg = "Loading...";
        } else if (loadError != null) {
            msg = loadError;
        } else if (items.isEmpty()) {
            if (mode == M_SEARCH) {
                msg = query.length() == 0 ? "Type a name to search" : "No results";
            } else if (mode == M_TRASH) {
                msg = "Trash is empty";
            } else if (filter >= 0) {
                msg = "Nothing matches this filter";
            } else {
                msg = "This folder is empty";
            }
        }
        emptyView.setText(msg == null ? "" : msg);
        emptyView.setVisibility(msg == null ? View.GONE : View.VISIBLE);
    }

    private void rebuildBar() {
        pillBar.removeAllViews();
        if (selecting()) {
            if (mode == M_TRASH) {
                addTab(Glyph.BACK, "Restore", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        restoreSelected();
                    }
                });
                addTab(Glyph.TRASH, "Delete", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        deleteForeverSelected();
                    }
                });
                addTab(Glyph.CHECK, "All", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        selectAll();
                    }
                });
            } else {
                addTab(Glyph.NOTE, "Copy", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setClip(false);
                    }
                });
                addTab(Glyph.FOLDER, "Move", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setClip(true);
                    }
                });
                addTab(Glyph.GLOBE, "Share", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        FileTransferActivity.shareFiles(FileManagerActivity.this, selFiles());
                    }
                });
                addTab(Glyph.TRASH, "Delete", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        deleteSelected();
                    }
                });
                addTab(Glyph.INFO, "More", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        selectionMore();
                    }
                });
            }
            return;
        }
        addTab(Glyph.HOME, "Home", mode == M_HOME, new View.OnClickListener() {
            @Override public void onClick(View v) {
                showHome();
            }
        });
        addTab(Glyph.FOLDER, "Browse", mode == M_DIR || mode == M_CAT || mode == M_SEARCH, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mode == M_DIR) {
                    return;
                }
                navigate(dir != null && prevMode != M_HOME ? dir : Environment.getExternalStorageDirectory());
            }
        });
        addTab(Glyph.TRASH, "Trash", mode == M_TRASH, new View.OnClickListener() {
            @Override public void onClick(View v) {
                openTrash();
            }
        });
        addTab(Glyph.WIFI, "Transfer", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(FileManagerActivity.this, FileTransferActivity.class));
            }
        });
    }

    private void addTab(int glyph, String label, boolean active, View.OnClickListener l) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(dp(4), dp(6), dp(4), dp(4));
        int c = active ? Ui.BLUE : Ui.SUB;
        t.addView(new Glyph(this, glyph, c, 0), lp(dp(22), dp(22)));
        TextView tv = Ui.text(this, label, 10, c);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(0, dp(2), 0, 0);
        t.addView(tv);
        t.setOnClickListener(l);
        pillBar.addView(t, lp(dp(62), ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void updateFab() {
        fab.removeAllViews();
        if (selecting() || jobRunning || mode == M_SEARCH) {
            fab.setVisibility(View.GONE);
            return;
        }
        if (mode == M_DIR) {
            TextView plus = Ui.text(this, "+", 32, 0xFFFFFFFF);
            plus.setGravity(Gravity.CENTER);
            fab.addView(plus, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            fab.setVisibility(View.VISIBLE);
        } else if (mode == M_HOME) {
            FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER);
            fab.addView(new Glyph(this, Glyph.WIFI, 0xFFFFFFFF, 0), gp);
            fab.setVisibility(View.VISIBLE);
        } else {
            fab.setVisibility(View.GONE);
        }
        FrameLayout.LayoutParams fl = (FrameLayout.LayoutParams) fab.getLayoutParams();
        fl.bottomMargin = banner.getVisibility() == View.VISIBLE ? dp(150) : dp(92);
        fab.setLayoutParams(fl);
    }

    private void updateBanner() {
        boolean show = !clip.isEmpty() && !jobRunning && !selecting();
        banner.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            bannerText.setText(clip.size() + (clip.size() == 1 ? " item" : " items") + (clipMove ? " to move" : " to copy"));
        }
        FrameLayout.LayoutParams fl = (FrameLayout.LayoutParams) fab.getLayoutParams();
        fl.bottomMargin = show ? dp(150) : dp(92);
        fab.setLayoutParams(fl);
    }

    private void onFab() {
        if (mode == M_HOME) {
            startActivity(new Intent(this, FileTransferActivity.class));
        } else if (mode == M_DIR) {
            ArrayList<String> labels = new ArrayList<String>();
            ArrayList<Runnable> acts = new ArrayList<Runnable>();
            labels.add("New folder");
            acts.add(new Runnable() {
                @Override public void run() {
                    createEntry(true);
                }
            });
            labels.add("New text file");
            acts.add(new Runnable() {
                @Override public void run() {
                    createEntry(false);
                }
            });
            showSheet("Create", labels, acts);
        }
    }

    // ------------------------------------------------------------------ navigation

    private void showHome() {
        mode = M_HOME;
        dir = null;
        filter = -1;
        sel.clear();
        loadGen++;
        items.clear();
        loadError = null;
        loading = false;
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateChrome();
        buildHome();
        ensureScan();
    }

    private void navigate(File d) {
        mode = M_DIR;
        dir = d;
        filter = -1;
        sel.clear();
        updateChrome();
        load();
        listView.setSelection(0);
    }

    private void openCategory(int c) {
        if (c == CAT_DOWNLOADS) {
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!dl.exists()) {
                dl.mkdirs();
            }
            navigate(dl);
            return;
        }
        mode = M_CAT;
        cat = c;
        filter = -1;
        sel.clear();
        updateChrome();
        load();
        listView.setSelection(0);
    }

    private void openTrash() {
        mode = M_TRASH;
        filter = -1;
        sel.clear();
        updateChrome();
        load();
        listView.setSelection(0);
    }

    private void enterSearch() {
        prevMode = mode;
        prevDir = dir;
        prevCat = cat;
        searchRoot = (mode == M_DIR && dir != null) ? dir : Environment.getExternalStorageDirectory();
        mode = M_SEARCH;
        query = "";
        searchEdit.setText("");
        sel.clear();
        items.clear();
        adapter.notifyDataSetChanged();
        updateChrome();
        searchEdit.requestFocus();
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.showSoftInput(searchEdit, InputMethodManager.SHOW_IMPLICIT);
        } catch (Throwable ignored) {
            // keyboard is optional
        }
    }

    private void exitSearch() {
        main.removeCallbacks(searchRun);
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(searchEdit.getWindowToken(), 0);
        } catch (Throwable ignored) {
            // ignore
        }
        mode = prevMode;
        dir = prevDir;
        cat = prevCat;
        sel.clear();
        if (mode == M_HOME) {
            showHome();
        } else {
            updateChrome();
            load();
        }
    }

    // ------------------------------------------------------------------ home screen

    private void ensureScan() {
        Scan s = lastScan;
        if (scanning || (s != null && System.currentTimeMillis() - s.when < 90000)) {
            return;
        }
        scanning = true;
        new Thread(new Runnable() {
            @Override public void run() {
                Scan res = new Scan();
                try {
                    String dlPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                            .getAbsolutePath();
                    walkScan(Environment.getExternalStorageDirectory(), res, 0, dlPath);
                    trimRecent(res.recent, 12);
                    res.when = System.currentTimeMillis();
                    lastScan = res;
                } catch (Throwable ignored) {
                    // leave the previous result
                }
                scanning = false;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (mode == M_HOME && !isFinishing()) {
                            buildHome();
                        }
                    }
                });
            }
        }).start();
    }

    private static void trimRecent(ArrayList<Row> list, int keep) {
        Collections.sort(list, new Comparator<Row>() {
            @Override public int compare(Row a, Row b) {
                return a.mod < b.mod ? 1 : (a.mod > b.mod ? -1 : 0);
            }
        });
        while (list.size() > keep) {
            list.remove(list.size() - 1);
        }
    }

    private static void walkScan(File d, Scan s, int depth, String dlPath) {
        if (s.walked > 400000) {
            return;
        }
        File[] kids = d.listFiles();
        if (kids == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - 30L * 86400000L;
        for (File k : kids) {
            String n = k.getName();
            if (k.isDirectory()) {
                if (depth < 20 && !n.equals(".LumenTrash")) {
                    walkScan(k, s, depth + 1, dlPath);
                }
                continue;
            }
            s.walked++;
            long len = k.length();
            int kd = FileTypes.kindOfName(n);
            s.bytes[kd] += len;
            s.counts[kd]++;
            if (k.getAbsolutePath().startsWith(dlPath)) {
                s.downloads += len;
            }
            if (!n.startsWith(".") && k.lastModified() > cutoff && depth > 0 && !k.getAbsolutePath().contains("/Android/")) {
                s.recent.add(makeRow(k, null, false));
                if (s.recent.size() > 600) {
                    trimRecent(s.recent, 40);
                }
            }
        }
    }

    private LinearLayout.LayoutParams cardMargin(LinearLayout card, int top) {
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) card.getLayoutParams();
        p.topMargin = dp(top);
        return p;
    }

    private void buildHome() {
        homeBody.removeAllViews();
        ArrayList<File> vols = volumes();
        File primary = Environment.getExternalStorageDirectory();
        homeBody.addView(new View(this), lp(1, dp(6)));
        for (int i = 0; i < vols.size(); i++) {
            LinearLayout sc = storageCard(vols.get(i), i == 0, primary);
            sc.setLayoutParams(cardMargin(sc, i == 0 ? 0 : 10));
            homeBody.addView(sc);
        }

        homeBody.addView(Ui.header(this, "Categories"));
        Scan s = lastScan;
        LinearLayout tiles = Ui.group(this);
        tiles.setPadding(dp(6), dp(12), dp(6), dp(8));
        LinearLayout r1 = new LinearLayout(this);
        LinearLayout r2 = new LinearLayout(this);
        r1.addView(tile(FileTypes.IMAGE, "Images", s == null ? "" : FileTypes.human(s.bytes[FileTypes.IMAGE]), Glyph.PHOTOS,
                FileTypes.color(FileTypes.IMAGE), FileTypes.IMAGE));
        r1.addView(tile(FileTypes.VIDEO, "Videos", s == null ? "" : FileTypes.human(s.bytes[FileTypes.VIDEO]), Glyph.CAMERA,
                FileTypes.color(FileTypes.VIDEO), FileTypes.VIDEO));
        r1.addView(tile(FileTypes.AUDIO, "Audio", s == null ? "" : FileTypes.human(s.bytes[FileTypes.AUDIO]), Glyph.MUSIC,
                FileTypes.color(FileTypes.AUDIO), FileTypes.AUDIO));
        r1.addView(tile(FileTypes.DOC, "Documents", s == null ? "" : FileTypes.human(s.bytes[FileTypes.DOC]), Glyph.NOTE,
                FileTypes.color(FileTypes.DOC), FileTypes.DOC));
        r2.addView(tile(CAT_DOWNLOADS, "Downloads", s == null ? "" : FileTypes.human(s.downloads), Glyph.DOWNLOAD,
                0xFF30B0C7, CAT_DOWNLOADS));
        r2.addView(tile(FileTypes.APK, "APKs", s == null ? "" : FileTypes.human(s.bytes[FileTypes.APK]), Glyph.GRID,
                FileTypes.color(FileTypes.APK), FileTypes.APK));
        r2.addView(tile(FileTypes.ARCHIVE, "Archives", s == null ? "" : FileTypes.human(s.bytes[FileTypes.ARCHIVE]), Glyph.SHIELD,
                FileTypes.color(FileTypes.ARCHIVE), FileTypes.ARCHIVE));
        r2.addView(tile(CAT_RECENT, "Recent", "Last 30 days", Glyph.CLOCK, 0xFFFF6B3D, CAT_RECENT));
        tiles.addView(r1);
        tiles.addView(r2);
        homeBody.addView(tiles);

        homeBody.addView(Ui.header(this, "Quick access"));
        LinearLayout quick = Ui.group(this);
        for (int i = 0; i < vols.size(); i++) {
            final File vol = vols.get(i);
            Ui.addTo(quick, Ui.row(this, Glyph.FOLDER, 0xFF0A84FF, volumeName(vol, primary), vol.getAbsolutePath(),
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            navigate(vol);
                        }
                    }));
        }
        int trashCount = FileTrash.list(getApplicationContext()).size();
        Ui.addTo(quick, Ui.row(this, Glyph.TRASH, 0xFFFF453A, "Trash",
                trashCount == 0 ? "Empty" : trashCount + (trashCount == 1 ? " item" : " items"), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        openTrash();
                    }
                }));
        Ui.addTo(quick, Ui.row(this, Glyph.WIFI, 0xFF5E5CE6, "Wi-Fi transfer", "Send and receive files with any phone's browser",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(FileManagerActivity.this, FileTransferActivity.class));
                    }
                }));
        Ui.addTo(quick, Ui.row(this, Glyph.BOLT, 0xFFFF9F0A, "Clean junk", "Cache and thumbnails from every app",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        clean();
                    }
                }));
        Ui.addTo(quick, Ui.row(this, Glyph.GEAR, 0xFF8E8E93, "Files settings", "View, sorting, Trash and transfer",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(FileManagerActivity.this, FileSettingsActivity.class));
                    }
                }));
        homeBody.addView(quick);

        if (s != null && !s.recent.isEmpty()) {
            homeBody.addView(Ui.header(this, "Recent files"));
            LinearLayout rec = Ui.group(this);
            int shown = 0;
            for (final Row rr : s.recent) {
                if (shown++ >= 8) {
                    break;
                }
                Ui.addTo(rec, Ui.row(this, FileTypes.glyph(rr.kind), FileTypes.color(rr.kind), rr.name,
                        FileTypes.human(rr.size) + "  •  " + fmtDate(rr.mod), new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                openFile(rr.f);
                            }
                        }));
            }
            homeBody.addView(rec);
        }
        homeBody.addView(new View(this), lp(1, dp(150)));
    }

    private static String fmtDate(long ms) {
        return DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(ms));
    }

    private View tile(int id, String label, String sub, int glyph, int color, final int target) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(dp(2), dp(6), dp(2), dp(8));
        t.setBackground(Ui.pressed(0, Ui.PRESS));
        t.addView(new Glyph(this, glyph, 0xFFFFFFFF, color), lp(dp(46), dp(46)));
        TextView l = Ui.text(this, label, 12, Ui.FG);
        l.setGravity(Gravity.CENTER);
        l.setSingleLine(true);
        l.setPadding(0, dp(6), 0, 0);
        t.addView(l);
        TextView sv = Ui.text(this, sub, 10, Ui.SUB);
        sv.setGravity(Gravity.CENTER);
        sv.setSingleLine(true);
        t.addView(sv);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openCategory(target);
            }
        });
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return t;
    }

    private LinearLayout storageCard(final File vol, boolean isPrimary, File primary) {
        LinearLayout card = Ui.group(this);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        long total = isPrimary ? StorageCleaner.totalBytes() : vol.getTotalSpace();
        long free = isPrimary ? StorageCleaner.freeBytes() : vol.getUsableSpace();
        long used = Math.max(0, total - free);
        TextView name = Ui.text(this, volumeName(vol, primary), 17, Ui.FG);
        name.setTypeface(null, Typeface.BOLD);
        card.addView(name);
        TextView line = Ui.text(this, FileTypes.human(used) + " used of " + FileTypes.human(total) + "  •  "
                + FileTypes.human(free) + " free", 13, Ui.SUB);
        line.setPadding(0, dp(2), 0, dp(10));
        card.addView(line);
        FileBar bar = new FileBar(this);
        card.addView(bar, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
        Scan s = lastScan;
        if (isPrimary && s != null && total > 0) {
            int[] order = {FileTypes.IMAGE, FileTypes.VIDEO, FileTypes.AUDIO, FileTypes.DOC, FileTypes.APK,
                    FileTypes.ARCHIVE, FileTypes.OTHER};
            float[] fr = new float[order.length + 1];
            int[] cols = new int[order.length + 1];
            long counted = 0;
            for (int i = 0; i < order.length; i++) {
                fr[i] = s.bytes[order[i]] / (float) total;
                cols[i] = FileTypes.color(order[i]);
                counted += s.bytes[order[i]];
            }
            long sys = Math.max(0, used - counted);
            fr[order.length] = sys / (float) total;
            cols[order.length] = 0xFF636366;
            bar.setSegments(fr, cols);
            LinearLayout legend = new LinearLayout(this);
            legend.setOrientation(LinearLayout.VERTICAL);
            legend.setPadding(0, dp(10), 0, 0);
            LinearLayout rowL = null;
            int inRow = 0;
            for (int i = 0; i <= order.length; i++) {
                long bytes = i < order.length ? s.bytes[order[i]] : sys;
                if (bytes <= 0) {
                    continue;
                }
                if (rowL == null || inRow == 2) {
                    rowL = new LinearLayout(this);
                    legend.addView(rowL, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    inRow = 0;
                }
                String lbl = i < order.length ? FileTypes.label(order[i]) : "System and apps";
                LinearLayout cell = new LinearLayout(this);
                cell.setGravity(Gravity.CENTER_VERTICAL);
                cell.setPadding(0, dp(3), 0, dp(3));
                View dot = new View(this);
                dot.setBackground(Ui.rounded(cols[i], dp(5)));
                LinearLayout.LayoutParams dotp = lp(dp(10), dp(10));
                dotp.rightMargin = dp(6);
                cell.addView(dot, dotp);
                cell.addView(Ui.text(this, lbl + "  " + FileTypes.human(bytes), 12, Ui.SUB));
                rowL.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                inRow++;
            }
            card.addView(legend);
        } else if (isPrimary) {
            bar.setProgress(total == 0 ? 0f : used / (float) total, Ui.BLUE);
            TextView an = Ui.text(this, scanning ? "Analyzing storage..." : "", 12, Ui.SUB);
            an.setPadding(0, dp(8), 0, 0);
            card.addView(an);
        } else {
            bar.setProgress(total == 0 ? 0f : used / (float) total, Ui.BLUE);
        }
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                navigate(vol);
            }
        });
        return card;
    }

    // ------------------------------------------------------------------ loading lists

    private static Comparator<Row> comparator(final int key, final boolean desc, final boolean dirsFirst) {
        return new Comparator<Row>() {
            @Override public int compare(Row a, Row b) {
                if (dirsFirst && a.dir != b.dir) {
                    return a.dir ? -1 : 1;
                }
                int r;
                switch (key) {
                    case 1:
                        r = a.mod < b.mod ? -1 : (a.mod > b.mod ? 1 : 0);
                        break;
                    case 2:
                        r = a.size < b.size ? -1 : (a.size > b.size ? 1 : 0);
                        break;
                    case 3:
                        r = a.ext.compareTo(b.ext);
                        if (r == 0) {
                            r = a.name.compareToIgnoreCase(b.name);
                        }
                        break;
                    default:
                        r = a.name.compareToIgnoreCase(b.name);
                        break;
                }
                return desc ? -r : r;
            }
        };
    }

    private void load() {
        if (mode == M_HOME) {
            buildHome();
            return;
        }
        final int gen = ++loadGen;
        loading = true;
        loadError = null;
        final int m = mode;
        final File d = dir;
        final int c = cat;
        final String q = query;
        final File base = searchRoot;
        final int flt = filter;
        final boolean hid = Cfg.bool(this, FilePrefs.HIDDEN, false);
        final int key = FilePrefs.getInt(this, FilePrefs.SORT, 0);
        final boolean desc = Cfg.bool(this, FilePrefs.DESC, false);
        final boolean dirsFirst = Cfg.bool(this, FilePrefs.DIRS_FIRST, true);
        updateEmpty();
        updateInfo();
        new Thread(new Runnable() {
            @Override public void run() {
                Loaded res;
                try {
                    res = doLoad(m, d, c, q, base, flt, hid, key, desc, dirsFirst);
                } catch (Throwable t) {
                    res = new Loaded();
                    res.error = "Could not load: " + t.getMessage();
                }
                final Loaded fin = res;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (gen != loadGen || isFinishing()) {
                            return;
                        }
                        items.clear();
                        items.addAll(fin.rows);
                        loading = false;
                        loadError = fin.error;
                        adapter.notifyDataSetChanged();
                        updateInfo();
                        updateEmpty();
                    }
                });
            }
        }).start();
    }

    private Loaded doLoad(int m, File d, int c, String q, File base, int flt, boolean hid, int key, boolean desc,
                          boolean dirsFirst) {
        Loaded out = new Loaded();
        if (m == M_DIR) {
            File[] kids = d == null ? null : d.listFiles();
            if (kids == null) {
                out.error = "Can't open this folder. If this is new, allow storage access for Lumen in system settings.";
                return out;
            }
            for (File k : kids) {
                if (!hid && k.getName().startsWith(".")) {
                    continue;
                }
                Row r = makeRow(k, null, true);
                if (flt >= 0 && r.kind != flt) {
                    continue;
                }
                out.rows.add(r);
            }
            Collections.sort(out.rows, comparator(key, desc, dirsFirst));
        } else if (m == M_TRASH) {
            for (FileTrash.Entry e : FileTrash.list(getApplicationContext())) {
                Row r = makeRow(e.file, new File(e.original).getName(), false);
                r.trash = e;
                r.mod = e.deleted;
                if (r.dir) {
                    r.count = 0;
                }
                out.rows.add(r);
            }
            trimRecent(out.rows, Integer.MAX_VALUE);
        } else if (m == M_CAT) {
            ArrayList<File> roots = volumes();
            if (c == CAT_RECENT) {
                long cutoff = System.currentTimeMillis() - 30L * 86400000L;
                for (File root : roots) {
                    collectRecent(root, 0, cutoff, hid, out.rows);
                }
                trimRecent(out.rows, 300);
            } else {
                for (File root : roots) {
                    collect(root, 0, c, hid, out.rows, 6000);
                }
                Collections.sort(out.rows, comparator(key, desc, false));
            }
        } else if (m == M_SEARCH) {
            if (q.length() > 0 && base != null) {
                searchWalk(base, 0, q.toLowerCase(), hid, out.rows, 800);
                Collections.sort(out.rows, comparator(0, false, true));
            }
        }
        return out;
    }

    private void collect(File d, int depth, int wantKind, boolean hid, ArrayList<Row> out, int cap) {
        if (out.size() >= cap) {
            return;
        }
        File[] kids = d.listFiles();
        if (kids == null) {
            return;
        }
        for (File k : kids) {
            if (out.size() >= cap) {
                return;
            }
            String n = k.getName();
            if (k.isDirectory()) {
                if (depth >= 20 || n.equals(".LumenTrash") || (!hid && n.startsWith(".")) || (depth == 0 && n.equals("Android"))) {
                    continue;
                }
                collect(k, depth + 1, wantKind, hid, out, cap);
            } else {
                if (!hid && n.startsWith(".")) {
                    continue;
                }
                if (FileTypes.kindOfName(n) == wantKind) {
                    out.add(makeRow(k, null, false));
                }
            }
        }
    }

    private void collectRecent(File d, int depth, long cutoff, boolean hid, ArrayList<Row> out) {
        File[] kids = d.listFiles();
        if (kids == null) {
            return;
        }
        for (File k : kids) {
            String n = k.getName();
            if (k.isDirectory()) {
                if (depth >= 20 || n.equals(".LumenTrash") || (!hid && n.startsWith(".")) || (depth == 0 && n.equals("Android"))) {
                    continue;
                }
                collectRecent(k, depth + 1, cutoff, hid, out);
            } else {
                if (!hid && n.startsWith(".")) {
                    continue;
                }
                if (k.lastModified() > cutoff) {
                    out.add(makeRow(k, null, false));
                    if (out.size() > 3000) {
                        trimRecent(out, 300);
                    }
                }
            }
        }
    }

    private void searchWalk(File d, int depth, String q, boolean hid, ArrayList<Row> out, int cap) {
        File[] kids = d.listFiles();
        if (kids == null) {
            return;
        }
        for (File k : kids) {
            if (out.size() >= cap) {
                return;
            }
            String n = k.getName();
            if (!hid && n.startsWith(".")) {
                continue;
            }
            if (n.equals(".LumenTrash")) {
                continue;
            }
            if (n.toLowerCase().contains(q)) {
                out.add(makeRow(k, null, false));
            }
            if (k.isDirectory() && depth < 20) {
                searchWalk(k, depth + 1, q, hid, out, cap);
            }
        }
    }

    // ------------------------------------------------------------------ list adapter and cells

    private final class Cell {
        LinearLayout root;
        FrameLayout thumb;
        ImageView img;
        TextView name;
        TextView sub;
        TextView check;
        Row row;
    }

    private final class Holder {
        int cols;
        Cell[] cells;
    }

    private Cell buildCell(final boolean grid) {
        final Cell c = new Cell();
        c.root = new LinearLayout(this);
        c.root.setPadding(dp(grid ? 4 : 10), dp(grid ? 8 : 6), dp(grid ? 4 : 10), dp(grid ? 8 : 6));
        int ts = dp(grid ? 76 : 46);
        c.thumb = new FrameLayout(this);
        c.thumb.addView(new Glyph(this, Glyph.NOTE, 0xFFFFFFFF, 0xFF8E8E93), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        c.img = new ImageView(this);
        c.img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        c.img.setVisibility(View.GONE);
        c.thumb.addView(c.img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        c.check = Ui.text(this, "", 12, 0xFFFFFFFF);
        c.check.setGravity(Gravity.CENTER);
        c.check.setTypeface(null, Typeface.BOLD);
        c.check.setVisibility(View.GONE);
        c.thumb.addView(c.check, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.BOTTOM | Gravity.RIGHT));
        c.name = Ui.text(this, "", grid ? 12 : 15, Ui.FG);
        c.sub = Ui.text(this, "", grid ? 10 : 12, Ui.SUB);
        c.sub.setSingleLine(true);
        c.sub.setEllipsize(TextUtils.TruncateAt.END);
        if (grid) {
            c.root.setOrientation(LinearLayout.VERTICAL);
            c.root.setGravity(Gravity.CENTER_HORIZONTAL);
            c.name.setGravity(Gravity.CENTER);
            c.name.setMaxLines(2);
            c.name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            c.sub.setGravity(Gravity.CENTER);
            c.root.addView(c.thumb, lp(ts, ts));
            LinearLayout.LayoutParams np = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            np.topMargin = dp(4);
            c.root.addView(c.name, np);
            c.root.addView(c.sub, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            c.root.setOrientation(LinearLayout.HORIZONTAL);
            c.root.setGravity(Gravity.CENTER_VERTICAL);
            c.name.setSingleLine(true);
            c.name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            LinearLayout.LayoutParams tp = lp(ts, ts);
            tp.rightMargin = dp(12);
            c.root.addView(c.thumb, tp);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(c.name);
            col.addView(c.sub);
            c.root.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        c.root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (c.row != null) {
                    onItemClick(c.row);
                }
            }
        });
        c.root.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (c.row != null) {
                    toggleSelect(c.row);
                }
                return true;
            }
        });
        return c;
    }

    private void bindCell(Cell c, Row r, boolean grid) {
        c.row = r;
        c.name.setText(r.name);
        String subText;
        if (mode == M_TRASH) {
            subText = "Deleted " + fmtDate(r.mod);
        } else if (mode == M_SEARCH || mode == M_CAT) {
            File par = r.f.getParentFile();
            subText = (r.dir ? "" : FileTypes.human(r.size) + "  •  ") + (par == null ? "" : par.getName());
        } else if (r.dir) {
            subText = r.count + (r.count == 1 ? " item" : " items") + (grid ? "" : "  •  " + fmtDate(r.mod));
        } else {
            subText = FileTypes.human(r.size) + (grid ? "" : "  •  " + fmtDate(r.mod));
        }
        c.sub.setText(subText);
        c.thumb.removeViewAt(0);
        c.thumb.addView(new Glyph(this, FileTypes.glyph(r.kind), 0xFFFFFFFF, FileTypes.color(r.kind)), 0,
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        c.img.setImageDrawable(null);
        c.img.setVisibility(View.GONE);
        c.img.setTag(null);
        if (!r.dir && (r.kind == FileTypes.IMAGE || r.kind == FileTypes.VIDEO || r.kind == FileTypes.APK)
                && Cfg.bool(this, FilePrefs.THUMBS, true)) {
            Thumbs.load(getApplicationContext(), r.f, r.kind, c.img, dp(grid ? 96 : 56), main);
        }
        boolean isSel = sel.contains(r.f.getAbsolutePath());
        c.root.setBackground(isSel ? Ui.rounded(0x330A84FF, dp(12)) : Ui.pressed(0, Ui.PRESS));
        if (selecting()) {
            c.check.setVisibility(View.VISIBLE);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            if (isSel) {
                g.setColor(Ui.BLUE);
                g.setStroke(dp(2), 0xFFFFFFFF);
                c.check.setText("✓");
            } else {
                g.setColor(0x66000000);
                g.setStroke(dp(2), 0xFFFFFFFF);
                c.check.setText("");
            }
            c.check.setBackground(g);
        } else {
            c.check.setVisibility(View.GONE);
        }
    }

    private final class RowAdapter extends BaseAdapter {
        private final boolean grid = gridMode;
        private final int cols = gridMode ? gridCols : 1;

        @Override public int getCount() {
            return (items.size() + cols - 1) / cols;
        }

        @Override public Object getItem(int position) {
            return null;
        }

        @Override public long getItemId(int position) {
            return position;
        }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            View v;
            Holder h;
            if (convertView != null && convertView.getTag() instanceof Holder) {
                v = convertView;
                h = (Holder) convertView.getTag();
            } else {
                LinearLayout rowLayout = new LinearLayout(FileManagerActivity.this);
                rowLayout.setPadding(grid ? dp(10) : dp(6), 0, grid ? dp(10) : dp(6), 0);
                h = new Holder();
                h.cols = cols;
                h.cells = new Cell[cols];
                for (int i = 0; i < cols; i++) {
                    Cell cell = buildCell(grid);
                    h.cells[i] = cell;
                    rowLayout.addView(cell.root, grid
                            ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                v = rowLayout;
                v.setTag(h);
            }
            for (int i = 0; i < cols; i++) {
                int idx = position * cols + i;
                if (idx < items.size()) {
                    h.cells[i].root.setVisibility(View.VISIBLE);
                    bindCell(h.cells[i], items.get(idx), grid);
                } else {
                    h.cells[i].root.setVisibility(View.INVISIBLE);
                    h.cells[i].row = null;
                }
            }
            return v;
        }
    }

    // ------------------------------------------------------------------ thumbnails

    private static final class Thumbs {
        static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(
                Math.max(2 * 1024 * 1024, (int) (Runtime.getRuntime().maxMemory() / 12))) {
            @Override protected int sizeOf(String k, Bitmap v) {
                return v.getByteCount();
            }
        };
        static final ExecutorService POOL = Executors.newFixedThreadPool(2);

        static void load(final Context ctx, final File f, final int kind, final ImageView iv, final int px, final Handler h) {
            final String key = f.getAbsolutePath() + "|" + f.lastModified() + "|" + px;
            iv.setTag(key);
            Bitmap hit = CACHE.get(key);
            if (hit != null) {
                iv.setImageBitmap(hit);
                iv.setVisibility(View.VISIBLE);
                return;
            }
            POOL.execute(new Runnable() {
                @Override public void run() {
                    if (!key.equals(iv.getTag())) {
                        return;
                    }
                    Bitmap bm = null;
                    try {
                        bm = decode(ctx, f, kind, px);
                    } catch (Throwable ignored) {
                        bm = null;
                    }
                    if (bm == null) {
                        return;
                    }
                    CACHE.put(key, bm);
                    final Bitmap shown = bm;
                    h.post(new Runnable() {
                        @Override public void run() {
                            if (key.equals(iv.getTag())) {
                                iv.setImageBitmap(shown);
                                iv.setVisibility(View.VISIBLE);
                            }
                        }
                    });
                }
            });
        }

        static Bitmap decode(Context ctx, File f, int kind, int px) {
            String path = f.getAbsolutePath();
            if (kind == FileTypes.IMAGE) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(path, o);
                if (o.outWidth <= 0 || o.outHeight <= 0) {
                    return null;
                }
                int s = 1;
                while (o.outWidth / (s * 2) >= px && o.outHeight / (s * 2) >= px) {
                    s *= 2;
                }
                o.inJustDecodeBounds = false;
                o.inSampleSize = s;
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                return BitmapFactory.decodeFile(path, o);
            }
            if (kind == FileTypes.VIDEO) {
                return ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
            }
            if (kind == FileTypes.APK) {
                PackageManager pm = ctx.getPackageManager();
                PackageInfo pi = pm.getPackageArchiveInfo(path, 0);
                if (pi == null || pi.applicationInfo == null) {
                    return null;
                }
                ApplicationInfo ai = pi.applicationInfo;
                ai.sourceDir = path;
                ai.publicSourceDir = path;
                Drawable d = ai.loadIcon(pm);
                if (d instanceof BitmapDrawable) {
                    return ((BitmapDrawable) d).getBitmap();
                }
                int side = Math.max(48, px);
                Bitmap bm = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(bm);
                d.setBounds(0, 0, side, side);
                d.draw(cv);
                return bm;
            }
            return null;
        }
    }

    // ------------------------------------------------------------------ selection

    private ArrayList<Row> selRows() {
        ArrayList<Row> out = new ArrayList<Row>();
        for (Row r : items) {
            if (sel.contains(r.f.getAbsolutePath())) {
                out.add(r);
            }
        }
        return out;
    }

    private ArrayList<File> selFiles() {
        ArrayList<File> out = new ArrayList<File>();
        for (Row r : selRows()) {
            out.add(r.f);
        }
        return out;
    }

    private void onItemClick(Row r) {
        if (selecting()) {
            toggleSelect(r);
            return;
        }
        if (mode == M_TRASH) {
            trashItemSheet(r);
            return;
        }
        if (r.dir) {
            navigate(r.f);
        } else {
            openFile(r.f);
        }
    }

    private void toggleSelect(Row r) {
        String p = r.f.getAbsolutePath();
        if (!sel.remove(p)) {
            sel.add(p);
        }
        adapter.notifyDataSetChanged();
        updateChrome();
    }

    private void clearSelection() {
        sel.clear();
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateChrome();
    }

    private void selectAll() {
        for (Row r : items) {
            sel.add(r.f.getAbsolutePath());
        }
        adapter.notifyDataSetChanged();
        updateChrome();
    }

    // ------------------------------------------------------------------ jobs

    private interface Body {
        String run(FileOps.Job j) throws Exception;
    }

    private void startJob(String label, final Body body) {
        if (jobRunning) {
            Ui.toast(this, "Another operation is still running");
            return;
        }
        jobRunning = true;
        final FileOps.Job job = new FileOps.Job();
        FileOps.Job[] holder = (FileOps.Job[]) progressCard.getTag();
        holder[0] = job;
        progTitle.setText(label);
        progName.setText("");
        progBar.setProgress(0f, Ui.BLUE);
        progressCard.setVisibility(View.VISIBLE);
        updateBanner();
        updateFab();
        final Runnable[] ticker = new Runnable[1];
        ticker[0] = new Runnable() {
            @Override public void run() {
                if (!jobRunning) {
                    return;
                }
                long tot = job.total;
                float frac = tot > 0 ? Math.min(1f, job.done / (float) tot) : 0f;
                progBar.setProgress(frac, Ui.BLUE);
                progName.setText(job.name + (tot > 0 ? "   " + FileTypes.human(job.done) + " / " + FileTypes.human(tot) : ""));
                main.postDelayed(ticker[0], 150);
            }
        };
        main.postDelayed(ticker[0], 150);
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                try {
                    msg = body.run(job);
                } catch (Throwable t) {
                    msg = job.cancel ? "Cancelled" : "Failed: " + t.getMessage();
                }
                final String shownMsg = msg;
                main.post(new Runnable() {
                    @Override public void run() {
                        jobRunning = false;
                        progressCard.setVisibility(View.GONE);
                        Ui.toastLong(FileManagerActivity.this, shownMsg);
                        sel.clear();
                        Scan old = lastScan;
                        if (old != null) {
                            old.when = 0;
                        }
                        if (isFinishing()) {
                            return;
                        }
                        updateChrome();
                        refreshCurrent();
                    }
                });
            }
        }).start();
    }

    private void setClip(boolean move) {
        clip = selFiles();
        clipMove = move;
        sel.clear();
        adapter.notifyDataSetChanged();
        updateChrome();
        Ui.toast(this, "Open the destination folder, then tap Paste here");
    }

    private void paste() {
        if (mode != M_DIR || dir == null) {
            Ui.toast(this, "Open the folder you want to paste into");
            return;
        }
        if (clip.isEmpty()) {
            return;
        }
        final ArrayList<File> src = new ArrayList<File>(clip);
        final boolean mv = clipMove;
        final File target = dir;
        if (mv) {
            clip.clear();
        }
        startJob(mv ? "Moving" : "Copying", new Body() {
            @Override public String run(FileOps.Job j) throws Exception {
                long totalBytes = 0;
                for (File f : src) {
                    totalBytes += FileOps.treeSize(f);
                }
                j.total = totalBytes;
                byte[] buf = new byte[65536];
                int okCount = 0;
                int skipped = 0;
                for (File g : src) {
                    if (j.cancel) {
                        break;
                    }
                    if (!g.exists()) {
                        continue;
                    }
                    if ((g.isDirectory() && FileOps.isInside(g, target)) || (mv && target.equals(g.getParentFile()))) {
                        skipped++;
                        continue;
                    }
                    File dst = FileOps.uniqueFile(target, g.getName());
                    if (mv) {
                        FileOps.move(g, dst, j, buf);
                    } else {
                        FileOps.copyTree(g, dst, j, buf);
                    }
                    okCount++;
                }
                return (mv ? "Moved " : "Copied ") + okCount + (okCount == 1 ? " item" : " items")
                        + (skipped > 0 ? " (" + skipped + " skipped)" : "");
            }
        });
    }

    // ------------------------------------------------------------------ delete, trash

    private void deleteSelected() {
        final ArrayList<File> files = selFiles();
        if (files.isEmpty()) {
            return;
        }
        final boolean toTrash = Cfg.bool(this, FilePrefs.TRASH_ON, true);
        if (!Cfg.bool(this, FilePrefs.CONFIRM, true)) {
            deleteFiles(files, toTrash);
            return;
        }
        String title = files.size() == 1 ? "Delete " + files.get(0).getName() + "?" : "Delete " + files.size() + " items?";
        new IosDialog.Builder(this).setTitle(title)
                .setMessage(toTrash ? "They move to Trash, where you can restore them." : "This cannot be undone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        deleteFiles(files, toTrash);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void deleteFiles(final ArrayList<File> files, final boolean toTrash) {
        startJob("Deleting", new Body() {
            @Override public String run(FileOps.Job j) throws Exception {
                j.total = files.size();
                Context ac = getApplicationContext();
                int fail = 0;
                for (File f : files) {
                    if (j.cancel) {
                        break;
                    }
                    j.name = f.getName();
                    boolean ok;
                    if (toTrash && !FileTrash.isInTrash(f)) {
                        ok = FileTrash.trash(ac, f);
                    } else {
                        ok = FileOps.deleteTree(f);
                    }
                    if (!ok) {
                        fail++;
                    }
                    j.done++;
                }
                return (toTrash ? "Moved to Trash: " : "Deleted: ") + (files.size() - fail) + (fail > 0 ? ", failed: " + fail : "");
            }
        });
    }

    private void restoreSelected() {
        restoreRows(selRows());
    }

    private void restoreRows(final ArrayList<Row> rows) {
        startJob("Restoring", new Body() {
            @Override public String run(FileOps.Job j) throws Exception {
                j.total = rows.size();
                int ok = 0;
                for (Row r : rows) {
                    j.name = r.name;
                    if (r.trash != null && FileTrash.restore(getApplicationContext(), r.trash) != null) {
                        ok++;
                    }
                    j.done++;
                }
                return "Restored " + ok + (ok == 1 ? " item" : " items");
            }
        });
    }

    private void deleteForeverSelected() {
        deleteForeverRows(selRows());
    }

    private void deleteForeverRows(final ArrayList<Row> rows) {
        new IosDialog.Builder(this).setTitle("Delete " + rows.size() + (rows.size() == 1 ? " item" : " items") + " forever?")
                .setMessage("This cannot be undone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        startJob("Deleting", new Body() {
                            @Override public String run(FileOps.Job j) throws Exception {
                                j.total = rows.size();
                                for (Row r : rows) {
                                    j.name = r.name;
                                    if (r.trash != null) {
                                        FileTrash.deleteForever(getApplicationContext(), r.trash);
                                    }
                                    j.done++;
                                }
                                return "Deleted " + rows.size() + (rows.size() == 1 ? " item" : " items");
                            }
                        });
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void trashItemSheet(final Row r) {
        ArrayList<String> labels = new ArrayList<String>();
        ArrayList<Runnable> acts = new ArrayList<Runnable>();
        labels.add("Restore");
        acts.add(new Runnable() {
            @Override public void run() {
                ArrayList<Row> one = new ArrayList<Row>();
                one.add(r);
                restoreRows(one);
            }
        });
        labels.add("Delete forever");
        acts.add(new Runnable() {
            @Override public void run() {
                ArrayList<Row> one = new ArrayList<Row>();
                one.add(r);
                deleteForeverRows(one);
            }
        });
        showSheet(r.name, labels, acts);
    }

    private void emptyTrash() {
        new IosDialog.Builder(this).setTitle("Empty Trash?").setMessage("Everything in Trash is deleted for good.")
                .setPositiveButton("Empty", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        startJob("Emptying Trash", new Body() {
                            @Override public String run(FileOps.Job j) throws Exception {
                                FileTrash.empty(getApplicationContext());
                                return "Trash emptied";
                            }
                        });
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    // ------------------------------------------------------------------ menus and sheets

    private void showSheet(String title, ArrayList<String> labels, final ArrayList<Runnable> acts) {
        new IosDialog.Builder(this).setTitle(title).setItems(labels.toArray(new CharSequence[labels.size()]),
                new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which >= 0 && which < acts.size()) {
                            acts.get(which).run();
                        }
                    }
                }).show();
    }

    private void showMenu() {
        ArrayList<String> labels = new ArrayList<String>();
        ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (mode != M_HOME && !items.isEmpty()) {
            labels.add("Select all");
            acts.add(new Runnable() {
                @Override public void run() {
                    selectAll();
                }
            });
        }
        if (mode == M_DIR || mode == M_CAT) {
            labels.add("Sort by...");
            acts.add(new Runnable() {
                @Override public void run() {
                    sortSheet();
                }
            });
        }
        if (mode == M_DIR) {
            labels.add("Filter by type...");
            acts.add(new Runnable() {
                @Override public void run() {
                    filterSheet();
                }
            });
        }
        if (mode != M_HOME && mode != M_TRASH) {
            final boolean hidden = Cfg.bool(this, FilePrefs.HIDDEN, false);
            labels.add(hidden ? "Hide hidden files" : "Show hidden files");
            acts.add(new Runnable() {
                @Override public void run() {
                    Cfg.putBool(FileManagerActivity.this, FilePrefs.HIDDEN, !hidden);
                    load();
                }
            });
        }
        if (mode != M_HOME) {
            labels.add(gridMode ? "Switch to list view" : "Switch to grid view");
            acts.add(new Runnable() {
                @Override public void run() {
                    toggleView();
                }
            });
        }
        if (mode == M_TRASH) {
            labels.add("Empty Trash");
            acts.add(new Runnable() {
                @Override public void run() {
                    emptyTrash();
                }
            });
        }
        labels.add("Clean junk files");
        acts.add(new Runnable() {
            @Override public void run() {
                clean();
            }
        });
        labels.add("Wi-Fi transfer");
        acts.add(new Runnable() {
            @Override public void run() {
                startActivity(new Intent(FileManagerActivity.this, FileTransferActivity.class));
            }
        });
        labels.add("Files settings");
        acts.add(new Runnable() {
            @Override public void run() {
                startActivity(new Intent(FileManagerActivity.this, FileSettingsActivity.class));
            }
        });
        showSheet("Files", labels, acts);
    }

    private void sortSheet() {
        final int key = FilePrefs.getInt(this, FilePrefs.SORT, 0);
        final boolean desc = Cfg.bool(this, FilePrefs.DESC, false);
        final boolean dirsFirst = Cfg.bool(this, FilePrefs.DIRS_FIRST, true);
        String[] names = {"Name", "Date modified", "Size", "Type"};
        ArrayList<String> labels = new ArrayList<String>();
        ArrayList<Runnable> acts = new ArrayList<Runnable>();
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            labels.add((key == i ? "✓  " : "     ") + names[i]);
            acts.add(new Runnable() {
                @Override public void run() {
                    FilePrefs.putInt(FileManagerActivity.this, FilePrefs.SORT, which);
                    load();
                }
            });
        }
        labels.add("Order: " + (desc ? "Descending" : "Ascending") + " (tap to switch)");
        acts.add(new Runnable() {
            @Override public void run() {
                Cfg.putBool(FileManagerActivity.this, FilePrefs.DESC, !desc);
                load();
            }
        });
        labels.add("Folders first: " + (dirsFirst ? "On" : "Off"));
        acts.add(new Runnable() {
            @Override public void run() {
                Cfg.putBool(FileManagerActivity.this, FilePrefs.DIRS_FIRST, !dirsFirst);
                load();
            }
        });
        showSheet("Sort by", labels, acts);
    }

    private void filterSheet() {
        final int[] kinds = {-1, FileTypes.FOLDER, FileTypes.IMAGE, FileTypes.VIDEO, FileTypes.AUDIO, FileTypes.DOC,
                FileTypes.APK, FileTypes.ARCHIVE};
        String[] names = {"All files", "Folders", "Images", "Videos", "Audio", "Documents", "APKs", "Archives"};
        ArrayList<String> labels = new ArrayList<String>();
        ArrayList<Runnable> acts = new ArrayList<Runnable>();
        for (int i = 0; i < kinds.length; i++) {
            final int kindValue = kinds[i];
            labels.add((filter == kindValue ? "✓  " : "     ") + names[i]);
            acts.add(new Runnable() {
                @Override public void run() {
                    filter = kindValue;
                    load();
                }
            });
        }
        showSheet("Filter by type", labels, acts);
    }

    private void selectionMore() {
        final ArrayList<Row> rows = selRows();
        if (rows.isEmpty()) {
            return;
        }
        final boolean one = rows.size() == 1;
        final Row first = rows.get(0);
        ArrayList<String> labels = new ArrayList<String>();
        ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (one) {
            labels.add("Rename");
            acts.add(new Runnable() {
                @Override public void run() {
                    renameFile(first.f);
                }
            });
            labels.add("Details");
            acts.add(new Runnable() {
                @Override public void run() {
                    showDetails(first.f);
                }
            });
        }
        labels.add("Compress to ZIP");
        acts.add(new Runnable() {
            @Override public void run() {
                zipSelected();
            }
        });
        if (one && !first.dir && FileTypes.isZip(first.name)) {
            labels.add("Extract here");
            acts.add(new Runnable() {
                @Override public void run() {
                    unzip(first.f, true);
                }
            });
            labels.add("Extract to new folder");
            acts.add(new Runnable() {
                @Override public void run() {
                    unzip(first.f, false);
                }
            });
        }
        labels.add("Send over Wi-Fi");
        acts.add(new Runnable() {
            @Override public void run() {
                ArrayList<File> files = selFiles();
                String[] paths = new String[files.size()];
                for (int i = 0; i < paths.length; i++) {
                    paths[i] = files.get(i).getAbsolutePath();
                }
                clearSelection();
                startActivity(new Intent(FileManagerActivity.this, FileTransferActivity.class).putExtra("paths", paths));
            }
        });
        if (one && !first.dir) {
            labels.add("Open as...");
            acts.add(new Runnable() {
                @Override public void run() {
                    openAsSheet(first.f);
                }
            });
        }
        if (one) {
            labels.add("Copy path");
            acts.add(new Runnable() {
                @Override public void run() {
                    copyText("Path", first.f.getAbsolutePath());
                    Ui.toast(FileManagerActivity.this, "Path copied");
                }
            });
        }
        showSheet(one ? first.name : rows.size() + " items", labels, acts);
    }

    private void copyText(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
        } catch (Throwable ignored) {
            // ignore
        }
    }

    // ------------------------------------------------------------------ create, rename, details, zip

    private static String validName(String raw) {
        if (raw == null) {
            return null;
        }
        String n = raw.trim();
        if (n.length() == 0 || n.equals(".") || n.equals("..") || n.indexOf('/') >= 0 || n.indexOf('\0') >= 0) {
            return null;
        }
        return n;
    }

    private static String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private void createEntry(final boolean folder) {
        if (dir == null) {
            return;
        }
        final File parent = dir;
        Ui.input(this, folder ? "New folder" : "New text file", folder ? "Folder name" : "File name",
                folder ? "" : "note.txt", new Ui.StringCallback() {
                    @Override public void on(String value) {
                        String nm = validName(value);
                        if (nm == null) {
                            Ui.toast(FileManagerActivity.this, "That name is not valid");
                            return;
                        }
                        File target = new File(parent, nm);
                        if (target.exists()) {
                            Ui.toast(FileManagerActivity.this, "Something with that name already exists");
                            return;
                        }
                        boolean ok;
                        try {
                            ok = folder ? target.mkdir() : target.createNewFile();
                        } catch (IOException ioe) {
                            ok = false;
                        }
                        Ui.toast(FileManagerActivity.this, ok ? "Created " + nm : "Could not create it here");
                        load();
                    }
                });
    }

    private void renameFile(final File f) {
        Ui.input(this, "Rename", "Name", f.getName(), new Ui.StringCallback() {
            @Override public void on(String value) {
                String nm = validName(value);
                if (nm == null) {
                    Ui.toast(FileManagerActivity.this, "That name is not valid");
                    return;
                }
                if (nm.equals(f.getName())) {
                    return;
                }
                File target = new File(f.getParentFile(), nm);
                if (target.exists()) {
                    Ui.toast(FileManagerActivity.this, "Something with that name already exists");
                } else if (f.renameTo(target)) {
                    Ui.toast(FileManagerActivity.this, "Renamed");
                    clearSelection();
                    load();
                } else {
                    Ui.toast(FileManagerActivity.this, "Could not rename it");
                }
            }
        });
    }

    private void showDetails(final File f) {
        new Thread(new Runnable() {
            @Override public void run() {
                final long size = FileOps.treeSize(f);
                final int n = f.isDirectory() ? FileOps.countTree(f) : 0;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        StringBuilder sb = new StringBuilder();
                        sb.append("Name\n").append(f.getName()).append("\n\n");
                        sb.append("Location\n").append(f.getParent()).append("\n\n");
                        sb.append("Type\n").append(f.isDirectory() ? "Folder" : FileTypes.mime(f.getName())).append("\n\n");
                        sb.append("Size\n").append(FileTypes.human(size)).append(" (").append(size).append(" bytes)\n\n");
                        if (f.isDirectory()) {
                            sb.append("Contains\n").append(n).append(n == 1 ? " file" : " files").append("\n\n");
                        }
                        sb.append("Modified\n").append(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                .format(new Date(f.lastModified()))).append("\n\n");
                        sb.append("Access\n").append(f.canRead() ? "Read" : "").append(f.canWrite() ? " and write" : " only");
                        TextView tv = Ui.text(FileManagerActivity.this, sb.toString(), 13, Ui.FG);
                        tv.setTextIsSelectable(true);
                        IosDialog.Builder db = new IosDialog.Builder(FileManagerActivity.this)
                                .setTitle(f.isDirectory() ? "Folder details" : "File details").setView(tv)
                                .setPositiveButton("Close", null);
                        if (f.isFile()) {
                            db.setNegativeButton("Get MD5", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    showMd5(f);
                                }
                            });
                        }
                        db.show();
                    }
                });
            }
        }).start();
    }

    private void showMd5(final File f) {
        Ui.toast(this, "Calculating...");
        new Thread(new Runnable() {
            @Override public void run() {
                String hash;
                try {
                    hash = FileOps.md5(f);
                } catch (Throwable t) {
                    hash = null;
                }
                final String fh = hash;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (fh == null) {
                            Ui.toast(FileManagerActivity.this, "Could not read the file");
                            return;
                        }
                        new IosDialog.Builder(FileManagerActivity.this).setTitle("MD5").setMessage(fh)
                                .setPositiveButton("Copy", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        copyText("MD5", fh);
                                    }
                                }).setNegativeButton("Close", null).show();
                    }
                });
            }
        }).start();
    }

    private void zipSelected() {
        final ArrayList<File> files = selFiles();
        if (files.isEmpty()) {
            return;
        }
        final File outDir = (mode == M_DIR && dir != null) ? dir : files.get(0).getParentFile();
        final File out = FileOps.uniqueFile(outDir, (files.size() == 1 ? stripExt(files.get(0).getName()) : "Archive") + ".zip");
        startJob("Compressing", new Body() {
            @Override public String run(FileOps.Job j) throws Exception {
                long t = 0;
                for (File f : files) {
                    t += FileOps.treeSize(f);
                }
                j.total = t;
                FileOps.zip(files, out, j);
                return "Created " + out.getName();
            }
        });
    }

    private void unzip(final File zip, final boolean here) {
        final File parent = zip.getParentFile();
        final File dest = here ? parent : FileOps.uniqueFile(parent, stripExt(zip.getName()));
        startJob("Extracting", new Body() {
            @Override public String run(FileOps.Job j) throws Exception {
                j.total = FileOps.zipTotal(zip);
                int n = FileOps.unzip(zip, dest, j);
                return "Extracted " + n + (n == 1 ? " file" : " files");
            }
        });
    }

    // ------------------------------------------------------------------ opening files

    private void openFile(File f) {
        int kind = FileTypes.kind(f);
        if (kind == FileTypes.ARCHIVE && FileTypes.isZip(f.getName())) {
            zipSheet(f);
            return;
        }
        launchView(f, FileTypes.mime(f.getName()), true);
    }

    private void launchView(File f, String mime, boolean fallback) {
        Intent it = new Intent(Intent.ACTION_VIEW);
        it.setDataAndType(Uri.fromFile(f), mime);
        try {
            startActivity(it);
        } catch (ActivityNotFoundException nf) {
            if (fallback) {
                if (FileTypes.isTextual(f.getName())) {
                    viewText(f);
                } else {
                    Ui.toast(this, "No app can open this file. Try Open as...");
                    openAsSheet(f);
                }
            } else {
                Ui.toast(this, "No app can open this file that way");
            }
        } catch (Throwable t) {
            Ui.toast(this, "Could not open this file");
        }
    }

    private void zipSheet(final File f) {
        ArrayList<String> labels = new ArrayList<String>();
        ArrayList<Runnable> acts = new ArrayList<Runnable>();
        labels.add("Extract here");
        acts.add(new Runnable() {
            @Override public void run() {
                unzip(f, true);
            }
        });
        labels.add("Extract to new folder");
        acts.add(new Runnable() {
            @Override public void run() {
                unzip(f, false);
            }
        });
        labels.add("Open with another app");
        acts.add(new Runnable() {
            @Override public void run() {
                launchView(f, "application/zip", false);
            }
        });
        showSheet(f.getName(), labels, acts);
    }

    private void openAsSheet(final File f) {
        final String[] mimes = {"text/plain", "image/*", "video/*", "audio/*", "application/pdf", "*/*"};
        String[] names = {"Text", "Image", "Video", "Audio", "PDF", "Anything"};
        ArrayList<String> labels = new ArrayList<String>();
        ArrayList<Runnable> acts = new ArrayList<Runnable>();
        for (int i = 0; i < mimes.length; i++) {
            final String mm = mimes[i];
            labels.add(names[i]);
            acts.add(new Runnable() {
                @Override public void run() {
                    launchView(f, mm, false);
                }
            });
        }
        showSheet("Open as", labels, acts);
    }

    private void viewText(File f) {
        String text;
        try {
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[102400];
            int n = 0;
            try {
                int got;
                while (n < buf.length && (got = in.read(buf, n, buf.length - n)) > 0) {
                    n += got;
                }
            } finally {
                in.close();
            }
            text = new String(buf, 0, n, Charset.forName("UTF-8"));
            if (f.length() > buf.length) {
                text += "\n\n... (showing the first 100 KB)";
            }
        } catch (IOException ioe) {
            Ui.toast(this, "Could not read the file");
            return;
        }
        ScrollView sv = new ScrollView(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(Cfg.dp(getContext(), 320), View.MeasureSpec.AT_MOST));
            }
        };
        TextView tv = Ui.text(this, text, 12, Ui.FG);
        tv.setTextIsSelectable(true);
        sv.addView(tv);
        new IosDialog.Builder(this).setTitle(f.getName()).setView(sv).setPositiveButton("Close", null).show();
    }

    // ------------------------------------------------------------------ junk cleaner (unchanged behaviour)

    private void clean() {
        Ui.toast(this, "Scanning...");
        new Thread(new Runnable() {
            @Override public void run() {
                final StorageCleaner.Result r;
                try {
                    r = StorageCleaner.run(FileManagerActivity.this, false);
                } catch (Throwable t) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            Ui.toast(FileManagerActivity.this, "Could not scan");
                        }
                    });
                    return;
                }
                main.post(new Runnable() {
                    @Override public void run() {
                        new IosDialog.Builder(FileManagerActivity.this).setTitle("Clean " + StorageCleaner.human(r.bytes) + "?")
                                .setMessage(r.files + " cache and thumbnail files. Apps rebuild what they need.")
                                .setPositiveButton("Clean", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int w) {
                                        new Thread(new Runnable() {
                                            @Override public void run() {
                                                StorageCleaner.run(FileManagerActivity.this, true);
                                                main.post(new Runnable() {
                                                    @Override public void run() {
                                                        Ui.toast(FileManagerActivity.this, "Cleaned");
                                                        Scan old = lastScan;
                                                        if (old != null) {
                                                            old.when = 0;
                                                        }
                                                        refreshCurrent();
                                                    }
                                                });
                                            }
                                        }).start();
                                    }
                                }).setNegativeButton("Cancel", null).show();
                    }
                });
            }
        }).start();
    }
}
