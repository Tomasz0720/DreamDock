package com.dreamdock;

import android.annotation.SuppressLint;
import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Hosts other apps on virtual displays. Runs as the shell user, started by Shizuku, because ordinary apps may
 * not put someone else's app on their own display or send it touches. It does nothing beyond the calls in IShell.
 * Display flags follow scrcpy's "new display" mode.
 */
@SuppressLint({"PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi"})
public final class ShellService extends IShell.Stub {
    private final Context context;
    private final DisplayManager displays;
    private final InputManager input;
    private final Method inject, setDisplay;
    private final KeyCharacterMap keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
    private final SparseArray<VirtualDisplay> open = new SparseArray<>();
    private volatile String problem = "";

    /** The system checks that the package name belongs to the calling user, and here that is the shell. */
    private static final class ShellContext extends ContextWrapper {
        ShellContext(Context base) { super(base); }
        @Override public String getPackageName() { return "com.android.shell"; }
        @Override public String getOpPackageName() { return "com.android.shell"; }
        @Override public Context getApplicationContext() { return this; }
        @Override public AttributionSource getAttributionSource() {
            return new AttributionSource.Builder(android.os.Process.myUid()).setPackageName("com.android.shell").build();
        }
    }

    public ShellService(Context c) throws Exception {
        context = new ShellContext(c);
        Constructor<DisplayManager> make = DisplayManager.class.getDeclaredConstructor(Context.class);
        make.setAccessible(true);
        displays = make.newInstance(context);
        input = (InputManager) c.getSystemService(Context.INPUT_SERVICE);
        inject = InputManager.class.getMethod("injectInputEvent", InputEvent.class, int.class);
        setDisplay = InputEvent.class.getMethod("setDisplayId", int.class);
    }

    @Override public void destroy() { closeAll(); System.exit(0); }

    private synchronized void closeAll() {
        for (int i = 0; i < open.size(); i++) open.valueAt(i).release();
        open.clear();
    }

    @Override public synchronized int open(Surface surface, int w, int h, int dpi, String component) {
        problem = "";
        boolean desktop = component.isEmpty();
        int flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                | 1 << 6                                             // accepts touches
                | 1 << 8;                                            // its apps end when it closes
        if (desktop && Build.VERSION.SDK_INT >= 37) flags |= 1 << 17;   // may become a desktop
        else {
            flags |= DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY;
            if (desktop) flags |= 1 << 9;                            // show Android's own home and bars
        }
        if (Build.VERSION.SDK_INT >= 33) flags |= 1 << 10 | 1 << 11 | 1 << 12 | 1 << 13;   // trusted, own group, unlocked, no touch dots
        if (Build.VERSION.SDK_INT >= 34) flags |= 1 << 14 | 1 << 15;                       // own focus, device group
        VirtualDisplay d;
        try {
            d = displays.createVirtualDisplay("DreamDock", w, h, dpi, surface, flags);
        } catch (RuntimeException e) {
            problem = String.valueOf(e.getMessage());
            return -1;
        }
        if (d == null) { problem = "no display"; return -1; }
        int id = d.getDisplay().getDisplayId();
        open.put(id, d);
        hideKeyboard(id);
        if (!desktop) {
            String said = run("am", "start", "--display", String.valueOf(id), "-a", "android.intent.action.MAIN",
                    "-c", "android.intent.category.LAUNCHER", "-f", "0x10000000", "-n", component);
            if (said.contains("Error") || said.contains("Exception")) {
                problem = said;
                open.remove(id);
                d.release();
                return -2;
            }
        }
        return id;
    }

    @Override public String problem() { return problem; }

    /** Otherwise the phone's keyboard would open on top of the VR picture. */
    private void hideKeyboard(int id) {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            IBinder b = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "window");
            Object wm = Class.forName("android.view.IWindowManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
            wm.getClass().getMethod("setDisplayImePolicy", int.class, int.class).invoke(wm, id, 2);
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
    }

    private static String run(String... command) {
        StringBuilder out = new StringBuilder();
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            for (String l; (l = r.readLine()) != null; ) out.append(l).append('\n');
            p.waitFor();
        } catch (Exception e) { out.append("Error: ").append(e.getMessage()); }
        return out.toString();
    }

    private void send(int display, InputEvent e) {
        try {
            setDisplay.invoke(e, display);
            inject.invoke(input, e, 0);
        } catch (ReflectiveOperationException ignored) { }
    }

    private static MotionEvent motion(long down, int action, float x, float y, float h, float v, int source) {
        MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
        p.id = 0;
        p.toolType = source == InputDevice.SOURCE_MOUSE ? MotionEvent.TOOL_TYPE_MOUSE : MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
        c.x = x; c.y = y;
        c.pressure = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_SCROLL ? 0 : 1;
        c.size = 1;
        c.setAxisValue(MotionEvent.AXIS_HSCROLL, h);
        c.setAxisValue(MotionEvent.AXIS_VSCROLL, v);
        return MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, new MotionEvent.PointerProperties[]{p},
                new MotionEvent.PointerCoords[]{c}, 0, 0, 1, 1, 0, 0, source, 0);
    }

    @Override public void touch(int display, int action, float x, float y, long down) {
        send(display, motion(down, action, x, y, 0, 0, InputDevice.SOURCE_TOUCHSCREEN));
    }

    @Override public void scroll(int display, float x, float y, float h, float v) {
        send(display, motion(SystemClock.uptimeMillis(), MotionEvent.ACTION_SCROLL, x, y, h, v, InputDevice.SOURCE_MOUSE));
    }

    @Override public void key(int display, int code) {
        long t = SystemClock.uptimeMillis();
        for (int a = KeyEvent.ACTION_DOWN; a <= KeyEvent.ACTION_UP; a++)
            send(display, new KeyEvent(t, SystemClock.uptimeMillis(), a, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD));
    }

    @Override public void text(int display, String text) {
        KeyEvent[] events = keys.getEvents(text.toCharArray());
        if (events != null) for (KeyEvent e : events) send(display, e);
    }

    @Override public synchronized void close(int display) {
        VirtualDisplay d = open.get(display);
        open.remove(display);
        if (d != null) d.release();
    }
}
