package com.lumen.launcher;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tiny dependency-free HTTP server for Lumen Files Wi-Fi transfer. Serves a download list, supports Range
 * requests for big files, and accepts multipart uploads that are streamed straight to disk.
 */
final class FileHttpServer {

    interface Listener {
        /** Called on a worker thread. received is the saved file for uploads, otherwise null. */
        void onEvent(String line, File received);
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private final int wantPort;
    private final String pin;
    private final List<File> shared;
    private final File uploadDir;
    private final boolean allowUpload;
    private final Listener listener;
    private final String token;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private volatile ServerSocket server;
    private volatile boolean running;
    private int port;

    FileHttpServer(int port, String pin, List<File> shared, File uploadDir, boolean allowUpload, Listener l) {
        this.wantPort = port;
        this.pin = (pin == null || pin.length() == 0) ? null : pin;
        this.shared = shared;
        this.uploadDir = uploadDir;
        this.allowUpload = allowUpload;
        this.listener = l;
        String t = "";
        if (this.pin != null) {
            try {
                t = md5Hex("lumen:" + this.pin);
            } catch (Exception ignored) {
                t = "x" + this.pin.hashCode();
            }
        }
        this.token = t;
    }

    int start() throws IOException {
        IOException lastError = null;
        ServerSocket bound = null;
        int chosen = wantPort;
        for (int i = 0; i < 20 && bound == null; i++) {
            chosen = wantPort + i;
            if (chosen > 65535) {
                break;
            }
            try {
                ServerSocket s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(chosen));
                bound = s;
            } catch (IOException e) {
                lastError = e;
            }
        }
        if (bound == null) {
            throw lastError != null ? lastError : new IOException("No free port");
        }
        server = bound;
        port = chosen;
        running = true;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                acceptLoop();
            }
        }, "lumen-http");
        t.setDaemon(true);
        t.start();
        return port;
    }

    int port() {
        return port;
    }

    void stop() {
        running = false;
        ServerSocket s = server;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
        pool.shutdownNow();
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket sock = server.accept();
                pool.execute(new Runnable() {
                    @Override public void run() {
                        handle(sock);
                    }
                });
            } catch (IOException e) {
                if (!running) {
                    break;
                }
            } catch (RuntimeException re) {
                if (!running) {
                    break;
                }
            }
        }
    }

    private void event(String line, File received) {
        try {
            listener.onEvent(line, received);
        } catch (Throwable ignored) {
            // ignore
        }
    }

    // ---------------------------------------------------------------- request handling

    private void handle(Socket sock) {
        try {
            sock.setSoTimeout(60000);
            InputStream in = new BufferedInputStream(sock.getInputStream(), 16384);
            OutputStream out = new BufferedOutputStream(sock.getOutputStream(), 32768);
            String line = readLine(in);
            if (line == null || line.length() == 0) {
                return;
            }
            String[] rl = line.split(" ");
            if (rl.length < 2) {
                sendText(out, 400, "Bad Request", "Bad request", false);
                return;
            }
            HashMap<String, String> hdr = new HashMap<String, String>();
            String hl;
            int guard = 0;
            while ((hl = readLine(in)) != null && hl.length() > 0 && guard++ < 100) {
                int colon = hl.indexOf(':');
                if (colon > 0) {
                    hdr.put(hl.substring(0, colon).trim().toLowerCase(Locale.US), hl.substring(colon + 1).trim());
                }
            }
            route(rl[0].toUpperCase(Locale.US), rl[1], hdr, in, out, sock);
            out.flush();
        } catch (Throwable ignored) {
            // client went away or timed out
        } finally {
            try {
                sock.close();
            } catch (IOException ignored2) {
                // ignore
            }
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(128);
        int c;
        int n = 0;
        while ((c = in.read()) >= 0) {
            if (c == '\n') {
                break;
            }
            if (c != '\r') {
                bo.write(c);
            }
            if (++n > 16384) {
                throw new IOException("Line too long");
            }
        }
        if (c < 0 && n == 0) {
            return null;
        }
        return new String(bo.toByteArray(), UTF8);
    }

    private void route(String method, String target, HashMap<String, String> hdr, InputStream in, OutputStream out,
                       Socket sock) throws IOException {
        boolean head = method.equals("HEAD");
        String path = target;
        int q = target.indexOf('?');
        if (q >= 0) {
            path = target.substring(0, q);
        }
        try {
            path = URLDecoder.decode(path, "UTF-8");
        } catch (Exception ignored) {
            // keep raw
        }
        String ip = sock.getInetAddress() == null ? "?" : sock.getInetAddress().getHostAddress();

        if (path.equals("/login")) {
            if (method.equals("POST")) {
                int len = parseInt(hdr.get("content-length"), 0);
                if (len > 2048) {
                    sendText(out, 413, "Payload Too Large", "Too large", false);
                    return;
                }
                byte[] body = new byte[len];
                int got = 0;
                while (got < len) {
                    int r = in.read(body, got, len - got);
                    if (r < 0) {
                        break;
                    }
                    got += r;
                }
                String form = new String(body, 0, got, UTF8);
                String sent = "";
                for (String kv : form.split("&")) {
                    if (kv.startsWith("pin=")) {
                        try {
                            sent = URLDecoder.decode(kv.substring(4), "UTF-8");
                        } catch (Exception ignored) {
                            sent = "";
                        }
                    }
                }
                if (pin != null && pin.equals(sent)) {
                    sendBytes(out, 303, "See Other", "text/plain", new byte[0], false,
                            "Location: /\r\nSet-Cookie: lpin=" + token + "; Path=/; HttpOnly\r\n");
                    event("Device " + ip + " signed in", null);
                } else {
                    try {
                        Thread.sleep(800);
                    } catch (InterruptedException ie) {
                        // ignore
                    }
                    sendHtml(out, 200, "OK", loginPage(true), false);
                    event("Wrong PIN from " + ip, null);
                }
                return;
            }
            sendHtml(out, 200, "OK", loginPage(false), head);
            return;
        }
        if (pin != null && !cookieOk(hdr.get("cookie"))) {
            sendHtml(out, 200, "OK", loginPage(false), head);
            return;
        }
        if ((method.equals("GET") || head) && (path.equals("/") || path.equals("/index.html"))) {
            sendHtml(out, 200, "OK", indexPage(), head);
            return;
        }
        if ((method.equals("GET") || head) && path.startsWith("/d/")) {
            download(path, hdr, out, head, ip);
            return;
        }
        if (method.equals("POST") && path.equals("/upload")) {
            upload(hdr, in, out, ip);
            return;
        }
        sendText(out, 404, "Not Found", "Not found", head);
    }

    private boolean cookieOk(String cookie) {
        if (cookie == null) {
            return false;
        }
        for (String part : cookie.split(";")) {
            if (part.trim().equals("lpin=" + token)) {
                return true;
            }
        }
        return false;
    }

    private static int parseInt(String s, int def) {
        try {
            return s == null ? def : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    // ---------------------------------------------------------------- download

    private void download(String path, HashMap<String, String> hdr, OutputStream out, boolean head, String ip)
            throws IOException {
        String rest = path.substring(3);
        int slash = rest.indexOf('/');
        int idx = parseInt(slash < 0 ? rest : rest.substring(0, slash), -1);
        File f = null;
        synchronized (shared) {
            if (idx >= 0 && idx < shared.size()) {
                f = shared.get(idx);
            }
        }
        if (f == null || !f.isFile()) {
            sendText(out, 404, "Not Found", "File not found", head);
            return;
        }
        long len = f.length();
        long start = 0;
        long end = len - 1;
        boolean partial = false;
        String range = hdr.get("range");
        if (range != null && range.startsWith("bytes=") && len > 0) {
            String spec = range.substring(6).split(",")[0].trim();
            int dash = spec.indexOf('-');
            try {
                if (dash == 0) {
                    long tail = Long.parseLong(spec.substring(1));
                    start = Math.max(0, len - tail);
                    partial = true;
                } else if (dash > 0) {
                    start = Long.parseLong(spec.substring(0, dash));
                    if (dash < spec.length() - 1) {
                        end = Math.min(end, Long.parseLong(spec.substring(dash + 1)));
                    }
                    partial = true;
                }
            } catch (NumberFormatException nfe) {
                partial = false;
                start = 0;
                end = len - 1;
            }
            if (partial && (start > end || start >= len)) {
                sendBytes(out, 416, "Range Not Satisfiable", "text/plain", new byte[0], head,
                        "Content-Range: bytes */" + len + "\r\n");
                return;
            }
        }
        long count = len == 0 ? 0 : end - start + 1;
        String name = f.getName();
        StringBuilder sb = new StringBuilder();
        sb.append(partial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
        sb.append("Content-Type: ").append(FileTypes.mime(name)).append("\r\n");
        sb.append("Content-Length: ").append(count).append("\r\n");
        sb.append("Accept-Ranges: bytes\r\n");
        if (partial) {
            sb.append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(len).append("\r\n");
        }
        sb.append("Content-Disposition: attachment; filename=\"").append(asciiName(name)).append("\"; filename*=UTF-8''")
                .append(pct(name)).append("\r\n");
        sb.append("Connection: close\r\n\r\n");
        out.write(sb.toString().getBytes(UTF8));
        if (head || count == 0) {
            return;
        }
        InputStream fin = new FileInputStream(f);
        try {
            long skipped = 0;
            while (skipped < start) {
                long s = fin.skip(start - skipped);
                if (s <= 0) {
                    break;
                }
                skipped += s;
            }
            byte[] buf = new byte[65536];
            long left = count;
            while (left > 0) {
                int n = fin.read(buf, 0, (int) Math.min(buf.length, left));
                if (n <= 0) {
                    break;
                }
                out.write(buf, 0, n);
                left -= n;
            }
            out.flush();
            if (left == 0 && start == 0) {
                event("Sent " + name + " (" + FileTypes.human(len) + ") to " + ip, null);
            }
        } finally {
            try {
                fin.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    // ---------------------------------------------------------------- upload

    private void upload(HashMap<String, String> hdr, InputStream in, OutputStream out, String ip) throws IOException {
        if (!allowUpload) {
            sendText(out, 403, "Forbidden", "Uploads are turned off on this phone", false);
            return;
        }
        String ct = hdr.get("content-type");
        String boundary = null;
        if (ct != null) {
            int b = ct.toLowerCase(Locale.US).indexOf("boundary=");
            if (b >= 0) {
                boundary = ct.substring(b + 9).trim();
                int semi = boundary.indexOf(';');
                if (semi >= 0) {
                    boundary = boundary.substring(0, semi).trim();
                }
                if (boundary.startsWith("\"") && boundary.endsWith("\"") && boundary.length() >= 2) {
                    boundary = boundary.substring(1, boundary.length() - 1);
                }
            }
        }
        String cl = hdr.get("content-length");
        if (boundary == null || boundary.length() == 0 || cl == null) {
            sendText(out, 400, "Bad Request", "Upload needs a multipart form with a length", false);
            return;
        }
        long total;
        try {
            total = Long.parseLong(cl.trim());
        } catch (NumberFormatException nfe) {
            sendText(out, 400, "Bad Request", "Bad length", false);
            return;
        }
        if ("100-continue".equalsIgnoreCase(hdr.get("expect"))) {
            out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(UTF8));
            out.flush();
        }
        if (!uploadDir.exists() && !uploadDir.mkdirs()) {
            sendText(out, 500, "Server Error", "Cannot create the receive folder on the phone", false);
            return;
        }
        Multipart mp = new Multipart(in, total, boundary);
        int saved = 0;
        int failed = 0;
        OutputStream sink = new OutputStream() {
            @Override public void write(int b) { }
            @Override public void write(byte[] b, int o, int l) { }
        };
        while (mp.nextPart()) {
            if (mp.filename == null || mp.filename.length() == 0) {
                mp.copyPartTo(sink);
                continue;
            }
            File dest = FileOps.uniqueFile(uploadDir, sanitize(mp.filename));
            File tmp = new File(uploadDir, dest.getName() + ".lumenpart");
            boolean ok = false;
            FileOutputStream fo = null;
            try {
                fo = new FileOutputStream(tmp);
                ok = mp.copyPartTo(fo);
            } catch (IOException ioe) {
                ok = false;
            } finally {
                if (fo != null) {
                    try {
                        fo.close();
                    } catch (IOException ignored) {
                        ok = false;
                    }
                }
            }
            if (ok && tmp.renameTo(dest)) {
                saved++;
                event("Received " + dest.getName() + " (" + FileTypes.human(dest.length()) + ") from " + ip, dest);
            } else {
                tmp.delete();
                failed++;
                event("Upload from " + ip + " failed or was cut off", null);
            }
        }
        String msg = saved + " file" + (saved == 1 ? "" : "s") + " saved to the phone"
                + (failed > 0 ? ", " + failed + " failed" : "");
        sendHtml(out, failed > 0 && saved == 0 ? 500 : 200, failed > 0 && saved == 0 ? "Server Error" : "OK",
                shell("<h2>" + esc(msg) + "</h2><p><a href=\"/\">Back</a></p>"), false);
    }

    private static String sanitize(String raw) {
        String n = raw;
        int s1 = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (s1 >= 0) {
            n = n.substring(s1 + 1);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            char ch = n.charAt(i);
            if (ch < 32 || ch == ':' || ch == '*' || ch == '?' || ch == '"' || ch == '<' || ch == '>' || ch == '|') {
                sb.append('_');
            } else {
                sb.append(ch);
            }
        }
        String r = sb.toString().trim();
        while (r.startsWith(".")) {
            r = r.substring(1);
        }
        if (r.length() > 150) {
            String ex = FileTypes.ext(r);
            r = r.substring(0, 120) + (ex.length() > 0 && ex.length() < 10 ? "." + ex : "");
        }
        return r.length() == 0 ? "file" : r;
    }

    /** Streaming multipart/form-data reader. Never holds more than one small buffer in memory. */
    static final class Multipart {
        private final InputStream in;
        private long remaining;
        private final byte[] delim;
        private final byte[] buf = new byte[65536];
        private int pos;
        private int lim;
        String filename;

        Multipart(InputStream in, long contentLength, String boundary) {
            this.in = in;
            this.remaining = contentLength;
            this.delim = ("\r\n--" + boundary).getBytes(Charset.forName("ISO-8859-1"));
            // pretend the body starts after a CRLF so the very first delimiter matches too
            buf[0] = '\r';
            buf[1] = '\n';
            pos = 0;
            lim = 2;
        }

        private boolean fill() throws IOException {
            if (pos > 0) {
                System.arraycopy(buf, pos, buf, 0, lim - pos);
                lim -= pos;
                pos = 0;
            }
            if (lim >= buf.length || remaining <= 0) {
                return false;
            }
            int n = in.read(buf, lim, (int) Math.min(buf.length - lim, remaining));
            if (n < 0) {
                remaining = 0;
                return false;
            }
            lim += n;
            remaining -= n;
            return true;
        }

        private int indexOf(byte[] pat, int from) {
            int last = lim - pat.length;
            for (int i = from; i <= last; i++) {
                if (buf[i] == pat[0]) {
                    int j = 1;
                    while (j < pat.length && buf[i + j] == pat[j]) {
                        j++;
                    }
                    if (j == pat.length) {
                        return i;
                    }
                }
            }
            return -1;
        }

        /** Moves to the next part and parses its headers. False at the closing boundary or on a broken body. */
        boolean nextPart() throws IOException {
            filename = null;
            while (true) {
                int idx = indexOf(delim, pos);
                if (idx >= 0) {
                    pos = idx + delim.length;
                    break;
                }
                pos = Math.max(pos, lim - delim.length + 1);
                if (!fill()) {
                    return false;
                }
            }
            while (lim - pos < 2) {
                if (!fill()) {
                    return false;
                }
            }
            if (buf[pos] == '-' && buf[pos + 1] == '-') {
                return false;
            }
            pos += 2;
            byte[] endHdr = new byte[]{'\r', '\n', '\r', '\n'};
            int hend;
            while (true) {
                hend = indexOf(endHdr, pos);
                if (hend >= 0) {
                    break;
                }
                if (lim - pos > 16384 || !fill()) {
                    return false;
                }
            }
            String hdrs = new String(buf, pos, hend - pos, UTF8);
            pos = hend + 4;
            int fi = hdrs.indexOf("filename=\"");
            if (fi >= 0) {
                int from = fi + 10;
                int to = hdrs.indexOf('"', from);
                filename = to > from ? hdrs.substring(from, to) : "";
            } else {
                filename = "";
            }
            return true;
        }

        /** Copies the body of the current part to out. False if the stream ended before the closing delimiter. */
        boolean copyPartTo(OutputStream out) throws IOException {
            while (true) {
                int idx = indexOf(delim, pos);
                if (idx >= 0) {
                    out.write(buf, pos, idx - pos);
                    pos = idx;
                    return true;
                }
                int safe = lim - pos - (delim.length - 1);
                if (safe > 0) {
                    out.write(buf, pos, safe);
                    pos += safe;
                }
                if (!fill()) {
                    return false;
                }
            }
        }
    }

    // ---------------------------------------------------------------- responses

    private void sendText(OutputStream out, int code, String text, String body, boolean head) throws IOException {
        sendBytes(out, code, text, "text/plain; charset=utf-8", body.getBytes(UTF8), head, "");
    }

    private void sendHtml(OutputStream out, int code, String text, String html, boolean head) throws IOException {
        sendBytes(out, code, text, "text/html; charset=utf-8", html.getBytes(UTF8), head, "");
    }

    private void sendBytes(OutputStream out, int code, String text, String type, byte[] body, boolean head,
                           String extra) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(code).append(' ').append(text).append("\r\n");
        sb.append("Content-Type: ").append(type).append("\r\n");
        sb.append("Content-Length: ").append(body.length).append("\r\n");
        sb.append("Cache-Control: no-store\r\n");
        sb.append(extra);
        sb.append("Connection: close\r\n\r\n");
        out.write(sb.toString().getBytes(UTF8));
        if (!head) {
            out.write(body);
        }
    }

    private static String md5Hex(String s) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
        byte[] d = md.digest(s.getBytes(UTF8));
        StringBuilder sb = new StringBuilder();
        for (byte x : d) {
            sb.append(String.format("%02x", x & 0xff));
        }
        return sb.toString();
    }

    private static String pct(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return "file";
        }
    }

    private static String asciiName(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            sb.append(ch >= 32 && ch < 127 && ch != '"' && ch != '\\' ? ch : '_');
        }
        return sb.toString();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    // ---------------------------------------------------------------- pages

    private static String shell(String bodyHtml) {
        return "<!doctype html><html><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>Lumen Files</title><style>"
                + ":root{color-scheme:light dark;--bg:#f2f2f7;--card:#fff;--fg:#000;--sub:#6c6c70;--blue:#007aff;--line:#d8d8dc}"
                + "@media(prefers-color-scheme:dark){:root{--bg:#000;--card:#1c1c1e;--fg:#fff;--sub:#98989d;--blue:#0a84ff;--line:#38383a}}"
                + "body{margin:0;background:var(--bg);color:var(--fg);font:16px -apple-system,Roboto,Helvetica,Arial,sans-serif}"
                + ".w{max-width:640px;margin:0 auto;padding:20px 16px 60px}"
                + "h1{font-size:30px;margin:8px 0 2px}h2{font-size:18px}.s{color:var(--sub);font-size:13px;margin:0 0 18px}"
                + ".c{background:var(--card);border-radius:14px;overflow:hidden;margin:0 0 20px}"
                + ".r{display:flex;align-items:center;padding:12px 16px;border-top:1px solid var(--line);text-decoration:none;color:var(--fg)}"
                + ".r:first-child{border-top:0}.r b{flex:1;font-weight:500;word-break:break-all;padding-right:10px}"
                + ".r i{font-style:normal;color:var(--sub);font-size:13px;white-space:nowrap}"
                + ".h{font-size:13px;color:var(--sub);margin:0 0 7px 16px}"
                + "button,.btn{background:var(--blue);color:#fff;border:0;border-radius:12px;padding:13px 20px;font-size:16px;font-weight:600}"
                + "input[type=file]{width:100%;margin:0 0 14px;color:var(--fg)}input[type=password],input[type=tel]{font-size:22px;padding:12px;border-radius:12px;border:1px solid var(--line);width:100%;box-sizing:border-box;margin:0 0 14px;background:var(--card);color:var(--fg)}"
                + "progress{width:100%;height:10px;margin-top:12px}a{color:var(--blue)}"
                + "</style></head><body><div class=\"w\">" + bodyHtml + "</div></body></html>";
    }

    private String loginPage(boolean wrong) {
        return shell("<h1>Lumen Files</h1><p class=\"s\">This phone is protected with a PIN.</p>"
                + (wrong ? "<p style=\"color:#ff453a\">Wrong PIN, try again.</p>" : "")
                + "<form method=\"post\" action=\"/login\"><input type=\"tel\" name=\"pin\" placeholder=\"PIN\" autofocus>"
                + "<button type=\"submit\">Unlock</button></form>");
    }

    private String indexPage() {
        StringBuilder sb = new StringBuilder();
        sb.append("<h1>Lumen Files</h1><p class=\"s\">Wi-Fi transfer. Both phones must be on the same network.</p>");
        sb.append("<p class=\"h\">Files to download</p><div class=\"c\">");
        synchronized (shared) {
            if (shared.isEmpty()) {
                sb.append("<div class=\"r\"><b>Nothing shared from this phone yet</b></div>");
            }
            for (int i = 0; i < shared.size(); i++) {
                File f = shared.get(i);
                if (!f.isFile()) {
                    continue;
                }
                sb.append("<a class=\"r\" href=\"/d/").append(i).append('/').append(pct(f.getName())).append("\"><b>")
                        .append(esc(f.getName())).append("</b><i>").append(FileTypes.human(f.length())).append("</i></a>");
            }
        }
        sb.append("</div>");
        if (allowUpload) {
            sb.append("<p class=\"h\">Send files to this phone</p><div class=\"c\" style=\"padding:16px\">"
                    + "<form id=\"f\" method=\"post\" action=\"/upload\" enctype=\"multipart/form-data\">"
                    + "<input type=\"file\" name=\"f\" multiple>"
                    + "<button type=\"submit\">Upload</button>"
                    + "<progress id=\"p\" value=\"0\" max=\"100\" style=\"display:none\"></progress>"
                    + "<p id=\"m\" class=\"s\" style=\"margin:10px 0 0\"></p></form></div>"
                    + "<script>(function(){var f=document.getElementById('f');"
                    + "f.addEventListener('submit',function(e){var fl=f.querySelector('input').files;"
                    + "if(!window.FormData||!window.XMLHttpRequest||!fl.length){return;}e.preventDefault();"
                    + "var d=new FormData();for(var i=0;i<fl.length;i++){d.append('f',fl[i],fl[i].name);}"
                    + "var x=new XMLHttpRequest(),p=document.getElementById('p'),m=document.getElementById('m');"
                    + "p.style.display='block';x.open('POST','/upload');"
                    + "x.upload.onprogress=function(v){if(v.lengthComputable){p.value=v.loaded*100/v.total;m.textContent=Math.round(v.loaded*100/v.total)+'%';}};"
                    + "x.onload=function(){m.textContent=x.status==200?'Done. Sent to the phone.':'Upload failed ('+x.status+')';p.value=100;};"
                    + "x.onerror=function(){m.textContent='Connection lost';};x.send(d);});})();</script>");
        } else {
            sb.append("<p class=\"s\">Uploading to this phone is turned off.</p>");
        }
        return shell(sb.toString());
    }
}
