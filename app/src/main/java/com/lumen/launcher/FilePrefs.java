package com.lumen.launcher;

import android.content.Context;

/** Preference keys and typed getters for Lumen Files (all stored in the shared Cfg preferences). */
final class FilePrefs {
    private FilePrefs() {}

    static final String VIEW = "files_view";                 // 0 list, 1 grid
    static final String SORT = "files_sort_key";             // 0 name, 1 date, 2 size, 3 type
    static final String DESC = "files_sort_desc";
    static final String DIRS_FIRST = "files_dirs_first";
    static final String HIDDEN = "files_hidden";
    static final String THUMBS = "files_thumbs";
    static final String TRASH_ON = "files_trash_on";
    static final String TRASH_DAYS = "files_trash_days";     // 0 = never purge
    static final String CONFIRM = "files_confirm_delete";
    static final String START = "files_start";               // 0 home, 1 internal storage
    static final String TX_PIN_ON = "files_tx_pin_on";
    static final String TX_PIN = "files_tx_pin";
    static final String TX_PORT = "files_tx_port";
    static final String TX_UPLOAD = "files_tx_upload";

    static int getInt(Context c, String k, int def) {
        return Cfg.sp(c).getInt(k, def);
    }

    static void putInt(Context c, String k, int v) {
        Cfg.sp(c).edit().putInt(k, v).apply();
    }
}
