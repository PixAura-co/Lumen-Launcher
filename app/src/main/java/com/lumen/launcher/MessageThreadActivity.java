package com.lumen.launcher;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.telephony.SmsMessage;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.TimePicker;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** One conversation: bubbles, date separators, delivery state, message actions, send, schedule, quick replies. */
public class MessageThreadActivity extends Activity {
    private static final int REQ_PICK = 91;
    private static final int REQ_DEFAULT = 92;
    private static final int RED = 0xFFFF3B30;

    private static final class Row {
        int kind;          // 0 date separator, 1 incoming, 2 outgoing
        MsgItem m;
        String label;
        boolean lastOut;
    }

    private static final class Holder {
        LinearLayout bubble;
        TextView body;
        TextView meta;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private String address = "";
    private String prefill;
    private long focusId;
    private volatile MsgConv conv;
    private final List<MsgItem> items = new ArrayList<MsgItem>();
    private final List<Row> rows = new ArrayList<Row>();
    private boolean starredOnly;
    private ListView lv;
    private RowAdapter adapter;
    private EditText input;
    private EditText toField;
    private LinearLayout toRow;
    private TextView nameView;
    private TextView subView;
    private TextView otpChip;
    private TextView counter;
    private TextView simBtn;
    private TextView strip;
    private FrameLayout sendBtn;
    private AvatarView avatar;
    private List<MsgSim.Sim> sims = new ArrayList<MsgSim.Sim>();
    private int sub = -1;
    private boolean resumed;
    private volatile boolean loading;
    private boolean pending;
    private boolean firstLoad = true;
    private ContentObserver observer;
    private int bubbleStyle;
    private int outColor;
    private int textSp;
    private int maxBubble;
    private String otpCode;

    private int dp(float v) {
        return Cfg.dp(this, v);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        Intent in = getIntent();
        String a = in == null ? null : in.getStringExtra("address");
        address = a == null ? "" : a.trim();
        prefill = in == null ? null : in.getStringExtra("prefill");
        focusId = in == null ? 0L : in.getLongExtra("focus", 0L);
        sub = MsgPrefs.getInt(this, "sms_sim", -1);
        try {
            sims = MsgSim.list(this);
        } catch (Throwable ignored) {
            sims = new ArrayList<MsgSim.Sim>();
        }
        MsgStore.askPerms(this);
        loadLook();
        buildUi();
        conv = new MsgConv();
        conv.key = "a" + MsgStore.norm(address);
        conv.address = address;
        showHeader();
        String draft = MsgPrefs.draft(this, "a" + MsgStore.norm(address));
        if (prefill != null && prefill.length() > 0) {
            input.setText(prefill);
            input.setSelection(input.getText().length());
        } else if (draft.length() > 0 && address.length() > 0) {
            input.setText(draft);
            input.setSelection(input.getText().length());
        }
    }

    private void loadLook() {
        bubbleStyle = MsgPrefs.bubbleStyle(this);
        outColor = MsgPrefs.outColor(this);
        textSp = MsgPrefs.textSize(this);
        maxBubble = Insets.screen(this).x * 74 / 100;
    }

    // ---------------- layout ----------------

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(0, MsgUi.topInset(this), 0, MsgUi.botInset(this));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(6), dp(8), dp(10), dp(8));
        FrameLayout back = new FrameLayout(this);
        back.addView(new MsgIcon(this, MsgIcon.CHEV_BACK, Ui.BLUE), new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                finish();
            }
        });
        head.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));
        avatar = new AvatarView(this);
        head.addView(avatar, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(10), 0, dp(6), 0);
        nameView = Ui.text(this, "", 17, Ui.FG);
        nameView.setTypeface(null, android.graphics.Typeface.BOLD);
        nameView.setSingleLine(true);
        subView = Ui.text(this, "", 12, Ui.SUB);
        subView.setSingleLine(true);
        col.addView(nameView);
        col.addView(subView);
        head.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout call = new FrameLayout(this);
        call.addView(new MsgIcon(this, MsgIcon.CALL, Ui.BLUE), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        call.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dial();
            }
        });
        head.addView(call, new LinearLayout.LayoutParams(dp(40), dp(40)));
        FrameLayout more = new FrameLayout(this);
        more.addView(new MsgIcon(this, MsgIcon.INFO, Ui.BLUE), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                threadMenu();
            }
        });
        head.addView(more, new LinearLayout.LayoutParams(dp(40), dp(40)));
        root.addView(head);
        root.addView(Ui.divider(this));

        toRow = new LinearLayout(this);
        toRow.setGravity(Gravity.CENTER_VERTICAL);
        toRow.setPadding(dp(16), dp(6), dp(10), dp(6));
        toRow.addView(Ui.text(this, "To:", 16, Ui.SUB));
        toField = MsgUi.field(this, "Number or name", "", false);
        toField.setInputType(InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = dp(10);
        toRow.addView(toField, tp);
        FrameLayout pick = new FrameLayout(this);
        pick.addView(new MsgIcon(this, MsgIcon.PERSON, Ui.BLUE), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_PICK);
                } catch (Throwable ignored) {
                    Ui.toast(MessageThreadActivity.this, "No contacts app found");
                }
            }
        });
        toRow.addView(pick, new LinearLayout.LayoutParams(dp(40), dp(40)));
        toRow.setVisibility(address.length() == 0 ? View.VISIBLE : View.GONE);
        root.addView(toRow);

        strip = Ui.text(this, "Make Lumen Messages your default to send and delete", 13, Ui.BLUE);
        strip.setGravity(Gravity.CENTER);
        strip.setPadding(dp(12), dp(8), dp(12), dp(8));
        strip.setBackgroundColor(Ui.SURFACE);
        strip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                askDefault();
            }
        });
        root.addView(strip);

        lv = new ListView(this);
        lv.setDivider(null);
        lv.setDividerHeight(0);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        lv.setCacheColorHint(0);
        lv.setVerticalScrollBarEnabled(false);
        lv.setPadding(0, dp(6), 0, dp(6));
        lv.setClipToPadding(false);
        adapter = new RowAdapter();
        lv.setAdapter(adapter);
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        otpChip = Ui.text(this, "", 14, 0xFFFFFFFF);
        otpChip.setGravity(Gravity.CENTER);
        otpChip.setPadding(dp(16), dp(8), dp(16), dp(8));
        otpChip.setBackground(Ui.rounded(Ui.BLUE, dp(18)));
        otpChip.setVisibility(View.GONE);
        otpChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (otpCode != null) {
                    copy(otpCode);
                    Ui.toast(MessageThreadActivity.this, "Code copied");
                }
            }
        });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.gravity = Gravity.CENTER_HORIZONTAL;
        op.topMargin = dp(4);
        root.addView(otpChip, op);

        counter = Ui.text(this, "", 11, Ui.SUB);
        counter.setGravity(Gravity.RIGHT);
        counter.setPadding(dp(16), dp(2), dp(70), 0);
        counter.setVisibility(View.GONE);
        root.addView(counter);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.BOTTOM);
        bar.setPadding(dp(8), dp(6), dp(8), dp(8));
        FrameLayout plus = new FrameLayout(this);
        plus.setBackground(Ui.rounded(Ui.light ? 0x14000000 : 0x26FFFFFF, dp(18)));
        plus.addView(new MsgIcon(this, MsgIcon.PLUS, Ui.BLUE), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        plus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                plusMenu();
            }
        });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(36), dp(36));
        pp.bottomMargin = dp(2);
        bar.addView(plus, pp);

        simBtn = Ui.text(this, "", 12, Ui.BLUE);
        simBtn.setGravity(Gravity.CENTER);
        simBtn.setPadding(dp(8), 0, dp(4), 0);
        simBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                chooseSim();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        sp.bottomMargin = dp(2);
        bar.addView(simBtn, sp);
        updateSimLabel();

        input = new EditText(this);
        input.setHint("Text message");
        input.setTextColor(Ui.FG);
        input.setHintTextColor(Ui.SUB);
        input.setTextSize(16);
        input.setBackground(Ui.rounded(Ui.light ? 0x14000000 : 0x26FFFFFF, dp(20)));
        input.setPadding(dp(14), dp(8), dp(14), dp(8));
        input.setMaxLines(5);
        if (MsgPrefs.enterSends(this)) {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
            input.setHorizontallyScrolling(false);
            input.setImeOptions(EditorInfo.IME_ACTION_SEND);
            input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(TextView tv, int actionId, KeyEvent ev) {
                    boolean enter = ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN;
                    if (actionId == EditorInfo.IME_ACTION_SEND || enter) {
                        doSend();
                        return true;
                    }
                    return false;
                }
            });
        } else {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        }
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {
                // unused
            }

            @Override public void onTextChanged(CharSequence s, int st, int bf, int c) {
                // unused
            }

            @Override public void afterTextChanged(Editable e) {
                onTyped(e.toString());
            }
        });
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ip.leftMargin = dp(4);
        bar.addView(input, ip);

        sendBtn = new FrameLayout(this);
        sendBtn.setBackground(Ui.rounded(outColor, dp(20)));
        sendBtn.addView(new MsgIcon(this, MsgIcon.SEND, 0xFFFFFFFF), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        sendBtn.setAlpha(0.4f);
        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                doSend();
            }
        });
        sendBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                scheduleMenu();
                return true;
            }
        });
        LinearLayout.LayoutParams sb = new LinearLayout.LayoutParams(dp(40), dp(40));
        sb.leftMargin = dp(6);
        bar.addView(sendBtn, sb);
        root.addView(bar);
        setContentView(root);
        updateStrip();
    }

    private void showHeader() {
        MsgConv cv = conv;
        String shown = cv != null ? cv.display() : address;
        if (address.length() == 0) {
            nameView.setText("New message");
            subView.setText("");
            subView.setVisibility(View.GONE);
            avatar.setName("#");
            return;
        }
        nameView.setText(shown);
        boolean named = cv != null && cv.name != null;
        subView.setVisibility(View.VISIBLE);
        subView.setText(named ? address : (MsgClassify.isSenderId(address) ? "Sender" : "Not in contacts"));
        avatar.setName(named ? cv.name : (MsgContacts.numeric(address) ? "#" : shown));
    }

    private void updateStrip() {
        strip.setVisibility(MsgStore.isDefault(this) ? View.GONE : View.VISIBLE);
    }

    private void updateSimLabel() {
        if (sims.size() < 2) {
            simBtn.setVisibility(View.GONE);
            return;
        }
        simBtn.setVisibility(View.VISIBLE);
        String t = "SIM";
        for (MsgSim.Sim s : sims) {
            if (s.subId == sub) {
                t = s.label.length() > 6 ? s.label.substring(0, 5) : s.label;
            }
        }
        simBtn.setText(t);
    }

    // ---------------- lifecycle ----------------

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (address.length() > 0) {
            MsgNotify.visibleKey = MsgStore.norm(address);
            MsgNotify.cancel(this, address);
        }
        if (observer == null) {
            observer = new ContentObserver(main) {
                @Override public void onChange(boolean selfChange) {
                    scheduleRefresh();
                }
            };
            try {
                getContentResolver().registerContentObserver(MsgStore.SMS, true, observer);
            } catch (Throwable ignored) {
                // no permission
            }
        }
        updateStrip();
        refresh();
    }

    @Override
    protected void onPause() {
        resumed = false;
        MsgNotify.visibleKey = "";
        if (observer != null) {
            try {
                getContentResolver().unregisterContentObserver(observer);
            } catch (Throwable ignored) {
                // already gone
            }
            observer = null;
        }
        saveDraft();
        super.onPause();
    }

    private void saveDraft() {
        if (address.length() > 0 && input != null) {
            MsgPrefs.setDraft(this, "a" + MsgStore.norm(address), input.getText().toString());
        }
    }

    private final Runnable refreshRun = new Runnable() {
        @Override public void run() {
            refresh();
        }
    };

    private void scheduleRefresh() {
        main.removeCallbacks(refreshRun);
        main.postDelayed(refreshRun, 250);
    }

    private void refresh() {
        if (address.length() == 0) {
            return;
        }
        if (loading) {
            pending = true;
            return;
        }
        loading = true;
        final String addr = address;
        final Context ctx = this;
        new Thread(new Runnable() {
            @Override public void run() {
                MsgConv found = null;
                List<MsgItem> list = null;
                try {
                    found = MsgStore.findConv(ctx, addr);
                    list = MsgStore.loadThread(ctx, found);
                    if (resumed && found.unread > 0) {
                        MsgStore.markRead(ctx, found);
                        MsgNotify.cancel(ctx, addr);
                    }
                } catch (Throwable ignored) {
                    found = null;
                }
                final MsgConv fc = found;
                final List<MsgItem> fl = list;
                main.post(new Runnable() {
                    @Override public void run() {
                        loading = false;
                        if (fc != null && fl != null && addr.equals(address)) {
                            apply(fc, fl);
                        }
                        if (pending) {
                            pending = false;
                            refresh();
                        }
                    }
                });
            }
        }).start();
    }

    private void apply(MsgConv fc, List<MsgItem> fl) {
        conv = fc;
        items.clear();
        items.addAll(fl);
        boolean wasBottom = firstLoad || lv.getLastVisiblePosition() >= adapter.getCount() - 2;
        rebuildRows();
        adapter.notifyDataSetChanged();
        showHeader();
        int target = -1;
        if (focusId != 0) {
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).m != null && rows.get(i).m.id == focusId) {
                    target = i;
                }
            }
        }
        if (target >= 0 && firstLoad) {
            lv.setSelection(target);
        } else if (wasBottom && adapter.getCount() > 0) {
            lv.setSelection(adapter.getCount() - 1);
        }
        firstLoad = false;
        showOtp();
    }

    private void showOtp() {
        otpCode = null;
        if (MsgPrefs.otp(this)) {
            for (int i = items.size() - 1; i >= 0; i--) {
                MsgItem m = items.get(i);
                if (m.incoming()) {
                    if (System.currentTimeMillis() - m.date < 30L * 60000L) {
                        otpCode = MsgClassify.otp(m.body);
                    }
                    break;
                }
            }
        }
        if (otpCode == null) {
            otpChip.setVisibility(View.GONE);
        } else {
            otpChip.setText("Copy code " + otpCode);
            otpChip.setVisibility(View.VISIBLE);
        }
    }

    private void rebuildRows() {
        rows.clear();
        Set<String> starred = Cfg.set(this, MsgPrefs.STARRED);
        Calendar cal = Calendar.getInstance();
        Calendar now = Calendar.getInstance();
        long today = now.get(Calendar.YEAR) * 1000L + now.get(Calendar.DAY_OF_YEAR);
        now.add(Calendar.DAY_OF_YEAR, -1);
        long yesterday = now.get(Calendar.YEAR) * 1000L + now.get(Calendar.DAY_OF_YEAR);
        long lastDay = -1;
        Row lastOutRow = null;
        for (MsgItem m : items) {
            if (starredOnly && !starred.contains(String.valueOf(m.id))) {
                continue;
            }
            cal.setTimeInMillis(m.date);
            long day = cal.get(Calendar.YEAR) * 1000L + cal.get(Calendar.DAY_OF_YEAR);
            if (day != lastDay) {
                lastDay = day;
                Row sep = new Row();
                sep.kind = 0;
                if (day == today) {
                    sep.label = "Today";
                } else if (day == yesterday) {
                    sep.label = "Yesterday";
                } else {
                    sep.label = new SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(new Date(m.date));
                }
                rows.add(sep);
            }
            Row r = new Row();
            r.kind = m.incoming() ? 1 : 2;
            r.m = m;
            rows.add(r);
            if (!m.incoming()) {
                lastOutRow = r;
            }
        }
        if (lastOutRow != null) {
            lastOutRow.lastOut = true;
        }
    }

    // ---------------- adapter ----------------

    private final class RowAdapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int p) { return rows.get(p); }
        @Override public long getItemId(int p) { return p; }
        @Override public int getViewTypeCount() { return 3; }
        @Override public int getItemViewType(int p) { return rows.get(p).kind; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            Row r = rows.get(pos);
            if (r.kind == 0) {
                TextView t = convert instanceof TextView ? (TextView) convert : null;
                if (t == null) {
                    t = Ui.text(MessageThreadActivity.this, "", 12, Ui.SUB);
                    t.setGravity(Gravity.CENTER);
                    t.setPadding(0, dp(10), 0, dp(6));
                }
                t.setText(r.label);
                return t;
            }
            LinearLayout wrap;
            Holder h;
            if (convert instanceof LinearLayout && convert.getTag() instanceof Holder) {
                wrap = (LinearLayout) convert;
                h = (Holder) convert.getTag();
            } else {
                wrap = new LinearLayout(MessageThreadActivity.this);
                wrap.setPadding(dp(12), dp(2), dp(12), dp(2));
                h = new Holder();
                h.bubble = new LinearLayout(MessageThreadActivity.this);
                h.bubble.setOrientation(LinearLayout.VERTICAL);
                h.bubble.setPadding(dp(13), dp(8), dp(13), dp(6));
                h.body = new TextView(MessageThreadActivity.this);
                h.body.setMaxWidth(maxBubble);
                h.meta = new TextView(MessageThreadActivity.this);
                h.meta.setTextSize(10);
                h.meta.setGravity(Gravity.RIGHT);
                h.bubble.addView(h.body);
                LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                mp.topMargin = dp(2);
                h.bubble.addView(h.meta, mp);
                wrap.addView(h.bubble, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                wrap.setTag(h);
            }
            bind(wrap, h, r);
            return wrap;
        }
    }

    private void bind(LinearLayout wrap, Holder h, final Row r) {
        final MsgItem m = r.m;
        boolean out = r.kind == 2;
        wrap.setGravity(out ? Gravity.RIGHT : Gravity.LEFT);
        h.body.setTextSize(textSp);
        h.body.setText(m.body);
        h.body.setTextColor(out ? 0xFFFFFFFF : Ui.FG);
        h.body.setLinkTextColor(out ? 0xFFFFFFFF : Ui.BLUE);
        Linkify.addLinks(h.body, Linkify.WEB_URLS | Linkify.EMAIL_ADDRESSES | Linkify.PHONE_NUMBERS);
        boolean failed = out && (m.type == 5 || m.status == 64);
        String time = DateFormat.getTimeFormat(this).format(new Date(m.date));
        String st = out ? statusText(m, r.lastOut) : "";
        boolean star = MsgPrefs.in(this, MsgPrefs.STARRED, String.valueOf(m.id));
        h.meta.setText((star ? "★ " : "") + time + (st.length() > 0 ? "  " + st : ""));
        h.meta.setTextColor(failed ? (out ? 0xFFFFD0CC : RED) : (out ? 0xCCFFFFFF : Ui.SUB));
        h.bubble.setBackground(bubbleBg(out, failed, m.id == focusId));
        View.OnLongClickListener ll = new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showActions(m);
                return true;
            }
        };
        wrap.setOnLongClickListener(ll);
        h.bubble.setOnLongClickListener(ll);
        h.body.setOnLongClickListener(ll);
        View.OnClickListener cl = null;
        if (failed) {
            cl = new View.OnClickListener() {
                @Override public void onClick(View v) {
                    retryDialog(m);
                }
            };
        }
        wrap.setOnClickListener(cl);
        h.bubble.setOnClickListener(cl);
        if (cl == null) {
            wrap.setClickable(false);
            h.bubble.setClickable(false);
        }
    }

    private String statusText(MsgItem m, boolean lastOut) {
        if (m.type == 5 || m.status == 64) {
            return "Not delivered. Tap to retry";
        }
        if (m.type == 4 || m.type == 6) {
            return "Sending...";
        }
        if (m.type == 2) {
            if (m.status == 0) {
                return "Delivered";
            }
            return lastOut ? "Sent" : "";
        }
        return "";
    }

    private GradientDrawable bubbleBg(boolean out, boolean failed, boolean focus) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(failed ? RED : (out ? outColor : (Ui.light ? 0xFFE9E9EB : 0xFF2A2A2E)));
        float big = dp(18);
        float small = dp(4);
        float[] rad;
        if (bubbleStyle == 1) {
            float sq = dp(6);
            rad = new float[]{sq, sq, sq, sq, sq, sq, sq, sq};
        } else if (bubbleStyle == 2) {
            rad = out ? new float[]{big, big, big, big, small, small, big, big}
                    : new float[]{big, big, big, big, big, big, small, small};
        } else {
            rad = new float[]{big, big, big, big, big, big, big, big};
        }
        g.setCornerRadii(rad);
        if (focus) {
            g.setStroke(dp(2), Ui.light ? 0xFF000000 : 0xFFFFFFFF);
        }
        return g;
    }

    // ---------------- typing and sending ----------------

    private void onTyped(String text) {
        sendBtn.setAlpha(text.trim().length() == 0 ? 0.4f : 1f);
        if (text.length() == 0) {
            counter.setVisibility(View.GONE);
            return;
        }
        try {
            int[] cl = SmsMessage.calculateLength(text, false);
            if (cl[0] > 1 || cl[2] < 20) {
                counter.setText(cl[2] + " left" + (cl[0] > 1 ? "  -  " + cl[0] + " parts" : ""));
                counter.setVisibility(View.VISIBLE);
            } else {
                counter.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {
            counter.setVisibility(View.GONE);
        }
    }

    private List<String> recipients() {
        List<String> out = new ArrayList<String>();
        if (address.length() > 0) {
            out.add(address);
            return out;
        }
        for (String p : toField.getText().toString().split("[,;]")) {
            String t = p.trim();
            if (t.length() > 0) {
                out.add(t);
            }
        }
        return out;
    }

    private void doSend() {
        final String text = input.getText().toString();
        if (text.trim().length() == 0) {
            return;
        }
        final List<String> to = recipients();
        if (to.isEmpty()) {
            Ui.toast(this, "Enter a phone number first");
            return;
        }
        final int simId = sub;
        final Context ctx = this;
        input.setText("");
        if (address.length() == 0) {
            address = to.get(0);
            toRow.setVisibility(View.GONE);
            conv = new MsgConv();
            conv.key = "a" + MsgStore.norm(address);
            conv.address = address;
            conv.name = MsgContacts.lookup(this, address);
            MsgNotify.visibleKey = MsgStore.norm(address);
            showHeader();
        }
        MsgPrefs.setDraft(this, "a" + MsgStore.norm(address), "");
        new Thread(new Runnable() {
            @Override public void run() {
                boolean any = false;
                for (String dest : to) {
                    if (MsgSender.send(ctx, dest, text, simId) != 0) {
                        any = true;
                    }
                }
                final boolean ok = any;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (!ok) {
                            Ui.toast(ctx, "Could not send. Check SMS permission and signal");
                        }
                        scheduleRefresh();
                    }
                });
            }
        }).start();
    }

    // ---------------- menus ----------------

    private void plusMenu() {
        final List<String> labels = new ArrayList<String>();
        labels.add("Quick replies");
        labels.add("Schedule send");
        if (sims.size() > 1) {
            labels.add("Choose SIM");
        }
        new IosDialog.Builder(this).setItems(labels.toArray(new String[labels.size()]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                String s = labels.get(which);
                if ("Quick replies".equals(s)) {
                    quickReplies();
                } else if ("Schedule send".equals(s)) {
                    scheduleMenu();
                } else {
                    chooseSim();
                }
            }
        }).show();
    }

    private void chooseSim() {
        if (sims.size() < 2) {
            return;
        }
        final String[] names = new String[sims.size() + 1];
        names[0] = "Ask the system (default SIM)";
        for (int i = 0; i < sims.size(); i++) {
            names[i + 1] = sims.get(i).label;
        }
        new IosDialog.Builder(this).setTitle("Send with").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                sub = which == 0 ? -1 : sims.get(which - 1).subId;
                MsgPrefs.putInt(MessageThreadActivity.this, "sms_sim", sub);
                updateSimLabel();
            }
        }).show();
    }

    private void quickReplies() {
        final List<String> t = MsgPrefs.templates(this);
        final String[] labels = new String[t.size() + 1];
        for (int i = 0; i < t.size(); i++) {
            labels[i] = t.get(i);
        }
        labels[t.size()] = "Edit quick replies...";
        new IosDialog.Builder(this).setTitle("Quick replies").setItems(labels, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                if (which == t.size()) {
                    editTemplates(MessageThreadActivity.this, null);
                } else {
                    input.setText(t.get(which));
                    input.setSelection(input.getText().length());
                }
            }
        }).show();
    }

    /** One quick reply per line. */
    static void editTemplates(final Context c, final Runnable done) {
        final EditText e = MsgUi.field(c, "One reply per line", "", true);
        StringBuilder sb = new StringBuilder();
        for (String s : MsgPrefs.templates(c)) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(s);
        }
        e.setText(sb.toString());
        e.setMinLines(5);
        e.setGravity(Gravity.TOP);
        new IosDialog.Builder(c).setTitle("Quick replies").setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        List<String> out = new ArrayList<String>();
                        for (String line : e.getText().toString().split("\n")) {
                            if (line.trim().length() > 0) {
                                out.add(line.trim());
                            }
                        }
                        MsgPrefs.putTemplates(c, out);
                        if (done != null) {
                            done.run();
                        }
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void scheduleMenu() {
        final String text = input.getText().toString();
        if (text.trim().length() == 0) {
            Ui.toast(this, "Type a message to schedule first");
            return;
        }
        final List<String> to = recipients();
        if (to.isEmpty()) {
            Ui.toast(this, "Enter a phone number first");
            return;
        }
        String[] opts = {"In 1 hour", "In 3 hours", "Tomorrow morning (8:00)", "Pick date and time..."};
        new IosDialog.Builder(this).setTitle("Schedule send").setItems(opts, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                long now = System.currentTimeMillis();
                if (which == 0) {
                    doSchedule(to, text, now + 3600000L);
                } else if (which == 1) {
                    doSchedule(to, text, now + 3L * 3600000L);
                } else if (which == 2) {
                    Calendar c = Calendar.getInstance();
                    c.add(Calendar.DAY_OF_YEAR, 1);
                    c.set(Calendar.HOUR_OF_DAY, 8);
                    c.set(Calendar.MINUTE, 0);
                    c.set(Calendar.SECOND, 0);
                    doSchedule(to, text, c.getTimeInMillis());
                } else {
                    pickTime(to, text);
                }
            }
        }).show();
    }

    private void pickTime(final List<String> to, final String text) {
        final Calendar c = Calendar.getInstance();
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(DatePicker view, int y, int mo, int day) {
                c.set(Calendar.YEAR, y);
                c.set(Calendar.MONTH, mo);
                c.set(Calendar.DAY_OF_MONTH, day);
                new TimePickerDialog(MessageThreadActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker tp, int hh, int mm) {
                        c.set(Calendar.HOUR_OF_DAY, hh);
                        c.set(Calendar.MINUTE, mm);
                        c.set(Calendar.SECOND, 0);
                        doSchedule(to, text, c.getTimeInMillis());
                    }
                }, 9, 0, DateFormat.is24HourFormat(MessageThreadActivity.this)).show();
            }
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void doSchedule(List<String> to, String text, long when) {
        if (when < System.currentTimeMillis() + 30000L) {
            Ui.toast(this, "Pick a time in the future");
            return;
        }
        for (String dest : to) {
            MsgSched.add(this, dest, text, sub, when);
        }
        input.setText("");
        MsgPrefs.setDraft(this, "a" + MsgStore.norm(address), "");
        Ui.toast(this, "Scheduled for " + new SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(new Date(when)));
    }

    private MsgConv curConv() {
        MsgConv cv = conv;
        if (cv == null) {
            cv = new MsgConv();
            cv.key = "a" + MsgStore.norm(address);
            cv.address = address;
        }
        return cv;
    }

    private void threadMenu() {
        if (address.length() == 0) {
            return;
        }
        final MsgConv cv = curConv();
        final boolean blocked = MsgStore.isBlocked(this, address);
        final List<String> labels = new ArrayList<String>();
        labels.add(cv.pinned ? "Unpin conversation" : "Pin conversation");
        labels.add(cv.muted ? "Unmute" : "Mute");
        labels.add(cv.archived ? "Move to inbox" : "Archive");
        labels.add(starredOnly ? "Show all messages" : "Show starred only");
        if (cv.name == null && MsgContacts.numeric(address)) {
            labels.add("Add to contacts");
        }
        labels.add(blocked ? "Unblock number" : "Block number");
        labels.add("Delete conversation");
        new IosDialog.Builder(this).setItems(labels.toArray(new String[labels.size()]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                String s = labels.get(which);
                if (s.toLowerCase(Locale.US).endsWith("pin conversation")) {
                    MsgPrefs.toggle(MessageThreadActivity.this, MsgPrefs.PINNED, cv.key);
                    refresh();
                } else if (s.endsWith("mute") || s.equals("Mute")) {
                    MsgPrefs.toggle(MessageThreadActivity.this, MsgPrefs.MUTED, MsgStore.muteKey(cv));
                    Ui.toast(MessageThreadActivity.this, cv.muted ? "Notifications on" : "Muted");
                    refresh();
                } else if ("Archive".equals(s) || "Move to inbox".equals(s)) {
                    MsgPrefs.toggle(MessageThreadActivity.this, MsgPrefs.ARCHIVED, cv.key);
                    finish();
                } else if (s.startsWith("Show")) {
                    starredOnly = !starredOnly;
                    rebuildRows();
                    adapter.notifyDataSetChanged();
                } else if ("Add to contacts".equals(s)) {
                    addContact();
                } else if (s.endsWith("lock number")) {
                    MsgPrefs.toggle(MessageThreadActivity.this, MsgPrefs.BLOCKED, MsgStore.norm(address));
                    Ui.toast(MessageThreadActivity.this, blocked ? "Unblocked" : "Blocked. New texts from this number are dropped");
                    if (!blocked) {
                        finish();
                    }
                } else {
                    confirmDeleteConv();
                }
            }
        }).show();
    }

    private void confirmDeleteConv() {
        final boolean def = MsgStore.isDefault(this);
        new IosDialog.Builder(this).setTitle(def ? "Delete conversation?" : "Hide conversation?")
                .setMessage(def ? "All messages with this number will be deleted from your phone."
                        : "Lumen Messages is not your default SMS app, so this conversation will only be hidden here. "
                        + "Make it your default to delete messages for real.")
                .setPositiveButton(def ? "Delete" : "Hide", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        boolean real = MsgStore.deleteConversation(MessageThreadActivity.this, curConv());
                        Ui.toastLong(MessageThreadActivity.this, real ? "Conversation deleted" : "Hidden here only");
                        address = "";
                        finish();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void showActions(final MsgItem m) {
        final List<String> labels = new ArrayList<String>();
        if (!m.incoming() && (m.type == 5 || m.status == 64)) {
            labels.add("Resend");
        }
        labels.add("Copy text");
        labels.add("Forward");
        labels.add("Share");
        final boolean star = MsgPrefs.in(this, MsgPrefs.STARRED, String.valueOf(m.id));
        labels.add(star ? "Unstar" : "Star");
        labels.add("Details");
        labels.add("Delete");
        new IosDialog.Builder(this).setItems(labels.toArray(new String[labels.size()]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                String s = labels.get(which);
                if ("Resend".equals(s)) {
                    resend(m);
                } else if ("Copy text".equals(s)) {
                    copy(m.body);
                    Ui.toast(MessageThreadActivity.this, "Copied");
                } else if ("Forward".equals(s)) {
                    Intent f = new Intent(MessageThreadActivity.this, MessageThreadActivity.class);
                    f.putExtra("address", "");
                    f.putExtra("prefill", m.body);
                    startActivity(f);
                } else if ("Share".equals(s)) {
                    Intent sh = new Intent(Intent.ACTION_SEND);
                    sh.setType("text/plain");
                    sh.putExtra(Intent.EXTRA_TEXT, m.body);
                    startActivity(Intent.createChooser(sh, "Share message"));
                } else if ("Star".equals(s) || "Unstar".equals(s)) {
                    MsgPrefs.toggle(MessageThreadActivity.this, MsgPrefs.STARRED, String.valueOf(m.id));
                    adapter.notifyDataSetChanged();
                } else if ("Details".equals(s)) {
                    details(m);
                } else {
                    confirmDelete(m);
                }
            }
        }).show();
    }

    private void retryDialog(final MsgItem m) {
        new IosDialog.Builder(this).setItems(new String[]{"Resend", "Delete"}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                if (which == 0) {
                    resend(m);
                } else {
                    confirmDelete(m);
                }
            }
        }).show();
    }

    private void resend(final MsgItem m) {
        final Context ctx = this;
        final int simId = sub;
        final String dest = m.address.length() > 0 ? m.address : address;
        new Thread(new Runnable() {
            @Override public void run() {
                MsgStore.deleteMessage(ctx, m);
                MsgSender.send(ctx, dest, m.body, simId);
                main.post(new Runnable() {
                    @Override public void run() {
                        scheduleRefresh();
                    }
                });
            }
        }).start();
    }

    private void confirmDelete(final MsgItem m) {
        final boolean def = MsgStore.isDefault(this) || m.local;
        new IosDialog.Builder(this).setTitle(def ? "Delete message?" : "Hide message?")
                .setMessage(def ? "This message will be deleted."
                        : "Lumen Messages is not your default SMS app, so this message will only be hidden here. "
                        + "Make it your default to delete it from the phone.")
                .setPositiveButton(def ? "Delete" : "Hide", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        boolean real = MsgStore.deleteMessage(MessageThreadActivity.this, m);
                        if (!real) {
                            Ui.toastLong(MessageThreadActivity.this, "Hidden here only");
                        }
                        refresh();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void details(MsgItem m) {
        int parts = 1;
        try {
            parts = SmsMessage.calculateLength(m.body, false)[0];
        } catch (Throwable ignored) {
            // keep 1
        }
        String kind = m.incoming() ? "Received from " : "Sent to ";
        String st = m.incoming() ? "" : "\nStatus: " + describe(m);
        String msg = kind + (m.address.length() > 0 ? m.address : address)
                + "\nTime: " + new SimpleDateFormat("EEE d MMM yyyy, HH:mm:ss", Locale.getDefault()).format(new Date(m.date))
                + st
                + "\nLength: " + m.body.length() + " characters, " + parts + (parts == 1 ? " part" : " parts")
                + (m.local ? "\nStored only inside Lumen Messages" : "");
        new IosDialog.Builder(this).setTitle("Message details").setMessage(msg).setPositiveButton("OK", null).show();
    }

    private String describe(MsgItem m) {
        if (m.type == 5 || m.status == 64) {
            return "Not delivered";
        }
        if (m.type == 4 || m.type == 6) {
            return "Sending";
        }
        return m.status == 0 ? "Delivered" : "Sent";
    }

    private void copy(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Message", s));
        } catch (Throwable ignored) {
            // clipboard unavailable
        }
    }

    private void dial() {
        if (address.length() == 0 || !MsgContacts.numeric(address)) {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(address))));
        } catch (Throwable ignored) {
            Ui.toast(this, "No phone app found");
        }
    }

    private void addContact() {
        try {
            Intent i = new Intent(Intent.ACTION_INSERT_OR_EDIT);
            i.setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE);
            i.putExtra(ContactsContract.Intents.Insert.PHONE, address);
            startActivity(i);
        } catch (Throwable ignored) {
            Ui.toast(this, "No contacts app found");
        }
    }

    private void askDefault() {
        try {
            startActivityForResult(MsgStore.changeDefaultIntent(this), REQ_DEFAULT);
        } catch (Throwable ignored) {
            Ui.toast(this, "Open Settings > Default apps to choose Lumen Messages");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_DEFAULT) {
            updateStrip();
            scheduleRefresh();
        } else if (req == REQ_PICK && res == RESULT_OK && data != null && data.getData() != null) {
            Cursor cur = null;
            try {
                cur = getContentResolver().query(data.getData(), new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                        null, null, null);
                if (cur != null && cur.moveToFirst() && cur.getString(0) != null) {
                    String cur0 = toField.getText().toString().trim();
                    String add = cur.getString(0);
                    toField.setText(cur0.length() == 0 ? add : cur0 + ", " + add);
                }
            } catch (Throwable ignored) {
                // no permission
            } finally {
                if (cur != null) {
                    cur.close();
                }
            }
        }
    }
}
