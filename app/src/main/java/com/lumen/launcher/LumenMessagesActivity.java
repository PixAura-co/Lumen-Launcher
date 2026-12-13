package com.lumen.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Lumen Messages: conversation list with filters, search, swipe actions, multi-select delete and a compose button. */
public class LumenMessagesActivity extends Activity {
    private static final String[] TABS = {"All", "Unread", "Known", "Unknown", "Promos", "Archived"};
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private LinearLayout chips;
    private LinearLayout banner;
    private EditText search;
    private TextView selectBtn;
    private LinearLayout selectBar;
    private TextView selectCount;
    private List<MsgConv> all = new ArrayList<MsgConv>();
    private final Set<String> picked = new HashSet<String>();
    private boolean selecting;
    private int tab;
    private String query = "";
    private volatile int loadToken;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        MsgStore.askPerms(this);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.light ? 0xFFF2F2F7 : 0xFF000000);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Insets.statusBar(this), 0, 0);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 10), Cfg.dp(this, 16), Cfg.dp(this, 4));
        TextView title = Ui.text(this, "Messages", 32, Ui.FG);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        selectBtn = Ui.text(this, "Select", 16, Ui.BLUE);
        selectBtn.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 6), Cfg.dp(this, 10), Cfg.dp(this, 6));
        selectBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setSelecting(!selecting);
            }
        });
        head.addView(selectBtn);
        TextView more = Ui.text(this, "More", 16, Ui.BLUE);
        more.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 6), Cfg.dp(this, 4), Cfg.dp(this, 6));
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                moreMenu();
            }
        });
        head.addView(more);
        col.addView(head);

        search = MsgUi.field(this, "Search messages", "", false);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {
            }

            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {
            }

            @Override public void afterTextChanged(Editable e) {
                query = e.toString().trim();
                render();
            }
        });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.setMargins(Cfg.dp(this, 16), Cfg.dp(this, 4), Cfg.dp(this, 16), Cfg.dp(this, 6));
        col.addView(search, sl);

        android.widget.HorizontalScrollView cs = new android.widget.HorizontalScrollView(this);
        cs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        chips.setPadding(Cfg.dp(this, 12), 0, Cfg.dp(this, 12), Cfg.dp(this, 6));
        cs.addView(chips);
        col.addView(cs);

        banner = new LinearLayout(this);
        banner.setVisibility(View.GONE);
        col.addView(banner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, Cfg.dp(this, 110));
        sv.addView(list);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        frame.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // floating compose button
        MsgIcon plus = new MsgIcon(this, MsgIcon.COMPOSE, 0xFFFFFFFF);
        FrameLayout fab = new FrameLayout(this);
        fab.setBackground(Ui.rounded(Ui.BLUE, Cfg.dp(this, 30)));
        fab.addView(plus, new FrameLayout.LayoutParams(Cfg.dp(this, 28), Cfg.dp(this, 28), Gravity.CENTER));
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LumenMessagesActivity.this, MessageThreadActivity.class));
            }
        });
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(Cfg.dp(this, 60), Cfg.dp(this, 60), Gravity.BOTTOM | Gravity.END);
        fl.setMargins(0, 0, Cfg.dp(this, 20), Cfg.dp(this, 24) + Insets.navBar(this));
        frame.addView(fab, fl);

        // floating selection pill
        selectBar = new LinearLayout(this);
        selectBar.setGravity(Gravity.CENTER_VERTICAL);
        selectBar.setBackground(Ui.rounded(Ui.light ? 0xF2FFFFFF : 0xF22C2C2E, Cfg.dp(this, 28)));
        selectBar.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 8), Cfg.dp(this, 8), Cfg.dp(this, 8));
        selectCount = Ui.text(this, "0 selected", 15, Ui.FG);
        selectBar.addView(selectCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        selectBar.addView(pillBtn("Read", new View.OnClickListener() {
            @Override public void onClick(View v) {
                for (MsgConv cv : pickedConvs()) {
                    MsgStore.markRead(LumenMessagesActivity.this, cv);
                }
                setSelecting(false);
                load();
            }
        }, Ui.BLUE));
        selectBar.addView(pillBtn("Delete", new View.OnClickListener() {
            @Override public void onClick(View v) {
                deleteMany(pickedConvs());
            }
        }, 0xFFFF3B30));
        selectBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        bl.setMargins(Cfg.dp(this, 16), 0, Cfg.dp(this, 16), Cfg.dp(this, 20) + Insets.navBar(this));
        frame.addView(selectBar, bl);

        setContentView(frame);
        buildChips();
    }

    private TextView pillBtn(String s, View.OnClickListener l, int color) {
        TextView t = Ui.text(this, s, 15, color);
        t.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 8), Cfg.dp(this, 14), Cfg.dp(this, 8));
        t.setOnClickListener(l);
        return t;
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.refresh(this);
        load();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        load();
    }

    @Override
    public void onBackPressed() {
        if (selecting) {
            setSelecting(false);
        } else {
            super.onBackPressed();
        }
    }

    // ------------------------------------------------------------------ data

    private void load() {
        final int token = ++loadToken;
        new Thread(new Runnable() {
            @Override public void run() {
                List<MsgConv> r;
                try {
                    MsgStore.autoDelete(LumenMessagesActivity.this);
                    r = MsgStore.loadConversations(LumenMessagesActivity.this);
                } catch (Throwable t) {
                    r = new ArrayList<MsgConv>();
                }
                final List<MsgConv> fr = r;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (token == loadToken && !isFinishing()) {
                            all = fr;
                            render();
                        }
                    }
                });
            }
        }).start();
    }

    private void buildChips() {
        chips.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, TABS[i], 14, i == tab ? 0xFFFFFFFF : Ui.FG);
            t.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 7), Cfg.dp(this, 14), Cfg.dp(this, 7));
            t.setBackground(Ui.rounded(i == tab ? Ui.BLUE : (Ui.light ? 0x14000000 : 0x26FFFFFF), Cfg.dp(this, 16)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Cfg.dp(this, 4), 0, Cfg.dp(this, 4), 0);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tab = idx;
                    buildChips();
                    render();
                }
            });
            chips.addView(t, lp);
        }
    }

    private boolean matches(MsgConv v) {
        switch (tab) {
            case 1:
                return v.unread > 0 && !v.archived;
            case 2:
                return v.known && !v.archived;
            case 3:
                return !v.known && v.cat == 0 && !v.archived;
            case 4:
                return (v.cat == 1 || v.cat == 2) && !v.archived;
            case 5:
                return v.archived;
            default:
                return !v.archived;
        }
    }

    private void render() {
        renderBanner();
        list.removeAllViews();
        if (query.length() > 0) {
            renderSearch();
            return;
        }
        int shown = 0;
        for (MsgConv v : all) {
            if (matches(v)) {
                list.addView(row(v));
                shown++;
            }
        }
        if (shown == 0) {
            TextView e = Ui.text(this, tab == 0 ? "No messages yet" : "Nothing here", 16, Ui.SUB);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, Cfg.dp(this, 80), 0, 0);
            list.addView(e);
        }
        selectBtn.setText(selecting ? "Done" : "Select");
        updateSelectBar();
    }

    private void renderBanner() {
        banner.removeAllViews();
        if (MsgStore.isDefault(this)) {
            banner.setVisibility(View.GONE);
            return;
        }
        banner.setVisibility(View.VISIBLE);
        TextView t = Ui.text(this, "Make Lumen Messages your default to delete and send. Tap here", 14, 0xFFFFFFFF);
        t.setBackground(Ui.rounded(0xFFFF9F0A, Cfg.dp(this, 12)));
        t.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 10), Cfg.dp(this, 14), Cfg.dp(this, 10));
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(MsgStore.changeDefaultIntent(LumenMessagesActivity.this));
                } catch (Throwable e) {
                    Ui.toast(LumenMessagesActivity.this, "Could not open the default app chooser");
                }
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Cfg.dp(this, 16), Cfg.dp(this, 2), Cfg.dp(this, 16), Cfg.dp(this, 8));
        banner.addView(t, lp);
    }

    private void renderSearch() {
        final String q = query;
        new Thread(new Runnable() {
            @Override public void run() {
                List<MsgItem> r;
                try {
                    r = MsgStore.search(LumenMessagesActivity.this, q);
                } catch (Throwable t) {
                    r = new ArrayList<MsgItem>();
                }
                final List<MsgItem> fr = r;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (!q.equals(query) || isFinishing()) {
                            return;
                        }
                        list.removeAllViews();
                        if (fr.isEmpty()) {
                            TextView e = Ui.text(LumenMessagesActivity.this, "No results", 16, Ui.SUB);
                            e.setGravity(Gravity.CENTER);
                            e.setPadding(0, Cfg.dp(LumenMessagesActivity.this, 60), 0, 0);
                            list.addView(e);
                            return;
                        }
                        for (final MsgItem m : fr) {
                            String nm = MsgContacts.lookup(LumenMessagesActivity.this, m.address);
                            list.addView(simpleRow(nm == null ? m.address : nm, m.body, MsgUi.stamp(m.date), new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    Intent in = new Intent(LumenMessagesActivity.this, MessageThreadActivity.class);
                                    in.putExtra("address", m.address);
                                    in.putExtra("focus", m.id);
                                    startActivity(in);
                                }
                            }));
                        }
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------------ rows

    private View simpleRow(String name, String body, String when, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 10), Cfg.dp(this, 20), Cfg.dp(this, 10));
        r.addView(Ui.text(this, name + "  " + when, 15, Ui.FG));
        TextView b = Ui.text(this, body, 14, Ui.SUB);
        b.setMaxLines(2);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(b);
        r.setOnClickListener(l);
        return r;
    }

    private View row(final MsgConv v) {
        final FrameLayout wrap = new FrameLayout(this);
        final TextView back = Ui.text(this, "", 15, 0xFFFFFFFF);
        back.setGravity(Gravity.CENTER);
        wrap.addView(back, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackgroundColor(Ui.light ? 0xFFF2F2F7 : 0xFF000000);
        r.setPadding(Cfg.dp(this, 16), Cfg.dp(this, 10), Cfg.dp(this, 16), Cfg.dp(this, 10));
        if (selecting) {
            TextView ck = Ui.text(this, picked.contains(v.key) ? "●" : "○", 22, Ui.BLUE);
            ck.setPadding(0, 0, Cfg.dp(this, 10), 0);
            r.addView(ck);
        }
        AvatarView av = new AvatarView(this);
        av.setName(v.display());
        r.addView(av, new LinearLayout.LayoutParams(Cfg.dp(this, 48), Cfg.dp(this, 48)));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(Cfg.dp(this, 12), 0, Cfg.dp(this, 8), 0);
        String nm = (v.pinned ? "📌 " : "") + v.display() + (v.muted ? "  🔕" : "");
        TextView name = Ui.text(this, nm, 16, Ui.FG);
        name.setSingleLine(true);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-medium", v.unread > 0 ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
        mid.addView(name);
        String sn = v.hasDraft ? "Draft: " + MsgPrefs.draft(this, MsgStore.muteKey(v)) : (v.lastOut ? "You: " : "") + v.snippet;
        TextView snip = Ui.text(this, sn, 14, v.hasDraft ? 0xFFFF3B30 : Ui.SUB);
        snip.setMaxLines(2);
        snip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(snip);
        r.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout end = new LinearLayout(this);
        end.setOrientation(LinearLayout.VERTICAL);
        end.setGravity(Gravity.END);
        end.addView(Ui.text(this, MsgUi.stamp(v.date), 12, v.unread > 0 ? Ui.BLUE : Ui.SUB));
        if (v.unread > 0) {
            TextView u = Ui.text(this, String.valueOf(Math.min(v.unread, 99)), 12, 0xFFFFFFFF);
            u.setGravity(Gravity.CENTER);
            u.setBackground(Ui.rounded(Ui.BLUE, Cfg.dp(this, 10)));
            u.setPadding(Cfg.dp(this, 7), Cfg.dp(this, 1), Cfg.dp(this, 7), Cfg.dp(this, 1));
            LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ul.topMargin = Cfg.dp(this, 4);
            end.addView(u, ul);
        }
        r.addView(end);
        wrap.addView(r, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                if (selecting) {
                    if (!picked.remove(v.key)) {
                        picked.add(v.key);
                    }
                    render();
                } else {
                    Intent in = new Intent(LumenMessagesActivity.this, MessageThreadActivity.class);
                    in.putExtra("address", v.address);
                    startActivity(in);
                }
            }
        });
        r.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View x) {
                if (!selecting) {
                    rowMenu(v);
                }
                return true;
            }
        });
        attachSwipe(r, back, v);
        return wrap;
    }

    private void attachSwipe(final View r, final TextView back, final MsgConv v) {
        final int leftAct = MsgPrefs.swipeLeft(this);
        final int rightAct = MsgPrefs.swipeRight(this);
        final float[] down = new float[2];
        final boolean[] horiz = new boolean[1];
        final float slop = Cfg.dp(this, 12);
        final float trigger = Cfg.dp(this, 110);
        r.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View x, MotionEvent e) {
                if (selecting) {
                    return false;
                }
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        down[0] = e.getRawX();
                        down[1] = e.getRawY();
                        horiz[0] = false;
                        return false;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - down[0];
                        float dy = e.getRawY() - down[1];
                        if (!horiz[0] && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                            horiz[0] = true;
                            x.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (horiz[0]) {
                            x.setTranslationX(dx);
                            int act = dx > 0 ? rightAct : leftAct;
                            back.setBackgroundColor(MsgPrefs.ACTION_COLORS[act]);
                            back.setGravity((dx > 0 ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL);
                            back.setPadding(Cfg.dp(LumenMessagesActivity.this, 24), 0, Cfg.dp(LumenMessagesActivity.this, 24), 0);
                            back.setText(MsgPrefs.ACTION_NAMES[act]);
                            return true;
                        }
                        return false;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        if (!horiz[0]) {
                            return false;
                        }
                        float dx = e.getRawX() - down[0];
                        x.animate().translationX(0).setDuration(160).start();
                        back.setBackgroundColor(0);
                        back.setText("");
                        if (Math.abs(dx) > trigger) {
                            runAction(dx > 0 ? rightAct : leftAct, v);
                        }
                        horiz[0] = false;
                        return true;
                    }
                    default:
                        return false;
                }
            }
        });
    }

    private void runAction(int act, MsgConv v) {
        switch (act) {
            case MsgPrefs.A_DELETE:
                deleteMany(single(v));
                break;
            case MsgPrefs.A_PIN:
                MsgPrefs.toggle(this, MsgPrefs.PINNED, v.key);
                load();
                break;
            case MsgPrefs.A_MUTE:
                MsgPrefs.toggle(this, MsgPrefs.MUTED, MsgStore.muteKey(v));
                load();
                break;
            case MsgPrefs.A_READ:
                if (v.unread > 0) {
                    MsgStore.markRead(this, v);
                } else {
                    MsgStore.markUnread(this, v);
                }
                load();
                break;
            default:
                MsgPrefs.toggle(this, MsgPrefs.ARCHIVED, v.key);
                load();
        }
    }

    private List<MsgConv> single(MsgConv v) {
        List<MsgConv> l = new ArrayList<MsgConv>();
        l.add(v);
        return l;
    }

    private List<MsgConv> pickedConvs() {
        List<MsgConv> l = new ArrayList<MsgConv>();
        for (MsgConv v : all) {
            if (picked.contains(v.key)) {
                l.add(v);
            }
        }
        return l;
    }

    private void rowMenu(final MsgConv v) {
        final CharSequence[] items = {v.pinned ? "Unpin" : "Pin", v.muted ? "Unmute" : "Mute", v.unread > 0 ? "Mark as read" : "Mark as unread",
                v.archived ? "Unarchive" : "Archive", "Block", "Delete", "Select"};
        new IosDialog.Builder(this).setTitle(v.display()).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                switch (w) {
                    case 0:
                        runAction(MsgPrefs.A_PIN, v);
                        break;
                    case 1:
                        runAction(MsgPrefs.A_MUTE, v);
                        break;
                    case 2:
                        runAction(MsgPrefs.A_READ, v);
                        break;
                    case 3:
                        runAction(MsgPrefs.A_ARCHIVE, v);
                        break;
                    case 4:
                        MsgPrefs.add(LumenMessagesActivity.this, MsgPrefs.BLOCKED, MsgStore.norm(v.address));
                        Ui.toast(LumenMessagesActivity.this, "Blocked " + v.display());
                        load();
                        break;
                    case 5:
                        deleteMany(single(v));
                        break;
                    default:
                        picked.add(v.key);
                        setSelecting(true);
                }
            }
        }).show();
    }

    private void deleteMany(final List<MsgConv> victims) {
        if (victims.isEmpty()) {
            return;
        }
        new IosDialog.Builder(this).setTitle("Delete " + victims.size() + (victims.size() == 1 ? " conversation?" : " conversations?"))
                .setMessage(MsgStore.isDefault(this) ? "This removes the messages from the phone." : "Lumen is not your default SMS app, so these are only hidden here. Make it the default to delete them for real.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        final List<MsgConv> copy = new ArrayList<MsgConv>(victims);
                        setSelecting(false);
                        new Thread(new Runnable() {
                            @Override public void run() {
                                for (MsgConv cv : copy) {
                                    MsgStore.deleteConversation(LumenMessagesActivity.this, cv);
                                }
                                main.post(new Runnable() {
                                    @Override public void run() {
                                        load();
                                    }
                                });
                            }
                        }).start();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void setSelecting(boolean on) {
        selecting = on;
        if (!on) {
            picked.clear();
        }
        render();
    }

    private void updateSelectBar() {
        selectBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        selectCount.setText(picked.size() + " selected");
    }

    private void moreMenu() {
        final CharSequence[] items = {"Settings", "Cloud room", "Blocked senders", "Mark all as read"};
        new IosDialog.Builder(this).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w == 0) {
                    startActivity(new Intent(LumenMessagesActivity.this, MsgSettingsActivity.class));
                } else if (w == 1) {
                    startActivity(new Intent(LumenMessagesActivity.this, CloudRoomActivity.class));
                } else if (w == 2) {
                    startActivity(new Intent(LumenMessagesActivity.this, MsgSettingsActivity.class).putExtra("blocked", true));
                } else {
                    for (MsgConv cv : all) {
                        if (cv.unread > 0) {
                            MsgStore.markRead(LumenMessagesActivity.this, cv);
                        }
                    }
                    load();
                }
            }
        }).show();
    }
}
