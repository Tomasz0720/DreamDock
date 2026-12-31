package com.dreamdock;

import android.os.RemoteException;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.util.concurrent.ExecutorService;

/** Another Android app inside a window. */
final class AppContent extends SurfaceContent {
    private interface Call { void on(IShell s, int display) throws RemoteException; }

    private final AppHost host;
    private final String component, name;
    private final ExecutorService calls;
    private volatile int display = -1;
    private volatile String message;
    private long down;                           // GL thread
    private boolean pressed, dragging;
    private float lastX, lastY, startX, startY;

    AppContent(AppHost h, String component, String name, int w, int height) {
        super(w, height);
        host = h; calls = h.calls; this.component = component; this.name = name;
        message = "Opening " + name + "…";
    }

    /** Tablets and desktops use smaller controls than phones. */
    private int dpi() { return Math.min(width, height) >= 900 ? 200 : 260; }

    @Override void begin() {
        calls.execute(new Runnable() { @Override public void run() {
            if (closed) return;
            IShell s = null;
            // Right after VR starts the helper may still be on its way.
            for (int i = 0; i < 50 && (s = host.shell()) == null && !closed; i++) SystemClock.sleep(100);
            if (s == null) { message = "Shizuku isn't answering. Open it on your phone and start it again."; return; }
            try {
                int id = s.open(surface, width, height, dpi(), component);
                if (id < 0) {
                    android.util.Log.w("DreamDock", "open " + component + ": " + s.problem());
                    message = id == -2 ? name + " can't open in a window." : "This phone doesn't allow app windows.";
                } else display = id;
            } catch (RemoteException | RuntimeException e) { message = "Lost the connection to Shizuku."; }
        } });
    }

    @Override void end() { }

    /** The display has to be gone before its surface is, and before another app opens. */
    @Override void finish(final Runnable then) {
        if (calls.isShutdown()) { then.run(); return; }
        calls.execute(new Runnable() { @Override public void run() {
            IShell s = host.shell();
            int d = display;
            display = -1;
            if (s != null && d >= 0) {
                try { s.close(d); } catch (RemoteException | RuntimeException ignored) { }
                SystemClock.sleep(300);
            }
            main.post(then);
        } });
    }

    private void call(final Call c) {
        if (calls.isShutdown()) return;
        calls.execute(new Runnable() { @Override public void run() {
            IShell s = host.shell();
            if (display < 0) return;
            if (s == null) { message = "Shizuku stopped. Start it again on your phone."; return; }
            try { c.on(s, display); } catch (RemoteException | RuntimeException e) { message = "Lost the connection to Shizuku."; }
        } });
    }

    @Override public String title() { return name; }
    @Override public String message() { String m = message; return m != null && m.startsWith("Opening") && drawn ? null : m; }

    @Override public void pointer(int action, float u, float v) {
        final float x = u*width, y = v*height;
        if (action == DOWN) { pressed = true; dragging = false; startX = x; startY = y; down = SystemClock.uptimeMillis(); }
        else if (action == MOVE && !dragging && Math.hypot(x-startX, y-startY) < WebContent.HOLD) return;
        else if (action == MOVE) dragging = true;
        if (!pressed || action == MOVE && Math.abs(x-lastX) + Math.abs(y-lastY) < 1.5f) return;
        if (action == UP) pressed = false;
        lastX = x; lastY = y;
        final int a = action == DOWN ? MotionEvent.ACTION_DOWN : action == UP ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
        final long t = down;
        call(new Call() { @Override public void on(IShell s, int d) throws RemoteException { s.touch(d, a, x, y, t); } });
    }

    @Override public void scroll(final float u, final float v, float dx, float dy) {
        final float k = height/(64f*dpi()/160f), h = dx*k, n = -dy*k;
        call(new Call() { @Override public void on(IShell s, int d) throws RemoteException { s.scroll(d, u*width, v*height, h, n); } });
    }

    @Override public void text(final String t) { call(new Call() { @Override public void on(IShell s, int d) throws RemoteException { s.text(d, t); } }); }

    static int code(int k) {
        int[] c = {0, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN};
        return k > 0 && k < c.length ? c[k] : 0;
    }
    @Override public void key(final int k) { call(new Call() { @Override public void on(IShell s, int d) throws RemoteException { s.key(d, code(k)); } }); }

    @Override public boolean back() {
        if (display < 0) return false;
        call(new Call() { @Override public void on(IShell s, int d) throws RemoteException { s.key(d, KeyEvent.KEYCODE_BACK); } });
        return true;
    }
}
