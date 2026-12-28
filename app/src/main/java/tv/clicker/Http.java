package tv.clicker;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** A small keep-alive HTTP server for the home network only. */
final class Http {
    static final int MAX_BODY = 8192, MAX_LINE = 4096, MAX_HEADERS = 64;

    static final class Request {
        String method, path;
        final Map<String, String> headers = new HashMap<>();
        String body = "";
    }

    static final class Response {
        final int status; final String type; final byte[] body; String cookie;
        Response(int status, String type, byte[] body) { this.status = status; this.type = type; this.body = body; }
        static Response json(int status, String s) { return new Response(status, "application/json", s.getBytes(StandardCharsets.UTF_8)); }
    }

    /** The token in the clicker cookie, or null. */
    static String cookieToken(String header) {
        if (header != null) for (String p : header.split(";")) if (p.trim().startsWith("clicker=")) return p.trim().substring(8);
        return null;
    }

    interface Handler { Response handle(Request r) throws Exception; }

    private final Handler handler;
    private final ThreadPoolExecutor pool = new ThreadPoolExecutor(0, 24, 30, TimeUnit.SECONDS, new SynchronousQueue<>());
    private volatile ServerSocket server;

    Http(Handler handler) { this.handler = handler; }

    void start(int port) throws IOException {
        ServerSocket s = new ServerSocket();
        s.setReuseAddress(true);
        s.bind(new InetSocketAddress(port));
        server = s;
        new Thread(() -> {
            while (!s.isClosed()) {
                Socket c = null;
                try {
                    c = s.accept();
                    if (!isLocal(c.getInetAddress())) { c.close(); continue; }
                    final Socket client = c;
                    pool.execute(() -> serve(client));
                } catch (RejectedExecutionException busy) {
                    close(c);
                } catch (IOException e) {
                    close(c);
                    if (!s.isClosed()) try { Thread.sleep(200); } catch (InterruptedException i) { return; }
                }
            }
        }, "clicker-accept").start();
    }

    void stop() {
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        pool.shutdownNow();
    }

    /** The TV has public IPv6 addresses, so anything that isn't a private IPv4 peer is refused. */
    static boolean isLocal(InetAddress a) {
        return a.isLoopbackAddress() || (a instanceof Inet4Address && (a.isSiteLocalAddress() || a.isLinkLocalAddress()));
    }

    private void serve(Socket c) {
        try (Socket s = c) {
            s.setTcpNoDelay(true);
            s.setSoTimeout(30_000);
            InputStream in = new java.io.BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            while (true) {
                Request r;
                try { r = read(in); }
                catch (IllegalArgumentException bad) { write(out, Response.json(400, "{\"error\":\"bad request\"}"), true); return; }
                if (r == null) return;
                Response res;
                try { res = handler.handle(r); }
                catch (Exception e) { res = Response.json(500, "{\"error\":\"failed\"}"); }
                boolean close = "close".equalsIgnoreCase(r.headers.get("connection"));
                write(out, res, close);
                if (close) return;
            }
        } catch (IOException ignored) { }
    }

    static Request read(InputStream in) throws IOException {
        String line = line(in);
        if (line == null) return null;
        String[] p = line.split(" ");
        if (p.length != 3 || !p[2].startsWith("HTTP/1.")) throw new IllegalArgumentException();
        Request r = new Request();
        r.method = p[0];
        r.path = p[1];
        for (int n = 0; ; n++) {
            line = line(in);
            if (line == null || n > MAX_HEADERS) throw new IllegalArgumentException();
            if (line.isEmpty()) break;
            int c = line.indexOf(':');
            if (c < 1) throw new IllegalArgumentException();
            r.headers.put(line.substring(0, c).toLowerCase(Locale.ROOT), line.substring(c + 1).trim());
        }
        if (r.headers.containsKey("transfer-encoding")) throw new IllegalArgumentException();
        String len = r.headers.get("content-length");
        if (len != null) {
            int n = Integer.parseInt(len); // NumberFormatException is an IllegalArgumentException
            if (n < 0 || n > MAX_BODY) throw new IllegalArgumentException();
            byte[] b = new byte[n];
            for (int at = 0; at < n; ) {
                int got = in.read(b, at, n - at);
                if (got < 0) throw new IllegalArgumentException();
                at += got;
            }
            r.body = new String(b, StandardCharsets.UTF_8);
        }
        return r;
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') {
                String s = new String(b.toByteArray(), StandardCharsets.UTF_8);
                return s.endsWith("\r") ? s.substring(0, s.length() - 1) : s;
            }
            if (b.size() >= MAX_LINE) throw new IllegalArgumentException();
            b.write(c);
        }
        if (b.size() > 0) throw new IllegalArgumentException();
        return null;
    }

    private static void write(OutputStream out, Response r, boolean close) throws IOException {
        String h = "HTTP/1.1 " + r.status + " X\r\nContent-Type: " + r.type + "\r\nContent-Length: " + r.body.length
                + "\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY"
                + "\r\nContent-Security-Policy: default-src 'self'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src 'self' blob:"
                + (r.cookie == null ? "" : "\r\nSet-Cookie: " + r.cookie)
                + "\r\nConnection: " + (close ? "close" : "keep-alive") + "\r\n\r\n";
        byte[] head = h.getBytes(StandardCharsets.US_ASCII), all = java.util.Arrays.copyOf(head, head.length + r.body.length);
        System.arraycopy(r.body, 0, all, head.length, r.body.length);
        out.write(all);
        out.flush();
    }

    private static void close(Socket c) { try { if (c != null) c.close(); } catch (IOException ignored) { } }
}
