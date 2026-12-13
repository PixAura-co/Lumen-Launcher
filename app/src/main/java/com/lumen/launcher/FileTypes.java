package com.lumen.launcher;

import android.webkit.MimeTypeMap;

import java.io.File;
import java.util.HashMap;
import java.util.Locale;

/** File classification, MIME types and icon styling for Lumen Files. */
final class FileTypes {
    private FileTypes() {}

    static final int OTHER = 0, IMAGE = 1, VIDEO = 2, AUDIO = 3, DOC = 4, APK = 5, ARCHIVE = 6, FOLDER = 7;

    private static final HashMap<String, String> MIME = new HashMap<String, String>();
    private static final HashMap<String, Integer> KIND = new HashMap<String, Integer>();

    private static void reg(int kind, String mime, String... exts) {
        for (String e : exts) {
            MIME.put(e, mime);
            KIND.put(e, Integer.valueOf(kind));
        }
    }

    static {
        reg(IMAGE, "image/jpeg", "jpg", "jpeg", "jpe");
        reg(IMAGE, "image/png", "png");
        reg(IMAGE, "image/gif", "gif");
        reg(IMAGE, "image/webp", "webp");
        reg(IMAGE, "image/bmp", "bmp");
        reg(IMAGE, "image/heic", "heic", "heif");
        reg(IMAGE, "image/svg+xml", "svg");
        reg(VIDEO, "video/mp4", "mp4", "m4v");
        reg(VIDEO, "video/x-matroska", "mkv");
        reg(VIDEO, "video/3gpp", "3gp", "3gpp");
        reg(VIDEO, "video/webm", "webm");
        reg(VIDEO, "video/x-msvideo", "avi");
        reg(VIDEO, "video/quicktime", "mov");
        reg(VIDEO, "video/x-flv", "flv");
        reg(VIDEO, "video/mpeg", "mpg", "mpeg");
        reg(AUDIO, "audio/mpeg", "mp3");
        reg(AUDIO, "audio/mp4", "m4a");
        reg(AUDIO, "audio/aac", "aac");
        reg(AUDIO, "audio/x-wav", "wav");
        reg(AUDIO, "audio/ogg", "ogg", "oga", "opus");
        reg(AUDIO, "audio/flac", "flac");
        reg(AUDIO, "audio/amr", "amr");
        reg(AUDIO, "audio/midi", "mid", "midi");
        reg(DOC, "application/pdf", "pdf");
        reg(DOC, "application/msword", "doc");
        reg(DOC, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx");
        reg(DOC, "application/vnd.ms-excel", "xls");
        reg(DOC, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx");
        reg(DOC, "application/vnd.ms-powerpoint", "ppt");
        reg(DOC, "application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx");
        reg(DOC, "application/vnd.oasis.opendocument.text", "odt");
        reg(DOC, "application/vnd.oasis.opendocument.spreadsheet", "ods");
        reg(DOC, "application/vnd.oasis.opendocument.presentation", "odp");
        reg(DOC, "application/rtf", "rtf");
        reg(DOC, "application/epub+zip", "epub");
        reg(DOC, "text/csv", "csv");
        reg(DOC, "application/json", "json");
        reg(DOC, "text/html", "html", "htm");
        reg(DOC, "text/xml", "xml");
        reg(DOC, "text/x-vcard", "vcf");
        reg(DOC, "text/plain", "txt", "log", "md", "ini", "conf", "cfg", "yml", "yaml", "sh", "properties", "gradle",
                "kt", "java", "py", "c", "cpp", "h", "sql", "srt", "lrc", "js", "css");
        reg(APK, "application/vnd.android.package-archive", "apk");
        reg(ARCHIVE, "application/zip", "zip");
        reg(ARCHIVE, "application/x-rar-compressed", "rar");
        reg(ARCHIVE, "application/x-7z-compressed", "7z");
        reg(ARCHIVE, "application/x-tar", "tar");
        reg(ARCHIVE, "application/gzip", "gz", "tgz");
        reg(ARCHIVE, "application/x-bzip2", "bz2");
    }

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        if (i < 0 || i == name.length() - 1) {
            return "";
        }
        return name.substring(i + 1).toLowerCase(Locale.US);
    }

    static int kindOfName(String name) {
        String e = ext(name);
        Integer k = KIND.get(e);
        if (k != null) {
            return k.intValue();
        }
        String m = mime(name);
        if (m.startsWith("image/")) {
            return IMAGE;
        }
        if (m.startsWith("video/")) {
            return VIDEO;
        }
        if (m.startsWith("audio/")) {
            return AUDIO;
        }
        return OTHER;
    }

    static int kind(File f) {
        return f.isDirectory() ? FOLDER : kindOfName(f.getName());
    }

    static String mime(String name) {
        String e = ext(name);
        String m = MIME.get(e);
        if (m != null) {
            return m;
        }
        if (e.length() > 0) {
            try {
                String sys = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
                if (sys != null) {
                    return sys;
                }
            } catch (Throwable ignored) {
                // fall through
            }
        }
        return "*/*";
    }

    static boolean isTextual(String name) {
        String m = mime(name);
        return m.startsWith("text/") || m.equals("application/json") || m.equals("application/xml");
    }

    static boolean isZip(String name) {
        return ext(name).equals("zip");
    }

    static String label(int kind) {
        switch (kind) {
            case IMAGE: return "Images";
            case VIDEO: return "Videos";
            case AUDIO: return "Audio";
            case DOC: return "Documents";
            case APK: return "APKs";
            case ARCHIVE: return "Archives";
            case FOLDER: return "Folders";
            default: return "Other";
        }
    }

    static int color(int kind) {
        switch (kind) {
            case IMAGE: return 0xFFFF9F0A;
            case VIDEO: return 0xFFBF5AF2;
            case AUDIO: return 0xFFFF375F;
            case DOC: return 0xFF0A84FF;
            case APK: return 0xFF30D158;
            case ARCHIVE: return 0xFF8E6CF0;
            case FOLDER: return 0xFF3395FF;
            default: return 0xFF8E8E93;
        }
    }

    static int glyph(int kind) {
        switch (kind) {
            case IMAGE: return Glyph.PHOTOS;
            case VIDEO: return Glyph.CAMERA;
            case AUDIO: return Glyph.MUSIC;
            case DOC: return Glyph.NOTE;
            case APK: return Glyph.GRID;
            case ARCHIVE: return Glyph.SHIELD;
            case FOLDER: return Glyph.FOLDER;
            default: return Glyph.NOTE;
        }
    }

    static String human(long b) {
        if (b < 1024) {
            return b + " B";
        }
        if (b < 1024L * 1024L) {
            return String.format(Locale.US, "%.0f KB", b / 1024f);
        }
        if (b < 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.1f MB", b / 1048576f);
        }
        return String.format(Locale.US, "%.2f GB", b / 1073741824f);
    }
}
