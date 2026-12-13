package com.lumen.launcher;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** File operations for Lumen Files: copy, move, delete, zip, unzip, MD5. Everything is blocking; call off the UI thread. */
final class FileOps {
    private FileOps() {}

    /** Progress and cancel flag shared between a worker thread and the UI. */
    static final class Job {
        volatile long done;
        volatile long total;
        volatile String name = "";
        volatile boolean cancel;
    }

    static long treeSize(File f) {
        if (!f.isDirectory()) {
            return f.length();
        }
        long s = 0;
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                s += treeSize(k);
            }
        }
        return s;
    }

    static int countTree(File f) {
        if (!f.isDirectory()) {
            return 1;
        }
        int n = 0;
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                n += countTree(k);
            }
        }
        return n;
    }

    /** name, then "name (1).ext", "name (2).ext" ... until the file does not exist in dir. */
    static File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) {
            return f;
        }
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int i = 1; i < 10000; i++) {
            f = new File(dir, base + " (" + i + ")" + ext);
            if (!f.exists()) {
                return f;
            }
        }
        return new File(dir, base + "_" + System.currentTimeMillis() + ext);
    }

    static boolean deleteTree(File f) {
        File[] kids = f.isDirectory() ? f.listFiles() : null;
        if (kids != null) {
            for (File k : kids) {
                deleteTree(k);
            }
        }
        return f.delete();
    }

    /** True when child is parent itself or lies somewhere below it. */
    static boolean isInside(File parent, File child) {
        try {
            String p = parent.getCanonicalPath();
            String c = child.getCanonicalPath();
            return c.equals(p) || c.startsWith(p.endsWith("/") ? p : p + "/");
        } catch (IOException e) {
            return false;
        }
    }

    static void copyTree(File src, File dst, Job job, byte[] buf) throws IOException {
        if (job.cancel) {
            throw new IOException("Cancelled");
        }
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) {
                throw new IOException("Cannot create " + dst.getName());
            }
            File[] kids = src.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    copyTree(k, new File(dst, k.getName()), job, buf);
                }
            }
            return;
        }
        job.name = src.getName();
        InputStream in = new FileInputStream(src);
        OutputStream out = null;
        boolean ok = false;
        try {
            out = new FileOutputStream(dst);
            int n;
            while ((n = in.read(buf)) > 0) {
                if (job.cancel) {
                    throw new IOException("Cancelled");
                }
                out.write(buf, 0, n);
                job.done += n;
            }
            ok = true;
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // ignore
            }
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                    ok = false;
                }
            }
            if (!ok) {
                dst.delete();
            }
        }
        dst.setLastModified(src.lastModified());
    }

    /** Rename when possible (instant), otherwise copy then delete the source. */
    static void move(File src, File dst, Job job, byte[] buf) throws IOException {
        job.name = src.getName();
        long size = src.isDirectory() ? 0 : src.length();
        if (src.renameTo(dst)) {
            job.done += size;
            return;
        }
        copyTree(src, dst, job, buf);
        if (!deleteTree(src)) {
            throw new IOException("Copied, but could not remove " + src.getName());
        }
    }

    static void zip(List<File> srcs, File out, Job job) throws IOException {
        ZipOutputStream zo = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)));
        boolean ok = false;
        try {
            byte[] buf = new byte[32768];
            for (File f : srcs) {
                addZip(zo, f, "", out, job, buf);
            }
            ok = true;
        } finally {
            try {
                zo.close();
            } catch (IOException ignored) {
                ok = false;
            }
            if (!ok) {
                out.delete();
            }
        }
    }

    private static void addZip(ZipOutputStream zo, File f, String prefix, File outFile, Job job, byte[] buf)
            throws IOException {
        if (job.cancel) {
            throw new IOException("Cancelled");
        }
        if (f.equals(outFile)) {
            return;
        }
        String entry = prefix + f.getName();
        if (f.isDirectory()) {
            ZipEntry de = new ZipEntry(entry + "/");
            de.setTime(f.lastModified());
            zo.putNextEntry(de);
            zo.closeEntry();
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    addZip(zo, k, entry + "/", outFile, job, buf);
                }
            }
            return;
        }
        job.name = f.getName();
        ZipEntry ze = new ZipEntry(entry);
        ze.setTime(f.lastModified());
        zo.putNextEntry(ze);
        InputStream in = new FileInputStream(f);
        try {
            int n;
            while ((n = in.read(buf)) > 0) {
                if (job.cancel) {
                    throw new IOException("Cancelled");
                }
                zo.write(buf, 0, n);
                job.done += n;
            }
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
        zo.closeEntry();
    }

    static long zipTotal(File zip) throws IOException {
        ZipFile zf = new ZipFile(zip);
        try {
            long t = 0;
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                long s = en.nextElement().getSize();
                if (s > 0) {
                    t += s;
                }
            }
            return t;
        } finally {
            try {
                zf.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    /** Extracts into dest (created if needed). Entries that would escape dest are skipped. */
    static int unzip(File zip, File dest, Job job) throws IOException {
        if (!dest.exists() && !dest.mkdirs()) {
            throw new IOException("Cannot create folder");
        }
        String destPath = dest.getCanonicalPath();
        String guard = destPath.endsWith("/") ? destPath : destPath + "/";
        ZipFile zf = new ZipFile(zip);
        int count = 0;
        try {
            byte[] buf = new byte[32768];
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                if (job.cancel) {
                    throw new IOException("Cancelled");
                }
                ZipEntry ze = en.nextElement();
                String name = ze.getName();
                if (name.startsWith("__MACOSX/")) {
                    continue;
                }
                File target = new File(dest, name);
                String tp = target.getCanonicalPath();
                if (!tp.equals(destPath) && !tp.startsWith(guard)) {
                    continue;
                }
                if (ze.isDirectory()) {
                    target.mkdirs();
                    continue;
                }
                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                job.name = target.getName();
                InputStream in = zf.getInputStream(ze);
                OutputStream out = null;
                boolean ok = false;
                try {
                    out = new FileOutputStream(target);
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (job.cancel) {
                            throw new IOException("Cancelled");
                        }
                        out.write(buf, 0, n);
                        job.done += n;
                    }
                    ok = true;
                } finally {
                    try {
                        in.close();
                    } catch (IOException ignored) {
                        // ignore
                    }
                    if (out != null) {
                        try {
                            out.close();
                        } catch (IOException ignored) {
                            ok = false;
                        }
                    }
                    if (!ok) {
                        target.delete();
                    }
                }
                if (ze.getTime() > 0) {
                    target.setLastModified(ze.getTime());
                }
                count++;
            }
        } finally {
            try {
                zf.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
        return count;
    }

    static String md5(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        InputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder();
        for (byte x : d) {
            sb.append(String.format("%02x", x & 0xff));
        }
        return sb.toString();
    }
}
