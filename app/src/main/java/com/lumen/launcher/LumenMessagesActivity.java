package com.lumen.launcher;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.telephony.SmsManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lumen Messages: normal SMS threads, plus an encrypted "Cloud room" for text, photos and files between phones. */
public class LumenMessagesActivity extends Activity {

    private static final int PICK = 71;
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private LinearLayout content;
    private int tab; // 0 sms, 1 cloud
    private String openThread;
    private OnlineSyncMessenger room;
    private LinearLayout cloudList;
    private ScrollView cloudScroll;
    private volatile boolean polling;
    private int lastCount = -1;
    private String myName;
    private String myId;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.refresh(this);
        myId = Cfg.sp(this).getString("msg_id", null);
        if (myId == null) {
            myId = Long.toHexString(System.nanoTime());
            Cfg.sp(this).edit().putString("msg_id", myId).apply();
        }
        myName = Cfg.sp(this).getString("msg_name", android.os.Build.MODEL);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(0, Insets.statusBar(this), 0, Insets.navBar(this));
        LinearLayout tabs = new LinearLayout(this);
        String[] n = {"Messages", "Cloud room"};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            TextView t = Ui.text(this, n[i], 15, tab == i ? Ui.BLUE : Ui.FG);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Cfg.dp(this, 14), 0, Cfg.dp(this, 14));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tab = idx;
                    openThread = null;
                    rebuildTabs();
                }
            });
            tabs.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(tabs);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        String code = Cfg.sp(this).getString("msg_room", null);
        if (code != null) {
            join(code);
        }
        show();
    }

    private void rebuildTabs() {
        LinearLayout tabs = (LinearLayout) root.getChildAt(0);
        for (int i = 0; i < 2; i++) {
            ((TextView) tabs.getChildAt(i)).setTextColor(tab == i ? Ui.BLUE : Ui.FG);
        }
        show();
    }

    @Override
    protected void onDestroy() {
        polling = false;
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (openThread != null) {
            openThread = null;
            show();
        } else {
            super.onBackPressed();
        }
    }

    private void show() {
        content.removeAllViews();
        if (tab == 1) {
            cloud();
        } else if (openThread != null) {
            thread();
        } else {
            threads();
        }
    }

    // ---------------- SMS ----------------

    private void threads() {
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Cfg.dp(this, 10), 0, Cfg.dp(this, 20));
        sv.addView(list);
        content.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView compose = Ui.text(this, "New message", 15, Ui.BLUE);
        compose.setPadding(Cfg.dp(this, 20), Cfg.dp(this, 6), Cfg.dp(this, 20), Cfg.dp(this, 10));
        compose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.input(LumenMessagesActivity.this, "To", "Phone number", "", new Ui.StringCallback() {
                    @Override public void on(String s) {
                        if (s.trim().length() > 0) {
                            openThread = s.trim();
                            show();
                        }
                    }
                });
            }
        });
        list.addView(compose);
        LinearLayout g = Ui.group(this);
        list.addView(g);
        Map<String, String[]> seen = new LinkedHashMap<String, String[]>();
        try {
            Cursor c = getContentResolver().query(Uri.parse("content://sms"), new String[]{"address", "body"}, null, null, "date DESC LIMIT 400");
            if (c != null) {
                while (c.moveToNext()) {
                    String a = c.getString(0);
                    if (a != null && !seen.containsKey(a)) {
                        seen.put(a, new String[]{a, c.getString(1)});
                    }
                }
                c.close();
            }
        } catch (Throwable ignored) {
            // permission denied
        }
        for (final String[] t : seen.values()) {
            Ui.addTo(g, Ui.row(this, t[0], t[1], new View.OnClickListener() {
                @Override public void onClick(View v) {
                    openThread = t[0];
                    show();
                }
            }));
        }
        if (seen.isEmpty()) {
            Ui.addTo(g, Ui.row(this, "No conversations", "Allow SMS access if you expected some", null));
        }
    }

    private void thread() {
        TextView title = Ui.text(this, openThread, 17, Ui.FG);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Cfg.dp(this, 6), 0, Cfg.dp(this, 10));
        content.addView(title);
        final ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Cfg.dp(this, 12), 0, Cfg.dp(this, 12), Cfg.dp(this, 8));
        sv.addView(list);
        content.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        List<String[]> msgs = new ArrayList<String[]>();
        try {
            Cursor c = getContentResolver().query(Uri.parse("content://sms"), new String[]{"body", "type"},
                    "address=?", new String[]{openThread}, "date DESC LIMIT 80");
            if (c != null) {
                while (c.moveToNext()) {
                    msgs.add(0, new String[]{c.getString(0), String.valueOf(c.getInt(1))});
                }
                c.close();
            }
        } catch (Throwable ignored) {
            // permission denied
        }
        for (String[] m : msgs) {
            list.addView(bubble(m[0], !"1".equals(m[1]), null));
        }
        sv.post(new Runnable() {
            @Override public void run() {
                sv.fullScroll(View.FOCUS_DOWN);
            }
        });
        final EditText in = input("iMessage-style text");
        LinearLayout bar = bar(in, null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                String t = in.getText().toString().trim();
                if (t.length() == 0) {
                    return;
                }
                try {
                    SmsManager sm = SmsManager.getDefault();
                    sm.sendMultipartTextMessage(openThread, null, sm.divideMessage(t), null, null);
                    try {
                        android.content.ContentValues cv = new android.content.ContentValues();
                        cv.put("address", openThread);
                        cv.put("body", t);
                        cv.put("type", 2);
                        cv.put("date", System.currentTimeMillis());
                        getContentResolver().insert(Uri.parse("content://sms/sent"), cv);
                    } catch (Throwable ignored) {
                        // only the default SMS app may write the store on newer Android
                    }
                    in.setText("");
                    show();
                } catch (Throwable e) {
                    Ui.toast(LumenMessagesActivity.this, "Could not send");
                }
            }
        });
        content.addView(bar);
    }

    // ---------------- Cloud ----------------

    private void join(String code) {
        try {
            room = new OnlineSyncMessenger(this, code, myId);
            Cfg.sp(this).edit().putString("msg_room", code.trim().toUpperCase(java.util.Locale.US)).apply();
            lastCount = -1;
            startPolling();
        } catch (Throwable t) {
            room = null;
        }
    }

    private void cloud() {
        if (room == null) {
            LinearLayout g = Ui.group(this);
            ((LinearLayout.LayoutParams) g.getLayoutParams()).topMargin = Cfg.dp(this, 20);
            Ui.addTo(g, Ui.row(this, Glyph.SPARK, 0xFF0A84FF, "Create a room", "Get a 6 letter code to share", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String code = OnlineSyncMessenger.newRoomCode();
                    join(code);
                    show();
                }
            }));
            Ui.addTo(g, Ui.row(this, Glyph.GLOBE, 0xFF34C759, "Join a room", "Type the code from the other phone", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Ui.input(LumenMessagesActivity.this, "Room code", "ABC123", "", new Ui.StringCallback() {
                        @Override public void on(String s) {
                            if (s.trim().length() >= 4) {
                                join(s);
                                show();
                            }
                        }
                    });
                }
            }));
            Ui.addTo(g, Ui.row(this, Glyph.DOWNLOAD, 0xFFFF9F0A, "Send Lumen to another phone", "Shares the app through Quick Share, Bluetooth or any share option", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ShareApp.send(LumenMessagesActivity.this);
                }
            }));
            content.addView(g);
            TextView note = Ui.text(this, "Messages, photos and files are encrypted with the room code and kept on the relay for about 12 hours. Anyone with the code can read the room.", 12, Ui.SUB);
            note.setPadding(Cfg.dp(this, 32), Cfg.dp(this, 12), Cfg.dp(this, 32), 0);
            content.addView(note);
            return;
        }
        TextView head = Ui.text(this, "Room " + Cfg.sp(this).getString("msg_room", "") + "  \u2022  tap to share", 16, Ui.FG);
        head.setGravity(Gravity.CENTER);
        head.setPadding(0, Cfg.dp(this, 6), 0, Cfg.dp(this, 10));
        head.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new IosDialog.Builder(LumenMessagesActivity.this).setTitle("Room " + Cfg.sp(LumenMessagesActivity.this).getString("msg_room", ""))
                        .setItems(new CharSequence[]{"Share room code", "Send Lumen to another phone"}, new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int which) {
                                if (which == 0) {
                                    ShareApp.sendRoom(LumenMessagesActivity.this, Cfg.sp(LumenMessagesActivity.this).getString("msg_room", ""));
                                } else {
                                    ShareApp.send(LumenMessagesActivity.this);
                                }
                            }
                        }).show();
            }
        });
        head.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                polling = false;
                room = null;
                Cfg.sp(LumenMessagesActivity.this).edit().remove("msg_room").apply();
                show();
                return true;
            }
        });
        content.addView(head);
        cloudScroll = new ScrollView(this);
        cloudList = new LinearLayout(this);
        cloudList.setOrientation(LinearLayout.VERTICAL);
        cloudList.setPadding(Cfg.dp(this, 12), 0, Cfg.dp(this, 12), Cfg.dp(this, 8));
        cloudScroll.addView(cloudList);
        content.addView(cloudScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        final EditText in = input("Message");
        LinearLayout bar = bar(in, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(i, "Send a photo or file"), PICK);
            }
        }, new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String t = in.getText().toString().trim();
                if (t.length() == 0) {
                    return;
                }
                in.setText("");
                bg(new Task() {
                    @Override public void run() throws Exception {
                        room.sendText(myName, t);
                    }
                });
            }
        });
        content.addView(bar);
    }

    private interface Task {
        void run() throws Exception;
    }

    private void bg(final Task r) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    r.run();
                    refreshNow();
                } catch (Throwable t) {
                    toast("Failed: " + t.getMessage());
                }
            }
        }).start();
    }

    private void toast(final String s) {
        main.post(new Runnable() {
            @Override public void run() {
                Ui.toast(LumenMessagesActivity.this, s);
            }
        });
    }

    private void startPolling() {
        polling = true;
        new Thread(new Runnable() {
            @Override public void run() {
                while (polling && room != null) {
                    refreshNow();
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }).start();
    }

    private void refreshNow() {
        final OnlineSyncMessenger r = room;
        if (r == null) {
            return;
        }
        try {
            final List<OnlineSyncMessenger.Msg> list = r.poll();
            main.post(new Runnable() {
                @Override public void run() {
                    draw(list);
                }
            });
        } catch (Throwable ignored) {
            // offline; try again next tick
        }
    }

    private void draw(List<OnlineSyncMessenger.Msg> list) {
        if (cloudList == null || tab != 1 || list.size() == lastCount) {
            return;
        }
        lastCount = list.size();
        cloudList.removeAllViews();
        for (final OnlineSyncMessenger.Msg m : list) {
            boolean mine = myId.equals(m.sender);
            String label = (mine ? "" : m.name + "\n");
            if (m.fileUrl != null && m.fileUrl.length() > 0) {
                TextView b = bubble(label + "📎 " + m.fileName + "\n(tap to save)", mine, null);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        save(m);
                    }
                });
                cloudList.addView(b);
            } else {
                cloudList.addView(bubble(label + m.text, mine, null));
            }
        }
        cloudScroll.post(new Runnable() {
            @Override public void run() {
                cloudScroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private void save(final OnlineSyncMessenger.Msg m) {
        bg(new Task() {
            @Override public void run() throws Exception {
                byte[] data = room.download(m.fileUrl);
                File dir = new File(Environment.getExternalStorageDirectory(), "Download");
                dir.mkdirs();
                File f = new File(dir, m.fileName.replaceAll("[^A-Za-z0-9._-]", "_"));
                FileOutputStream o = new FileOutputStream(f);
                o.write(data);
                o.close();
                toast("Saved to Download/" + f.getName());
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK || res != RESULT_OK || data == null || data.getData() == null || room == null) {
            return;
        }
        final Uri u = data.getData();
        bg(new Task() {
            @Override public void run() throws Exception {
                ContentResolver cr = getContentResolver();
                String name = "file";
                Cursor c = cr.query(u, null, null, null, null);
                if (c != null) {
                    if (c.moveToFirst()) {
                        int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        if (i >= 0) {
                            name = c.getString(i);
                        }
                    }
                    c.close();
                }
                String type = cr.getType(u);
                InputStream in = cr.openInputStream(u);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > 14 * 1024 * 1024) {
                        throw new Exception("File is over 14 MB");
                    }
                }
                in.close();
                byte[] bytes = bo.toByteArray();
                boolean img = type != null && type.startsWith("image/");
                if (img) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = 1;
                    BitmapFactory.Options probe = new BitmapFactory.Options();
                    probe.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, probe);
                    while (probe.outWidth / o.inSampleSize > 2000) {
                        o.inSampleSize *= 2;
                    }
                    Bitmap bm = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
                    if (bm != null) {
                        ByteArrayOutputStream jo = new ByteArrayOutputStream();
                        bm.compress(Bitmap.CompressFormat.JPEG, 75, jo);
                        bytes = jo.toByteArray();
                        bm.recycle();
                    }
                }
                room.sendFile(myName, name, bytes, img);
            }
        });
    }

    // ---------------- shared bits ----------------

    private EditText input(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextColor(Ui.FG);
        e.setHintTextColor(Ui.SUB);
        e.setTextSize(16);
        e.setBackground(Ui.rounded(Ui.SURFACE, Cfg.dp(this, 20)));
        e.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 8), Cfg.dp(this, 14), Cfg.dp(this, 8));
        return e;
    }

    private LinearLayout bar(EditText in, View.OnClickListener attach, View.OnClickListener send) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Cfg.dp(this, 10), Cfg.dp(this, 6), Cfg.dp(this, 10), Cfg.dp(this, 8));
        if (attach != null) {
            TextView a = Ui.text(this, "+", 28, Ui.BLUE);
            a.setPadding(Cfg.dp(this, 8), 0, Cfg.dp(this, 12), 0);
            a.setOnClickListener(attach);
            bar.addView(a);
        }
        bar.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView s = Ui.text(this, "Send", 16, Ui.BLUE);
        s.setPadding(Cfg.dp(this, 12), 0, Cfg.dp(this, 6), 0);
        s.setOnClickListener(send);
        bar.addView(s);
        return bar;
    }

    private TextView bubble(String text, boolean mine, Object unused) {
        TextView t = Ui.text(this, text, 15, mine ? 0xFFFFFFFF : Ui.FG);
        t.setBackground(Ui.rounded(mine ? Ui.BLUE : Ui.SURFACE, Cfg.dp(this, 18)));
        t.setPadding(Cfg.dp(this, 14), Cfg.dp(this, 8), Cfg.dp(this, 14), Cfg.dp(this, 8));
        t.setMaxWidth(Cfg.dp(this, 260));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = mine ? Gravity.RIGHT : Gravity.LEFT;
        lp.topMargin = Cfg.dp(this, 4);
        t.setLayoutParams(lp);
        return t;
    }
}
