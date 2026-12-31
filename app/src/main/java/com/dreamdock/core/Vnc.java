package com.dreamdock.core;

import android.opengl.GLES20;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** Screen of another computer over VNC (RFB 3.3 to 3.8). Encodings: raw, copy, hextile and ZRLE. */
public final class Vnc implements Content {
    private static final float[] FLIP = {1,0,0,0, 0,-1,0,0, 0,0,1,0, 0,1,0,1};
    private static final int MAX_SIDE = 8192;

    private interface Send { void to(DataOutputStream out) throws IOException; }

    private final String name, host, password;
    private final int port;
    private final LinkedBlockingQueue<Send> outbox = new LinkedBlockingQueue<>();
    private volatile Socket socket;
    private volatile boolean closed;
    private volatile String message;

    // Pixels, guarded by lock. Four bytes each: red, green, blue, unused.
    private final Object lock = new Object();
    private byte[] pixels = new byte[4];
    private int width = 16, height = 9;
    private int x0, y0, x1, y1;                 // part changed since the last upload
    private volatile boolean live;

    // GL thread
    private int texture, texW, texH;
    private ByteBuffer upload;

    private int buttons, lastX = -1, lastY = -1;
    private float wheelX, wheelY;

    public Vnc(String name, String address, String password) {
        this.name = name;
        this.password = password == null ? "" : password;
        String h = address.trim();
        int p = 5900, colon = h.lastIndexOf(':');
        if (colon > 0 && h.indexOf(':') == colon) {
            try { p = Integer.parseInt(h.substring(colon + 1).trim()); h = h.substring(0, colon); } catch (NumberFormatException ignored) { }
            if (p < 100) p += 5900;             // "host:1" means display 1
        }
        host = h; port = p;
        message = "Connecting to " + name + "…";
        Thread t = new Thread("vnc") { @Override public void run() { session(); } };
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------ connection

    private void session() {
        boolean again = false;
        while (!closed) {
            try {
                Socket s = new Socket();
                socket = s;
                s.setTcpNoDelay(true);
                s.connect(new InetSocketAddress(host, port), 8000);
                s.setSoTimeout(15000);
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 1 << 16));
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream(), 4096));
                hello(in, out);
                s.setSoTimeout(0);
                outbox.clear();
                Thread w = writer(out);
                w.start();
                try { read(in); } finally { w.interrupt(); }
            } catch (Refused e) {
                message = e.getMessage();
                live = false;
                break;                          // trying again with the same password cannot help
            } catch (IOException | RuntimeException e) {
                if (closed) break;
                message = again && live ? "Lost " + name + ". Reconnecting…" : reason(e);
            } finally {
                Socket s = socket;
                if (s != null) try { s.close(); } catch (IOException ignored) { }
            }
            again = true;
            live = false;
            try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
        }
    }

    private String reason(Exception e) {
        if (e instanceof UnknownHostException) return "Can't find " + host + ". Check the address.";
        if (e instanceof ConnectException) return name + " isn't sharing its screen. Turn on screen sharing (VNC) there.";
        if (e instanceof SocketTimeoutException || e instanceof NoRouteToHostException) return "Can't reach " + name + ". Is it awake and on the same Wi-Fi?";
        return "Lost " + name + ". Reconnecting…";
    }

    private static final class Refused extends IOException { Refused(String s) { super(s); } }

    private void hello(DataInputStream in, DataOutputStream out) throws IOException {
        byte[] v = new byte[12];
        in.readFully(v);
        String version = new String(v, "US-ASCII");
        if (!version.startsWith("RFB ")) throw new Refused(host + " answered, but it isn't screen sharing.");
        int minor = version.startsWith("RFB 003.003") ? 3 : version.startsWith("RFB 003.007") ? 7 : 8;
        out.write(("RFB 003.00" + minor + "\n").getBytes("US-ASCII"));
        out.flush();
        int kind;
        if (minor == 3) {
            kind = in.readInt();
            if (kind == 0) throw new Refused(text(in));
        } else {
            int n = in.readUnsignedByte();
            if (n == 0) throw new Refused(text(in));
            kind = 0;
            for (int i = 0; i < n; i++) {
                int k = in.readUnsignedByte();
                if (k == 2 && !password.isEmpty() || k == 1 && kind != 2 || k == 2 && kind == 0) kind = k;
            }
            if (kind == 0) throw new Refused("This computer needs a sign-in DreamDock doesn't support. Set a VNC password there.");
            out.writeByte(kind);
            out.flush();
        }
        if (kind == 2) {
            if (password.isEmpty()) throw new Refused("Add this computer's VNC password on your phone.");
            byte[] challenge = new byte[16];
            in.readFully(challenge);
            out.write(answer(challenge, password));
            out.flush();
        }
        if (kind == 2 || minor == 8) {
            if (in.readInt() != 0) throw new Refused(kind == 2 ? "That VNC password isn't right." : "The computer refused the connection.");
        }
        out.writeByte(1);                       // share with other viewers
        out.flush();
        int w = in.readUnsignedShort(), h = in.readUnsignedShort();
        in.readFully(new byte[16]);
        text(in);
        size(w, h);

        out.write(new byte[]{0, 0, 0, 0,  32, 24, 0, 1, 0, (byte) 255, 0, (byte) 255, 0, (byte) 255, 0, 8, 16, 0, 0, 0});
        int[] encodings = {1, 16, 5, 0, -223};
        out.writeByte(2); out.writeByte(0); out.writeShort(encodings.length);
        for (int e : encodings) out.writeInt(e);
        ask(out, false);
        out.flush();
    }

    /** VNC mirrors the bits of each password byte before using it as a DES key. */
    static byte[] answer(byte[] challenge, String password) throws IOException {
        byte[] key = new byte[8], p = password.getBytes("ISO-8859-1");
        for (int i = 0; i < 8 && i < p.length; i++) key[i] = (byte) (Integer.reverse(p[i] & 0xff) >>> 24);
        try {
            Cipher c = Cipher.getInstance("DES/ECB/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "DES"));
            return c.doFinal(challenge);
        } catch (java.security.GeneralSecurityException e) { throw new IOException(e); }
    }

    private static String text(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 1 << 20) throw new IOException("bad length");
        byte[] b = new byte[n];
        in.readFully(b);
        return new String(b, "UTF-8");
    }

    private void size(int w, int h) throws IOException {
        if (w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE) throw new IOException("bad size");
        synchronized (lock) {
            width = w; height = h;
            pixels = new byte[w*h*4];
            x0 = y0 = 0; x1 = w; y1 = h;
        }
    }

    private void ask(DataOutputStream out, boolean changes) throws IOException {
        int w, h;
        synchronized (lock) { w = width; h = height; }
        out.writeByte(3); out.writeByte(changes ? 1 : 0);
        out.writeShort(0); out.writeShort(0); out.writeShort(w); out.writeShort(h);
    }

    private Thread writer(final DataOutputStream out) {
        Thread t = new Thread("vnc-send") {
            @Override public void run() {
                try {
                    while (!closed) {
                        outbox.take().to(out);
                        for (Send s; (s = outbox.poll()) != null; ) s.to(out);
                        out.flush();
                    }
                } catch (InterruptedException | IOException e) { /* the reader notices and reconnects */ }
            }
        };
        t.setDaemon(true);
        return t;
    }

    // ------------------------------------------------------------ picture

    private Inflater inflater;
    private byte[] packed = new byte[0], data = new byte[64*64*4 + 1024];
    private int at, end;

    private void read(DataInputStream in) throws IOException {
        inflater = new Inflater();
        try {
            while (!closed) {
                int type = in.readUnsignedByte();
                if (type == 0) {
                    in.readByte();
                    int n = in.readUnsignedShort();
                    boolean resized = false;
                    for (int i = 0; i < n; i++) {
                        int x = in.readUnsignedShort(), y = in.readUnsignedShort(), w = in.readUnsignedShort(), h = in.readUnsignedShort(), e = in.readInt();
                        if (e == -223) { size(w, h); resized = true; continue; }
                        if (x + w > width || y + h > height) throw new IOException("rectangle outside screen");
                        if (e == 0) raw(in, x, y, w, h);
                        else if (e == 1) copy(in.readUnsignedShort(), in.readUnsignedShort(), x, y, w, h);
                        else if (e == 5) hextile(in, x, y, w, h);
                        else if (e == 16) zrle(in, x, y, w, h);
                        else throw new IOException("unexpected encoding " + e);
                        changed(x, y, w, h);
                    }
                    if (n > 0) { live = true; message = null; }
                    final boolean whole = resized;
                    outbox.add(new Send() { @Override public void to(DataOutputStream o) throws IOException { ask(o, !whole); } });
                } else if (type == 1) {
                    in.readByte(); in.readUnsignedShort();
                    skip(in, in.readUnsignedShort()*6);
                } else if (type == 3) {
                    in.readFully(new byte[3]);
                    skip(in, in.readInt());
                } else if (type != 2) throw new IOException("unexpected message " + type);
            }
        } finally { inflater.end(); }
    }

    private static void skip(DataInputStream in, int n) throws IOException {
        while (n > 0) { int k = in.skipBytes(n); if (k <= 0) { in.readByte(); k = 1; } n -= k; }
    }

    private void changed(int x, int y, int w, int h) {
        synchronized (lock) {
            if (x1 <= x0 || y1 <= y0) { x0 = x; y0 = y; x1 = x+w; y1 = y+h; }
            else { x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x+w); y1 = Math.max(y1, y+h); }
        }
    }

    private void raw(DataInputStream in, int x, int y, int w, int h) throws IOException {
        for (int j = 0; j < h; j++) in.readFully(pixels, ((y+j)*width + x)*4, w*4);
    }

    private void copy(int sx, int sy, int x, int y, int w, int h) throws IOException {
        if (sx + w > width || sy + h > height) throw new IOException("bad copy");
        for (int k = 0; k < h; k++) {
            int j = sy < y ? h-1-k : k;         // the areas may overlap
            System.arraycopy(pixels, ((sy+j)*width + sx)*4, pixels, ((y+j)*width + x)*4, w*4);
        }
    }

    private void fill(int x, int y, int w, int h, int rgb) {
        byte r = (byte) rgb, g = (byte) (rgb >> 8), b = (byte) (rgb >> 16);
        for (int j = 0; j < h; j++) for (int i = 0, o = ((y+j)*width + x)*4; i < w; i++, o += 4) { pixels[o] = r; pixels[o+1] = g; pixels[o+2] = b; }
    }

    private void hextile(DataInputStream in, int x, int y, int w, int h) throws IOException {
        int back = 0, fore = 0;
        for (int ty = 0; ty < h; ty += 16) for (int tx = 0; tx < w; tx += 16) {
            int tw = Math.min(16, w-tx), th = Math.min(16, h-ty), f = in.readUnsignedByte();
            if ((f & 1) != 0) { raw(in, x+tx, y+ty, tw, th); continue; }
            if ((f & 2) != 0) back = Integer.reverseBytes(in.readInt());
            if ((f & 4) != 0) fore = Integer.reverseBytes(in.readInt());
            fill(x+tx, y+ty, tw, th, back);
            if ((f & 8) == 0) continue;
            int n = in.readUnsignedByte();
            for (int i = 0; i < n; i++) {
                int c = (f & 16) != 0 ? Integer.reverseBytes(in.readInt()) : fore, p = in.readUnsignedByte(), s = in.readUnsignedByte();
                int px = p >> 4, py = p & 15, pw = (s >> 4) + 1, ph = (s & 15) + 1;
                if (px + pw > tw || py + ph > th) throw new IOException("bad tile");
                fill(x+tx+px, y+ty+py, pw, ph, c);
            }
        }
    }

    private int next() throws IOException {
        while (at == end) {
            try {
                end = inflater.inflate(data);
                at = 0;
                if (end == 0 && (inflater.needsInput() || inflater.finished())) throw new EOFException("short picture data");
            } catch (DataFormatException e) { throw new IOException(e); }
        }
        return data[at++] & 255;
    }
    private int colour() throws IOException { return next() | next() << 8 | next() << 16; }
    private int run() throws IOException { int n = 1, b; do { b = next(); n += b; } while (b == 255); return n; }

    private void zrle(DataInputStream in, int x, int y, int w, int h) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 64 << 20) throw new IOException("bad length");
        if (packed.length < n) packed = new byte[n];
        in.readFully(packed, 0, n);
        inflater.setInput(packed, 0, n);
        at = end = 0;
        int[] palette = new int[128];
        for (int ty = 0; ty < h; ty += 64) for (int tx = 0; tx < w; tx += 64) {
            int tw = Math.min(64, w-tx), th = Math.min(64, h-ty), mode = next(), count = mode & 127;
            boolean runs = mode > 127;
            for (int i = 0; i < count; i++) palette[i] = colour();
            if (mode == 1) { fill(x+tx, y+ty, tw, th, palette[0]); continue; }
            if (runs) {
                int total = tw*th;
                for (int i = 0; i < total; ) {
                    int c, len;
                    if (count == 0) { c = colour(); len = run(); }
                    else { int k = next(); c = palette[k & 127]; len = k > 127 ? run() : 1; }
                    if (i + len > total) throw new IOException("bad run");
                    for (; len > 0; len--, i++) put(x+tx+i%tw, y+ty+i/tw, c);
                }
            } else if (count == 0) {
                for (int j = 0; j < th; j++) for (int i = 0; i < tw; i++) put(x+tx+i, y+ty+j, colour());
            } else {
                int bits = count == 2 ? 1 : count <= 4 ? 2 : 4;
                for (int j = 0; j < th; j++) {
                    int have = 0, b = 0;
                    for (int i = 0; i < tw; i++) {
                        if (have == 0) { b = next(); have = 8; }
                        have -= bits;
                        put(x+tx+i, y+ty+j, palette[b >> have & (1 << bits) - 1]);
                    }
                }
            }
        }
    }

    private void put(int x, int y, int c) {
        int o = (y*width + x)*4;
        pixels[o] = (byte) c; pixels[o+1] = (byte) (c >> 8); pixels[o+2] = (byte) (c >> 16);
    }

    // ------------------------------------------------------------ Content

    @Override public void latch() {
        if (closed) return;
        if (texture == 0) texture = Panel.newTexture(false);
        synchronized (lock) {
            if (x1 <= x0 || y1 <= y0 || pixels.length < 8) return;
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
            boolean all = texW != width || texH != height;
            if (all) { x0 = y0 = 0; x1 = width; y1 = height; }
            // Whole rows keep this to one call; a frame uploads at most about two million pixels.
            int rows = y1 - y0, need = rows*width*4;
            if (upload == null || upload.capacity() < need) upload = ByteBuffer.allocateDirect(all ? need : Math.max(need, width*height*4));
            ((Buffer) upload).clear();
            upload.put(pixels, y0*width*4, need);
            ((Buffer) upload).position(0);
            if (all) { GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, upload); texW = width; texH = height; }
            else GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, y0, width, rows, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, upload);
            x0 = y0 = x1 = y1 = 0;
        }
    }

    @Override public int texture() { return texture; }
    @Override public boolean external() { return false; }
    @Override public float[] matrix() { return FLIP; }
    @Override public int width() { return width; }
    @Override public int height() { return height; }
    @Override public String title() { return name; }
    @Override public String message() { return message; }

    private void mouse(final int mask, float u, float v) {
        if (!live) return;
        final int x = (int) M.clamp(u*width, 0, width-1), y = (int) M.clamp(v*height, 0, height-1);
        if (mask == buttons && x == lastX && y == lastY) return;
        buttons = mask; lastX = x; lastY = y;
        outbox.add(new Send() { @Override public void to(DataOutputStream o) throws IOException { o.writeByte(5); o.writeByte(mask); o.writeShort(x); o.writeShort(y); } });
    }

    @Override public void pointer(int action, float u, float v) { mouse(action == DOWN ? buttons | 1 : action == UP ? buttons & ~1 : buttons, u, v); }
    @Override public void rightClick(float u, float v) { mouse(buttons | 4, u, v); mouse(buttons & ~4, u, v); }

    @Override public void scroll(float u, float v, float dx, float dy) {
        wheelY += dy*14; wheelX += dx*14;
        for (; Math.abs(wheelY) >= 1; wheelY -= Math.signum(wheelY)) tick(wheelY > 0 ? 16 : 8, u, v);
        for (; Math.abs(wheelX) >= 1; wheelX -= Math.signum(wheelX)) tick(wheelX > 0 ? 64 : 32, u, v);
    }
    private void tick(int bit, float u, float v) { mouse(buttons | bit, u, v); mouse(buttons & ~bit, u, v); }

    private void tap(final int sym) {
        if (!live) return;
        outbox.add(new Send() { @Override public void to(DataOutputStream o) throws IOException {
            for (int down = 1; down >= 0; down--) { o.writeByte(4); o.writeByte(down); o.writeShort(0); o.writeInt(sym); }
        } });
    }

    @Override public void text(String s) {
        for (int i = 0; i < s.length(); ) { int c = s.codePointAt(i); i += Character.charCount(c); tap(c < 256 ? c : 0x01000000 | c); }
    }

    /** The computer's own clipboard, through its usual shortcuts. */
    @Override public void edit(int what) {
        if (!live) return;
        final int sym = "xcva".charAt(what);
        outbox.add(new Send() { @Override public void to(DataOutputStream o) throws IOException {
            int[] keys = {0xffe3, sym, sym, 0xffe3}, down = {1, 1, 0, 0};
            for (int i = 0; i < 4; i++) { o.writeByte(4); o.writeByte(down[i]); o.writeShort(0); o.writeInt(keys[i]); }
        } });
    }

    @Override public void key(int k) {
        int[] sym = {0, 0xff08, 0xff0d, 0xff09, 0xff1b, 0xff51, 0xff53, 0xff52, 0xff54};
        if (k > 0 && k < sym.length) tap(sym[k]);
    }

    @Override public boolean back() { return true; }
    @Override public void resize(int w, int h) { }
    @Override public boolean takeKeyboardRequest() { return false; }

    void disconnect() {
        closed = true;
        final Socket s = socket;
        if (s != null) new Thread() { @Override public void run() { try { s.close(); } catch (IOException ignored) { } } }.start();
    }

    @Override public void close() {
        disconnect();
        if (texture != 0) GLES20.glDeleteTextures(1, new int[]{texture}, 0);
        texture = 0;
    }
}
