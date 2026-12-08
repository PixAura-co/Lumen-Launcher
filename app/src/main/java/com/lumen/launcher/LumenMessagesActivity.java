package com.lumen.launcher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Online Messages: conversation list and threads over Supabase (polling), file and photo sharing, and a
 * share target so other apps can send text and files into a conversation. Progressive blur under the header and
 * above the input bar.
 */
public class LumenMessagesActivity extends Activity {

    private static final int REQ_FILE = 71;

    private final Handler h = new Handler(Looper.getMainLooper());
    private String me = "";
    private String other; // null while the conversation list is showing

    private FrameLayout root;
    private FrameLayout pages;
    private ProgressiveBlurView pbv;
    private FrameLayout topBar;
    private View barBack;
    private TextView barTitle;
    private AvatarView barAvatar;
    private TextView barNew;
    private int barH;
    private int botPad;

    private ScrollView listSv;
    private LinearLayout rowsCol;
    private LinearLayout shareBanner;
    private String query = "";
    private List<MsgApi.Conv> convs = new ArrayList<MsgApi.Conv>();
    private String listNote = "";

    private ScrollView threadSv;
    private LinearLayout threadCol;
    private LinearLayout inputBar;
    private EditText input;
    private long lastId;
    private long lastTime;
    private final Set<Long> seen = new HashSet<Long>();
    private long lastOutId;
    private TextView receipt;
    private boolean busy;

    private String pendingText;
    private Uri pendingUri;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (other == null) {
                refreshList();
            } else {
                loadThread();
            }
            h.postDelayed(this, other == null ? 10000 : 3000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        me = MsgCfg.user(this);
        readShare(getIntent());
        build();
        showList();
        if (!MsgCfg.configured(this)) {
            MsgSettings.showSetup(this, new Runnable() {
                @Override public void run() {
                    me = MsgCfg.user(LumenMessagesActivity.this);
                    refreshList();
                }
            });
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        readShare(i);
        if (other != null) {
            showList();
        }
        renderRows();
    }

    private void readShare(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) {
            return;
        }
        String t = i.getStringExtra(Intent.EXTRA_TEXT);
        Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        pendingText = t != null && t.length() > 0 ? t : null;
        pendingUri = u;
    }

    @Override
    protected void onResume() {
        super.onResume();
        h.removeCallbacks(poll);
        h.post(poll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(poll);
    }

    @Override
    public void onBackPressed() {
        if (other != null) {
            showList();
        } else {
            super.onBackPressed();
        }
    }

    // ------------------------------------------------------------------ skeleton

    private void build() {
        final int top = MsgUi.topInset(this);
        botPad = MsgUi.botInset(this);
        barH = top + Cfg.dp(this, 52);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        pages = new FrameLayout(this);
        pbv = new ProgressiveBlurView(this);
        pbv.setBase(Ui.BG);
        pbv.setTint(Ui.light ? 0x66F2F2F7 : 0x55000000);
        pbv.setTarget(pages);
        root.addView(pbv, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));

        buildListPage();
        buildThreadPage();

        topBar = new FrameLayout(this);
        topBar.setPadding(Cfg.dp(this, 8), top, Cfg.dp(this, 14), 0);
        LinearLayout back = new LinearLayout(this);
        back.setGravity(Gravity.CENTER_VERTICAL);
        MsgIcon bi = new MsgIcon(this, MsgIcon.CHEV_BACK, Ui.BLUE);
        back.addView(bi, new LinearLayout.LayoutParams(Cfg.dp(this, 26), Cfg.dp(this, 26)));
        TextView bt = Ui.text(this, "Messages", 17, Ui.BLUE);
        back.addView(bt);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showList();
            }
        });
        barBack = back;
        topBar.addView(back, new FrameLayout.LayoutParams(MsgUi.WRAP, MsgUi.MATCH, Gravity.LEFT));

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
        barAvatar = new AvatarView(this);
        center.addView(barAvatar, new LinearLayout.LayoutParams(Cfg.dp(this, 30), Cfg.dp(this, 30)));
        barTitle = Ui.text(this, "", 12, Ui.FG);
        barTitle.setGravity(Gravity.CENTER);
        barTitle.setSingleLine(true);
        center.addView(barTitle);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(MsgMaxW(), MsgUi.MATCH, Gravity.CENTER_HORIZONTAL);
        topBar.addView(center, cp);

        barNew = Ui.text(this, "New", 17, Ui.BLUE);
        barNew.setGravity(Gravity.CENTER_VERTICAL);
        barNew.setPadding(Cfg.dp(this, 10), 0, Cfg.dp(this, 6), 0);
        barNew.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                compose();
            }
        });
        topBar.addView(barNew, new FrameLayout.LayoutParams(MsgUi.WRAP, MsgUi.MATCH, Gravity.RIGHT));
        root.addView(topBar, new FrameLayout.LayoutParams(MsgUi.MATCH, barH, Gravity.TOP));

        buildInputBar();
        setContentView(root);
    }

    private int MsgMaxW() {
        return Insets.screen(this).x / 2;
    }

    // ------------------------------------------------------------------ list page

    private void buildListPage() {
        listSv = new ScrollView(this);
        listSv.setClipToPadding(false);
        listSv.setPadding(0, barH, 0, botPad + Cfg.dp(this, 24));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, "Messages", 34, Ui.FG);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 2), Cfg.dp(this, 20), Cfg.dp(this, 8));
        col.addView(title);

        EditText search = MsgUi.field(this, "Search", "", false);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                query = e.toString().trim().toLowerCase(Locale.getDefault());
                renderRows();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(MsgUi.MATCH, MsgUi.WRAP);
        sp.setMargins(Cfg.dp(this, 16), 0, Cfg.dp(this, 16), Cfg.dp(this, 8));
        col.addView(search, sp);

        shareBanner = new LinearLayout(this);
        shareBanner.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 6), Cfg.dp(this, 20), Cfg.dp(this, 10));
        TextView sb = Ui.text(this, "Choose a conversation to send this to", 14, Ui.BLUE);
        shareBanner.addView(sb);
        col.addView(shareBanner);

        rowsCol = new LinearLayout(this);
        rowsCol.setOrientation(LinearLayout.VERTICAL);
        col.addView(rowsCol);
        listSv.addView(col, new ViewGroup.LayoutParams(MsgUi.MATCH, MsgUi.WRAP));
        pages.addView(listSv, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));
        listSv.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
            @Override public void onScrollChanged() {
                if (other == null && barTitle != null) {
                    float a = Math.max(0f, Math.min(1f, (listSv.getScrollY() - Cfg.dp(LumenMessagesActivity.this, 34)) / (float) Cfg.dp(LumenMessagesActivity.this, 16)));
                    barTitle.setAlpha(a);
                }
            }
        });
    }

    private void showList() {
        other = null;
        listSv.setVisibility(View.VISIBLE);
        threadSv.setVisibility(View.GONE);
        inputBar.setVisibility(View.GONE);
        barBack.setVisibility(View.GONE);
        barAvatar.setVisibility(View.GONE);
        barNew.setVisibility(View.VISIBLE);
        barTitle.setText("Messages");
        barTitle.setTextSize(17);
        barTitle.setTypeface(null, Typeface.BOLD);
        barTitle.setAlpha(listSv.getScrollY() > Cfg.dp(this, 40) ? 1f : 0f);
        pbv.setStrips(barH, 0);
        hideKeyboard();
        renderRows();
        h.removeCallbacks(poll);
        h.post(poll);
    }

    private void refreshList() {
        if (!MsgCfg.configured(this)) {
            listNote = "Set up your account to start messaging.";
            renderRows();
            return;
        }
        final String user = me;
        new Thread(new Runnable() {
            @Override public void run() {
                String note = "";
                List<MsgApi.Conv> got = null;
                try {
                    if (MsgCfg.NAMES.isEmpty() || System.currentTimeMillis() - MsgCfg.namesAt > 60000) {
                        MsgApi.users(LumenMessagesActivity.this);
                    }
                    got = MsgApi.conversations(LumenMessagesActivity.this, user);
                } catch (Throwable t) {
                    note = "Offline: " + t.getMessage();
                }
                final List<MsgApi.Conv> g = got;
                final String n = note;
                h.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        if (g != null) {
                            convs = g;
                        }
                        listNote = n;
                        if (other == null) {
                            renderRows();
                        }
                    }
                });
            }
        }).start();
    }

    private void renderRows() {
        if (rowsCol == null) {
            return;
        }
        shareBanner.setVisibility(pendingText != null || pendingUri != null ? View.VISIBLE : View.GONE);
        rowsCol.removeAllViews();
        if (!MsgCfg.configured(this)) {
            rowsCol.addView(note("Tap to set up Messages", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    MsgSettings.showSetup(LumenMessagesActivity.this, new Runnable() {
                        @Override public void run() {
                            me = MsgCfg.user(LumenMessagesActivity.this);
                            refreshList();
                        }
                    });
                }
            }));
            return;
        }
        int shown = 0;
        for (final MsgApi.Conv c : convs) {
            String name = MsgCfg.display(c.other);
            String prev = preview(c.last);
            if (query.length() > 0 && !name.toLowerCase(Locale.getDefault()).contains(query)
                    && !c.other.contains(query) && !prev.toLowerCase(Locale.getDefault()).contains(query)) {
                continue;
            }
            rowsCol.addView(row(c, name, prev));
            shown++;
        }
        if (shown == 0) {
            rowsCol.addView(note(listNote.length() > 0 ? listNote : "No conversations yet. Tap New to start one.", null));
        } else if (listNote.length() > 0) {
            rowsCol.addView(note(listNote, null));
        }
    }

    private String preview(MsgApi.Msg m) {
        String who = m.sender.equals(me) ? "You: " : "";
        if (m.fileUrl.length() > 0) {
            return who + (m.fileMime.startsWith("image/") ? "Photo" : m.fileName);
        }
        return who + m.body;
    }

    private View note(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 15, l == null ? Ui.SUB : Ui.BLUE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Cfg.dp(this, 24), Cfg.dp(this, 36), Cfg.dp(this, 24), Cfg.dp(this, 24));
        if (l != null) {
            t.setOnClickListener(l);
        }
        return t;
    }

    private View row(final MsgApi.Conv c, String name, String prev) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 9), Cfg.dp(this, 16), Cfg.dp(this, 9));
        r.setBackground(Ui.pressed(0x00000000, Ui.PRESS));

        FrameLayout dotBox = new FrameLayout(this);
        if (c.unread > 0) {
            View dot = new View(this);
            dot.setBackground(Ui.rounded(Ui.BLUE, Cfg.dp(this, 5)));
            dotBox.addView(dot, new FrameLayout.LayoutParams(Cfg.dp(this, 10), Cfg.dp(this, 10), Gravity.CENTER));
        }
        r.addView(dotBox, new LinearLayout.LayoutParams(Cfg.dp(this, 16), Cfg.dp(this, 10)));

        AvatarView av = new AvatarView(this);
        av.setName(name);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(Cfg.dp(this, 50), Cfg.dp(this, 50));
        ap.rightMargin = Cfg.dp(this, 12);
        r.addView(av, ap);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView n = Ui.text(this, name, 16, Ui.FG);
        n.setTypeface(null, Typeface.BOLD);
        n.setSingleLine(true);
        mid.addView(n);
        TextView p = Ui.text(this, prev, 14, c.unread > 0 ? Ui.FG : Ui.SUB);
        p.setMaxLines(2);
        p.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(p);
        r.addView(mid, new LinearLayout.LayoutParams(0, MsgUi.WRAP, 1f));

        TextView t = Ui.text(this, MsgUi.stamp(c.last.time), 13, Ui.SUB);
        t.setPadding(Cfg.dp(this, 8), 0, 0, 0);
        r.addView(t);
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openThread(c.other);
            }
        });
        return r;
    }

    private void compose() {
        if (!MsgCfg.configured(this)) {
            MsgSettings.showSetup(this, null);
            return;
        }
        Ui.toast(this, "Loading people...");
        new Thread(new Runnable() {
            @Override public void run() {
                List<MsgApi.User> us = null;
                try {
                    us = MsgApi.users(LumenMessagesActivity.this);
                } catch (Throwable ignored) {
                    // offline: still allow typing a handle
                }
                final List<String> handles = new ArrayList<String>();
                final List<String> labels = new ArrayList<String>();
                if (us != null) {
                    for (MsgApi.User u : us) {
                        if (!u.handle.equals(me)) {
                            handles.add(u.handle);
                            labels.add(u.name.length() > 0 ? u.name + "  (@" + u.handle + ")" : "@" + u.handle);
                        }
                    }
                }
                labels.add("Enter a handle...");
                h.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        new IosDialog.Builder(LumenMessagesActivity.this).setTitle("New message")
                                .setItems(labels.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        if (which < handles.size()) {
                                            openThread(handles.get(which));
                                        } else {
                                            Ui.input(LumenMessagesActivity.this, "Handle", "friend", "", new Ui.StringCallback() {
                                                @Override public void on(String v) {
                                                    String hd = v.toLowerCase(Locale.US).replace("@", "");
                                                    if (MsgCfg.validHandle(hd) && !hd.equals(me)) {
                                                        openThread(hd);
                                                    } else {
                                                        Ui.toast(LumenMessagesActivity.this, "Not a valid handle");
                                                    }
                                                }
                                            });
                                        }
                                    }
                                }).show();
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------------ thread page

    private void buildThreadPage() {
        threadSv = new ScrollView(this);
        threadSv.setClipToPadding(false);
        threadSv.setPadding(0, barH + Cfg.dp(this, 4), 0, Cfg.dp(this, 70) + botPad);
        threadCol = new LinearLayout(this);
        threadCol.setOrientation(LinearLayout.VERTICAL);
        threadCol.setPadding(0, 0, 0, Cfg.dp(this, 8));
        threadSv.addView(threadCol, new ViewGroup.LayoutParams(MsgUi.MATCH, MsgUi.WRAP));
        threadSv.setVisibility(View.GONE);
        pages.addView(threadSv, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.MATCH));
    }

    private void buildInputBar() {
        inputBar = new LinearLayout(this);
        inputBar.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 8), Cfg.dp(this, 10), Cfg.dp(this, 10) + botPad);
        ((LinearLayout) inputBar).setGravity(Gravity.BOTTOM);

        FrameLayout plus = new FrameLayout(this);
        plus.setBackground(Ui.rounded(Ui.light ? 0x1F000000 : 0x40FFFFFF, Cfg.dp(this, 19)));
        plus.addView(new MsgIcon(this, MsgIcon.PLUS, Ui.FG), new FrameLayout.LayoutParams(Cfg.dp(this, 22), Cfg.dp(this, 22), Gravity.CENTER));
        plus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickFile();
            }
        });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(Cfg.dp(this, 38), Cfg.dp(this, 38));
        pp.rightMargin = Cfg.dp(this, 8);
        ((LinearLayout) inputBar).addView(plus, pp);

        LinearLayout pill = new LinearLayout(this);
        pill.setGravity(Gravity.BOTTOM);
        GradientPill(pill);
        input = new EditText(this);
        input.setHint("Message");
        input.setHintTextColor(Ui.SUB);
        input.setTextColor(Ui.FG);
        input.setTextSize(16);
        input.setMaxLines(4);
        input.setBackgroundColor(0x00000000);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 7), Cfg.dp(this, 6), Cfg.dp(this, 7));
        pill.addView(input, new LinearLayout.LayoutParams(0, MsgUi.WRAP, 1f));

        FrameLayout send = new FrameLayout(this);
        send.setBackground(Ui.rounded(Ui.BLUE, Cfg.dp(this, 15)));
        send.addView(new MsgIcon(this, MsgIcon.SEND, 0xFFFFFFFF), new FrameLayout.LayoutParams(Cfg.dp(this, 22), Cfg.dp(this, 22), Gravity.CENTER));
        send.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sendText();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Cfg.dp(this, 30), Cfg.dp(this, 30));
        sp.setMargins(0, 0, Cfg.dp(this, 4), Cfg.dp(this, 4));
        pill.addView(send, sp);
        ((LinearLayout) inputBar).addView(pill, new LinearLayout.LayoutParams(0, MsgUi.WRAP, 1f));
        inputBar.setVisibility(View.GONE);
        root.addView(inputBar, new FrameLayout.LayoutParams(MsgUi.MATCH, MsgUi.WRAP, Gravity.BOTTOM));
        inputBar.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                int hh = b - t;
                if (hh != ob - ot && other != null) {
                    threadSv.setPadding(0, barH + Cfg.dp(LumenMessagesActivity.this, 4), 0, hh + Cfg.dp(LumenMessagesActivity.this, 4));
                    pbv.setStrips(barH, hh);
                }
            }
        });
    }

    private void GradientPill(View v) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Cfg.dp(this, 19));
        g.setColor(Ui.light ? 0x0F000000 : 0x1AFFFFFF);
        g.setStroke(Math.max(1, Cfg.dp(this, 1)), Ui.light ? 0x33000000 : 0x40FFFFFF);
        v.setBackground(g);
    }

    private void openThread(String who) {
        other = who;
        listSv.setVisibility(View.GONE);
        threadSv.setVisibility(View.VISIBLE);
        inputBar.setVisibility(View.VISIBLE);
        barBack.setVisibility(View.VISIBLE);
        barNew.setVisibility(View.GONE);
        barAvatar.setVisibility(View.VISIBLE);
        String name = MsgCfg.display(who);
        barAvatar.setName(name);
        barTitle.setText(name);
        barTitle.setTextSize(12);
        barTitle.setTypeface(null, Typeface.NORMAL);
        barTitle.setAlpha(1f);
        pbv.setStrips(barH, Cfg.dp(this, 70) + botPad);
        threadCol.removeAllViews();
        seen.clear();
        lastId = 0;
        lastTime = 0;
        lastOutId = 0;
        receipt = null;
        input.setText("");
        if (pendingText != null) {
            input.setText(pendingText);
            input.setSelection(input.getText().length());
            pendingText = null;
        }
        if (pendingUri != null) {
            Uri u = pendingUri;
            pendingUri = null;
            sendFile(u);
        }
        h.removeCallbacks(poll);
        h.post(poll);
    }

    private void loadThread() {
        if (other == null || !MsgCfg.configured(this)) {
            return;
        }
        final String who = other;
        final long after = lastId;
        new Thread(new Runnable() {
            @Override public void run() {
                List<MsgApi.Msg> got = null;
                long readUpTo = 0;
                try {
                    got = MsgApi.thread(LumenMessagesActivity.this, me, who, after);
                    readUpTo = MsgApi.lastReadId(LumenMessagesActivity.this, me, who);
                } catch (Throwable ignored) {
                    // try again on the next tick
                }
                final List<MsgApi.Msg> g = got;
                final long ru = readUpTo;
                h.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || !who.equals(other)) {
                            return;
                        }
                        boolean incoming = false;
                        boolean added = false;
                        boolean atEnd = nearBottom();
                        if (g != null) {
                            for (MsgApi.Msg m : g) {
                                if (seen.add(m.id)) {
                                    addBubble(m);
                                    added = true;
                                    if (m.id > lastId) {
                                        lastId = m.id;
                                    }
                                    if (m.recipient.equals(me)) {
                                        incoming = true;
                                    }
                                }
                            }
                        }
                        if (receipt != null) {
                            receipt.setText(ru >= lastOutId && lastOutId > 0 ? "Read" : "Delivered");
                        }
                        if (added && (atEnd || after == 0)) {
                            scrollEnd();
                        }
                        if (incoming) {
                            markRead(who);
                        }
                    }
                });
            }
        }).start();
    }

    private void markRead(final String who) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    MsgApi.markRead(LumenMessagesActivity.this, me, who);
                } catch (Throwable ignored) {
                    // retried when more arrives
                }
            }
        }).start();
    }

    private boolean nearBottom() {
        int bottom = threadCol.getHeight() + threadSv.getPaddingTop() + threadSv.getPaddingBottom();
        return threadSv.getScrollY() + threadSv.getHeight() >= bottom - Cfg.dp(this, 120);
    }

    private void scrollEnd() {
        threadSv.post(new Runnable() {
            @Override public void run() {
                threadSv.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private void hideKeyboard() {
        try {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            im.hideSoftInputFromWindow(root.getWindowToken(), 0);
        } catch (Throwable ignored) {
            // no keyboard
        }
    }

    // ------------------------------------------------------------------ bubbles

    private void addBubble(final MsgApi.Msg m) {
        boolean out = m.sender.equals(me);
        if (m.time - lastTime > 3600000L) {
            TextView ts = Ui.text(this, MsgUi.stamp(m.time) + (m.time - lastTime > 86400000L ? "" : ""), 12, Ui.SUB);
            ts.setGravity(Gravity.CENTER);
            ts.setPadding(0, Cfg.dp(this, 10), 0, Cfg.dp(this, 4));
            threadCol.addView(ts);
        }
        lastTime = m.time;
        if (receipt != null && out) {
            threadCol.removeView(receipt);
            receipt = null;
        }
        if (m.fileUrl.length() > 0) {
            threadCol.addView(wrap(attachment(m, out), out));
        }
        if (m.body.length() > 0) {
            threadCol.addView(wrap(textBubble(m.body, out), out));
        }
        if (out) {
            lastOutId = m.id;
            receipt = Ui.text(this, "Delivered", 11, Ui.SUB);
            receipt.setGravity(Gravity.RIGHT);
            receipt.setPadding(0, 0, Cfg.dp(this, 16), Cfg.dp(this, 2));
            threadCol.addView(receipt);
        }
    }

    private View wrap(View bubble, boolean out) {
        LinearLayout w = new LinearLayout(this);
        w.setGravity(out ? Gravity.RIGHT : Gravity.LEFT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MsgUi.WRAP, MsgUi.WRAP);
        lp.setMargins(out ? Cfg.dp(this, 70) : Cfg.dp(this, 14), Cfg.dp(this, 2), out ? Cfg.dp(this, 14) : Cfg.dp(this, 70), Cfg.dp(this, 2));
        w.addView(bubble, lp);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(MsgUi.MATCH, MsgUi.WRAP);
        w.setLayoutParams(wl);
        return w;
    }

    private int incomingColor() {
        return Ui.light ? 0xFFE9E9EB : 0xFF2B2B2E;
    }

    private View textBubble(String body, boolean out) {
        TextView t = Ui.text(this, body, 16, out ? 0xFFFFFFFF : Ui.FG);
        t.setPadding(Cfg.dp(this, 13), Cfg.dp(this, 8), Cfg.dp(this, 13), Cfg.dp(this, 8));
        t.setBackground(new BubbleDrawable(this, out ? Ui.BLUE : incomingColor(), out));
        t.setMaxWidth(Insets.screen(this).x * 3 / 4);
        Linkify.addLinks(t, Linkify.WEB_URLS | Linkify.PHONE_NUMBERS);
        t.setLinkTextColor(out ? 0xFFFFFFFF : Ui.BLUE);
        return t;
    }

    private View attachment(final MsgApi.Msg m, boolean out) {
        boolean image = m.fileMime.startsWith("image/");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(new BubbleDrawable(this, out ? Ui.BLUE : incomingColor(), out));
        int pad = Cfg.dp(this, 3);
        box.setPadding(pad, pad, pad, pad);
        if (image) {
            final ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(0x22808080);
            box.addView(iv, new LinearLayout.LayoutParams(Cfg.dp(this, 210), Cfg.dp(this, 150)));
            loadThumb(iv, m.fileUrl);
        } else {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 8), Cfg.dp(this, 12), Cfg.dp(this, 8));
            int fg = out ? 0xFFFFFFFF : Ui.FG;
            r.addView(new MsgIcon(this, MsgIcon.FILE, fg), new LinearLayout.LayoutParams(Cfg.dp(this, 30), Cfg.dp(this, 30)));
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(Cfg.dp(this, 8), 0, 0, 0);
            TextView n = Ui.text(this, m.fileName, 15, fg);
            n.setSingleLine(true);
            n.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            n.setMaxWidth(Cfg.dp(this, 170));
            c.addView(n);
            c.addView(Ui.text(this, MsgUi.human(m.fileSize) + "  •  Tap to open", 12, out ? 0xCCFFFFFF : Ui.SUB));
            r.addView(c);
            box.addView(r);
        }
        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openFile(m);
            }
        });
        return box;
    }

    private File cacheFile(String url) {
        File d = new File(getCacheDir(), "lm");
        d.mkdirs();
        return new File(d, Integer.toHexString(url.hashCode()) + "_" + url.length());
    }

    private File fetch(String url, int max) throws Exception {
        File f = cacheFile(url);
        if (!f.isFile() || f.length() == 0) {
            byte[] data = OnlineResourceManager.fetchBytes(this, url, max);
            OnlineResourceManager.writeFile(f, data);
        }
        return f;
    }

    private void loadThumb(final ImageView iv, final String url) {
        new Thread(new Runnable() {
            @Override public void run() {
                Bitmap bmp = null;
                try {
                    File f = fetch(url, MsgApi.MAX_FILE);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                    int s = 1;
                    while (o.outWidth / (s * 2) >= 480 && o.outHeight / (s * 2) >= 360) {
                        s *= 2;
                    }
                    o = new BitmapFactory.Options();
                    o.inSampleSize = s;
                    bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                } catch (Throwable ignored) {
                    // leave the placeholder
                }
                final Bitmap b = bmp;
                h.post(new Runnable() {
                    @Override public void run() {
                        if (b != null) {
                            iv.setImageBitmap(b);
                        }
                    }
                });
            }
        }).start();
    }

    private void openFile(final MsgApi.Msg m) {
        Ui.toast(this, "Downloading...");
        new Thread(new Runnable() {
            @Override public void run() {
                String msg = null;
                File dst = null;
                try {
                    File src = fetch(m.fileUrl, MsgApi.MAX_FILE);
                    File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    dir.mkdirs();
                    String nm = m.fileName.length() > 0 ? m.fileName.replaceAll("[^A-Za-z0-9._ -]", "_") : "file";
                    dst = new File(dir, nm);
                    InputStream in = new java.io.FileInputStream(src);
                    FileOutputStream out = new FileOutputStream(dst);
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    in.close();
                    out.close();
                } catch (Throwable t) {
                    msg = "Download failed: " + t.getMessage();
                    dst = null;
                }
                final String err = msg;
                final File d = dst;
                h.post(new Runnable() {
                    @Override public void run() {
                        if (err != null) {
                            Ui.toastLong(LumenMessagesActivity.this, err);
                            return;
                        }
                        try {
                            Intent i = new Intent(Intent.ACTION_VIEW);
                            i.setDataAndType(Uri.fromFile(d), m.fileMime.length() > 0 ? m.fileMime : "*/*");
                            startActivity(i);
                        } catch (ActivityNotFoundException e) {
                            Ui.toastLong(LumenMessagesActivity.this, "Saved to Downloads: " + d.getName());
                        }
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------------ sending

    private void sendText() {
        final String s = input.getText().toString().trim();
        if (s.length() == 0 || other == null) {
            return;
        }
        input.setText("");
        final String who = other;
        new Thread(new Runnable() {
            @Override public void run() {
                MsgApi.Msg sent = null;
                String err = null;
                try {
                    sent = MsgApi.send(LumenMessagesActivity.this, me, who, s, null, null, 0, null);
                } catch (Throwable t) {
                    err = "Not sent: " + t.getMessage();
                }
                deliver(who, sent, err, s);
            }
        }).start();
    }

    private void deliver(final String who, final MsgApi.Msg sent, final String err, final String restore) {
        h.post(new Runnable() {
            @Override public void run() {
                if (isFinishing()) {
                    return;
                }
                if (sent == null) {
                    Ui.toastLong(LumenMessagesActivity.this, err);
                    if (restore != null && who.equals(other)) {
                        input.setText(restore);
                    }
                    return;
                }
                if (who.equals(other) && seen.add(sent.id)) {
                    addBubble(sent);
                    if (sent.id > lastId) {
                        lastId = sent.id;
                    }
                    scrollEnd();
                }
            }
        });
    }

    private void pickFile() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "Send a photo or file"), REQ_FILE);
        } catch (Throwable t) {
            Ui.toast(this, "No file picker found");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE && res == RESULT_OK && data != null && data.getData() != null && other != null) {
            sendFile(data.getData());
        }
    }

    private void sendFile(final Uri uri) {
        if (other == null) {
            return;
        }
        final String who = other;
        Ui.toast(this, "Sending file...");
        new Thread(new Runnable() {
            @Override public void run() {
                MsgApi.Msg sent = null;
                String err = null;
                try {
                    ContentResolver cr = getContentResolver();
                    String name = "file";
                    Cursor c = null;
                    try {
                        c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
                        if (c != null && c.moveToFirst() && c.getString(0) != null) {
                            name = c.getString(0);
                        } else if (uri.getLastPathSegment() != null) {
                            name = uri.getLastPathSegment();
                        }
                    } finally {
                        if (c != null) {
                            c.close();
                        }
                    }
                    String mime = cr.getType(uri);
                    if (mime == null) {
                        mime = "application/octet-stream";
                    }
                    InputStream in = cr.openInputStream(uri);
                    if (in == null) {
                        throw new java.io.IOException("Cannot read that file");
                    }
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        bo.write(buf, 0, n);
                        if (bo.size() > MsgApi.MAX_FILE) {
                            in.close();
                            throw new java.io.IOException("File is over " + MsgUi.human(MsgApi.MAX_FILE));
                        }
                    }
                    in.close();
                    byte[] data = bo.toByteArray();
                    String path = me + "/" + System.currentTimeMillis() + "_" + name;
                    String url = MsgApi.upload(LumenMessagesActivity.this, path, data, mime);
                    sent = MsgApi.send(LumenMessagesActivity.this, me, who, "", url, name, data.length, mime);
                } catch (Throwable t) {
                    err = "File not sent: " + t.getMessage();
                }
                deliver(who, sent, err, null);
            }
        }).start();
    }

    // ------------------------------------------------------------------ bubble drawable

    /** Rounded message bubble with the small iOS-style tail on the bottom outer corner. */
    private static final class BubbleDrawable extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private final boolean out;
        private final RectF r = new RectF();
        private final Path tail = new Path();

        BubbleDrawable(Context c, int color, boolean out) {
            d = c.getResources().getDisplayMetrics().density;
            this.out = out;
            p.setColor(color);
        }

        @Override
        public void draw(Canvas cv) {
            r.set(getBounds());
            float rad = Math.min(18 * d, Math.min(r.width(), r.height()) / 2f);
            cv.drawRoundRect(r, rad, rad, p);
            float e = out ? r.right : r.left;
            float s = out ? 1f : -1f;
            float b = r.bottom;
            tail.reset();
            tail.moveTo(e - s * 16 * d, b - 14 * d);
            tail.quadTo(e - s * 12 * d, b - 1 * d, e + s * 5 * d, b);
            tail.quadTo(e - s * 4 * d, b, e - s * 9 * d, b - 4 * d);
            tail.lineTo(e - s * 16 * d, b - 4 * d);
            tail.close();
            cv.drawPath(tail, p);
        }

        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
