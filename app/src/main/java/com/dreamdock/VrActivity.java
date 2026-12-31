package com.dreamdock;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import com.dreamdock.core.Content;
import com.dreamdock.core.ControllerPacket;
import com.dreamdock.core.Host;
import com.dreamdock.core.Lens;
import com.dreamdock.core.M;
import com.dreamdock.core.Pad;
import com.dreamdock.core.Paint2D;
import com.dreamdock.core.StereoView;
import com.dreamdock.core.Video;
import com.dreamdock.core.Vnc;
import com.dreamdock.core.World;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public final class VrActivity extends Activity implements GLSurfaceView.Renderer, Host, HeadsetWatcher.Listener {
    /** How long the headset tag may be out of reach before VR ends. */
    private static final int REMOVED_MS = 3000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private GLSurfaceView view;
    private Prefs prefs;
    private HeadTracker tracker;
    private HeadsetWatcher watcher;
    private ControllerLink controller;
    private Phone phone;
    private AppHost apps;
    private final List<SurfaceContent> open = new ArrayList<>();     // main thread
    private volatile Today today = new Today();
    private List<Computer> computers;
    private volatile List<String[]> bookmarks;
    private VideoLibrary library;
    private Sounds sounds;
    private Recorder recorder;
    private Voice voice;
    private AudioManager audio;
    private boolean leftHanded, invertX, invertY;

    private World world;
    private StereoView stereo;
    private Lens lens;
    private long lastFrame;
    private float headingOffset, steady;
    private String saved = "";
    private volatile boolean worn;
    private String clock = "", date = "";
    private long clockAt;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        inHeadset = getIntent().getBooleanExtra(FROM_HEADSET, false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams a = getWindow().getAttributes();
        a.screenBrightness = .85f;
        if (Build.VERSION.SDK_INT >= 30) a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if (Build.VERSION.SDK_INT >= 28) a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        fastest = 60;
        android.view.Display.Mode now = getWindowManager().getDefaultDisplay().getMode();
        for (android.view.Display.Mode m : getWindowManager().getDefaultDisplay().getSupportedModes())
            if (m.getPhysicalWidth() == now.getPhysicalWidth() && m.getPhysicalHeight() == now.getPhysicalHeight()) fastest = Math.max(fastest, Math.min(120, m.getRefreshRate()));
        a.preferredRefreshRate = fastest;
        getWindow().setAttributes(a);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);

        tracker = new HeadTracker(this);
        watcher = new HeadsetWatcher(this, this);
        controller = ControllerLink.get(this);
        phone = new Phone(this);
        phone.load();
        apps = new AppHost(this);
        apps.start();
        computers = prefs.computers();
        bookmarks = prefs.bookmarks();
        today = Notices.read(this, today);
        sounds = new Sounds();
        recorder = new Recorder(this);
        voice = new Voice(this);
        library = new VideoLibrary();
        library.load(this);
        leftHanded = prefs.is(Prefs.LEFT);
        invertX = prefs.is(Prefs.INVERT_X);
        invertY = prefs.is(Prefs.INVERT_Y);
        world = new World(this, true);
        world.pointer.invertYaw = invertX;
        world.pointer.invertPitch = invertY;
        stereo = new StereoView(world);

        view = new GLSurfaceView(this);
        view.setEGLContextClientVersion(3);
        view.setEGLConfigChooser(new Recorder.Chooser());
        view.setPreserveEGLContextOnPause(true);
        view.setRenderer(this);
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                int a = e.getActionMasked();
                touched = a != android.view.MotionEvent.ACTION_UP && a != android.view.MotionEvent.ACTION_CANCEL;
                return true;
            }
        });
        setContentView(view);
    }

    @Override protected void onStart() { super.onStart(); controller.acquire(); }
    @Override protected void onStop() { super.onStop(); controller.release(); }

    @Override protected void onResume() {
        super.onResume();
        steady = 0; worn = false;
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        ((DisplayManager) getSystemService(DISPLAY_SERVICE)).registerDisplayListener(turned, main);
        view.onResume();
        tracker.start();
        watcher.resume(true);
        Choreographer.getInstance().removeFrameCallback(beat);
        Choreographer.getInstance().postFrameCallback(beat);
        checkRotation.run();
        readToday.run();
        for (SurfaceContent c : open) if (c instanceof WebContent) ((WebContent) c).pause(false);
        immersive();
    }

    @Override protected void onPause() {
        super.onPause();
        main.removeCallbacks(checkRotation);
        Choreographer.getInstance().removeFrameCallback(beat);
        world.pad.clear();
        voice.stop();
        recorder.stop();                         // saved now, or as soon as VR draws again
        ((DisplayManager) getSystemService(DISPLAY_SERVICE)).unregisterDisplayListener(turned);
        main.removeCallbacks(removed);
        main.removeCallbacks(readToday);
        for (SurfaceContent c : open) {
            if (c instanceof MovieContent) ((MovieContent) c).pause();
            if (c instanceof WebContent) ((WebContent) c).pause(true);
        }
        watcher.pause();
        tracker.stop();
        view.onPause();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        library.stop();
        phone.stop();
        // The GL thread has stopped, so nothing else will close these.
        for (SurfaceContent c : open) if (!c.closed) {
            final android.view.Surface s = c.surface;
            c.closed = true;
            c.finish(new Runnable() { @Override public void run() { if (s != null) s.release(); } });
        }
        apps.stop();
        world.disconnect();
        sounds.release();
        recorder.end();
    }

    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (focus) immersive(); }

    @SuppressWarnings("deprecation")
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private float fastest;
    private volatile long vsync;
    /** When the screen starts each refresh; pictures are drawn for a fixed time after that. */
    private final Choreographer.FrameCallback beat = new Choreographer.FrameCallback() {
        @Override public void doFrame(long at) { vsync = at; Choreographer.getInstance().postFrameCallback(this); }
    };

    /** Even motion at 60 looks smoother than uneven motion at 120. */
    private void slowDown() {
        fastest = 60;
        main.post(new Runnable() { @Override public void run() {
            WindowManager.LayoutParams a = getWindow().getAttributes();
            a.preferredRefreshRate = 60;
            getWindow().setAttributes(a);
        } });
    }

    static final String FROM_HEADSET = "headset";
    private volatile boolean inHeadset;

    private final DisplayManager.DisplayListener turned = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { }
        @Override public void onDisplayRemoved(int id) { }
        @Override public void onDisplayChanged(int id) { if (id == android.view.Display.DEFAULT_DISPLAY) tracker.displayRotation = getWindowManager().getDefaultDisplay().getRotation(); }
    };

    /** Once the view is settled, looking far up or down must not turn the picture around. */
    private final Runnable holdOrientation = new Runnable() {
        @Override public void run() { if (worn && !isFinishing()) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LOCKED); }
    };

    /** Turning the phone end for end gives no configuration change, so look at the rotation regularly. */
    private final Runnable checkRotation = new Runnable() {
        @Override public void run() {
            tracker.displayRotation = getWindowManager().getDefaultDisplay().getRotation();
            main.postDelayed(this, 200);
        }
    };

    private final Runnable readToday = new Runnable() {
        @Override public void run() {
            main.removeCallbacks(this);
            today = Notices.read(VrActivity.this, today);
            readVolume();
            readPad();
            main.postDelayed(this, 2000);
        }
    };

    // ------------------------------------------------------------ headset (main thread)

    @Override public void onHeadsetIn() {
        main.removeCallbacks(removed);
        if (inHeadset) return;
        inHeadset = true;                        // was started in the hand: find "ahead" again once it is worn
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        steady = 0; worn = false;
    }

    @Override public void onHeadsetOut() {
        main.removeCallbacks(removed);
        if (prefs.is(Prefs.LEAVE)) main.postDelayed(removed, REMOVED_MS);
    }

    @Override public void onOtherTag(String id) { }

    private final Runnable removed = new Runnable() { @Override public void run() { leave(false); } };

    @Override public void onBackPressed() { leave(true); }

    private void leave(boolean stillInHeadset) {
        if (isFinishing()) return;
        if (stillInHeadset) {
            // The setup screen keeps hold of the tag, otherwise it would start VR again at once.
            MainActivity.waitForRemoval = true;
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        finish();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (i.getBooleanExtra(FROM_HEADSET, false)) onHeadsetIn(); }

    // ------------------------------------------------------------ rendering (GL thread)

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        world.closeAll();                        // whatever was open lost its pictures with the old context
        stereo.init();
        lens = null;
        lastFrame = 0;
    }

    @SuppressWarnings("deprecation")
    @Override public void onSurfaceChanged(GL10 gl, int w, int h) {
        DisplayMetrics m = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(m);
        // Some phones report nonsense here; fall back to the density bucket.
        float dpi = m.ydpi > 150 && m.ydpi < 900 && Math.abs(m.xdpi - m.ydpi) < 60 ? (m.xdpi + m.ydpi) / 2 : m.densityDpi;
        float metres = .0254f / dpi * (Math.max(m.widthPixels, m.heightPixels) / (float) Math.max(w, h));
        lens = new Lens(prefs.is(Prefs.MODEL_2017), prefs.lensGap(), w * metres, h * metres);
        if (w >= h) stereo.resize(w, h, lens);
        ready = w >= h;
    }

    private boolean ready;
    private volatile boolean touched;

    @Override public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? .016f : Math.min(.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        if (!ready) return;                      // still turning to landscape

        // The picture reaches the screen about three refreshes after the last one began.
        long shownAt = (now - vsync < 50_000_000L ? vsync : now) + (long) (3e9/fastest);
        stereo.period = 1/fastest;
        if (stereo.tooSlow) { stereo.tooSlow = false; slowDown(); }
        float[] raw = tracker.head(shownAt - now + SystemClock.elapsedRealtimeNanos(), dt);
        boolean tracking = raw != null;
        if (!tracking) raw = new float[]{0, 0, 0, 1};
        if (!worn) {
            // In the hand, whatever the phone points at first is ahead. In the headset, wait until it is on:
            // upright, looking roughly ahead, for a second.
            float[] f = M.rotate(raw, 0, 0, -1), side = M.rotate(raw, 1, 0, 0);
            boolean settled = tracking && (!inHeadset || Math.abs(f[1]) < .5f && Math.abs(side[1]) < .4f);
            steady = settled ? steady + dt : 0;
            face(raw);
            if (steady > (inHeadset ? 1 : .4f)) { worn = true; main.post(holdOrientation); }
        }
        ControllerPacket p = controller.packet();
        stereo.frame(dt, M.qmul(M.yaw(headingOffset), raw), p);
        recorder.frame(stereo);
        if (!stereo.report.equals(saved)) { saved = stereo.report; prefs.report(saved); }
        if (world.takeCentre()) face(raw);
    }

    /** Makes the direction the viewer looks in "ahead". */
    private void face(float[] raw) {
        float to = -M.headingOf(raw);
        world.turned(M.wrap(to - headingOffset));
        headingOffset = to;
    }

    // ------------------------------------------------------------ Host (GL thread)

    @Override public Paint2D newPaint(int w, int h) { return new CanvasPaint(w, h); }
    @Override public void exitVr() { main.post(new Runnable() { @Override public void run() { leave(true); } }); }

    @Override public void changeVolume(int d) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, d > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
        readVolume();
    }

    @Override public void sound(int which, float volume, float azimuth) { sounds.play(which, volume, azimuth); }

    private volatile float volume = -1;
    private void readVolume() { volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)/(float) Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)); }
    @Override public float volume() { if (volume < 0) readVolume(); return volume; }
    @Override public void setVolume(float v) {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), to = Math.round(v*max);
        if (to != Math.round(volume*max)) try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, to, 0); } catch (SecurityException ignored) { }
        volume = to/(float) max;
    }

    // ------------------------------------------------------------ game controller (main thread)

    private volatile String padName;
    private volatile int padBattery = -1;
    @Override public String padName() { return padName; }
    @Override public int padBattery() { return padBattery; }

    static InputDevice findPad() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && !d.isVirtual() && isPad(d.getSources()) && (d.getSources() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) return d;
        }
        return null;
    }
    private static boolean isPad(int sources) { return (sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK; }

    private void readPad() {
        InputDevice d = findPad();
        if (d == null) { if (padName != null) world.pad.gone = true; padName = null; padBattery = -1; return; }
        padName = d.getName();
        if (Build.VERSION.SDK_INT >= 31) {
            android.hardware.BatteryState b = d.getBatteryState();
            padBattery = b.isPresent() && b.getCapacity() >= 0 ? Math.round(b.getCapacity()*100) : -1;
        }
    }

    /** The page that has the controller, or null while it points. */
    private WebContent player() { Content c = world.playing; return c instanceof WebContent ? (WebContent) c : null; }

    private static int button(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A: return Pad.A;
            case KeyEvent.KEYCODE_BUTTON_B: return Pad.B;
            case KeyEvent.KEYCODE_BUTTON_X: return Pad.X;
            case KeyEvent.KEYCODE_BUTTON_Y: return Pad.Y;
            case KeyEvent.KEYCODE_BUTTON_L1: return Pad.LB;
            case KeyEvent.KEYCODE_BUTTON_R1: return Pad.RB;
            case KeyEvent.KEYCODE_BUTTON_START: case KeyEvent.KEYCODE_MENU: return Pad.MENU;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return Pad.VIEW;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return Pad.L3;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return Pad.R3;
            default: return 0;
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            // Android's own slider would cover one eye; the one in VR appears instead.
            if (down) changeVolume(code == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1);
            return true;
        }
        if (isPad(e.getSource())) {
            int b = button(code);
            if (b != 0) {
                world.pad.buttons = down ? world.pad.buttons | b : world.pad.buttons & ~b;
                if (down) world.pad.touched = true;
            }
            WebContent page = player();
            if (page != null) page.controller(e);
            // The arrows arrive as a stick on Xbox controllers and as keys on some others.
            else if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) { world.pad.hatY = !down ? 0 : code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1; world.pad.touched = true; }
            else if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) { world.pad.hatX = !down ? 0 : code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1; world.pad.touched = true; }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK || e.getAction() != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(e);
        Pad p = world.pad;
        p.lx = e.getAxisValue(MotionEvent.AXIS_X); p.ly = e.getAxisValue(MotionEvent.AXIS_Y);
        p.rx = e.getAxisValue(MotionEvent.AXIS_Z); p.ry = e.getAxisValue(MotionEvent.AXIS_RZ);
        p.hatX = e.getAxisValue(MotionEvent.AXIS_HAT_X); p.hatY = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        if (Math.abs(p.lx) + Math.abs(p.ly) + Math.abs(p.rx) + Math.abs(p.ry) + Math.abs(p.hatX) + Math.abs(p.hatY) > .3f) p.touched = true;
        WebContent page = player();
        if (page != null) page.controller(e);
        return true;
    }

    @Override public String clock() { readClock(); return clock; }
    @Override public String date() { readClock(); return date; }
    private void readClock() {
        long now = System.currentTimeMillis();
        if (now - clockAt < 2000) return;
        clockAt = now;
        clock = DateFormat.getTimeFormat(this).format(new Date(now));
        date = new SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd"), Locale.getDefault()).format(new Date(now));
    }

    @Override public float get(String key, float otherwise) { return prefs.look(key, otherwise); }
    @Override public void set(String key, float value) { prefs.setLook(key, value); }
    @Override public boolean inHeadset() { return inHeadset; }
    @Override public boolean screenTouched() { return touched; }
    @Override public boolean leftHanded() { return leftHanded; }
    @Override public String controllerStatus() { return controller.status(); }
    @Override public int controllerBattery() { return controller.battery(); }
    @Override public Today today() { return today; }
    @Override public void media(final int c) { main.post(new Runnable() { @Override public void run() { Notices.command(VrActivity.this, c); main.postDelayed(readToday, 250); } }); }

    @Override public List<Video> videos() { return library.videos; }
    @Override public String videoNotice() { return VideoLibrary.allowed(this) ? null : "Allow videos in DreamDock on your phone first"; }
    @Override public List<App> apps() { return phone.apps; }
    @Override public String appsNotice() { return AppHost.notice(this); }
    @Override public List<Computer> computers() { return computers; }
    @Override public List<Photo> photos() { return phone.photos; }
    @Override public void loadPhoto(String id) { phone.loadPhoto(id); }
    @Override public Paint2D takePhoto() { return phone.takePhoto(); }
    @Override public List<String[]> bookmarks() { return bookmarks; }
    @Override public void setBookmarks(List<String[]> l) { bookmarks = l; prefs.bookmarks(l); }

    private <T extends SurfaceContent> T keep(final T c) {
        main.post(new Runnable() { @Override public void run() {
            for (int i = open.size()-1; i >= 0; i--) if (open.get(i).closed) open.remove(i);
            open.add(c);
        } });
        return c;
    }

    @Override public Content.Web openWeb(String address, boolean desktop, int text) { return keep(new WebContent(this, address, 1200, 744, desktop, text)); }
    @Override public List<String[]> pages(String list) { return prefs.pairs(list, "[]"); }
    @Override public void setPages(String list, List<String[]> l) { prefs.pairs(list, l); }
    @Override public void listen(boolean on) { voice.listen(on); }
    @Override public boolean listening() { return voice.listening(); }
    @Override public String hearing() { return voice.partial(); }
    @Override public String heard() { return voice.text(); }
    @Override public String clipboard() {
        try {
            android.content.ClipData c = ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
            CharSequence s = c == null || c.getItemCount() == 0 ? null : c.getItemAt(0).coerceToText(this);
            return s == null ? "" : s.toString();
        } catch (RuntimeException e) { return ""; }
    }
    @Override public void savePhoto(java.nio.ByteBuffer p, int w, int h) { recorder.photo(p, w, h); }
    @Override public void record(boolean on, boolean both) { if (on) { int[] s = stereo.outputSize(both); recorder.start(both, s[0], s[1]); } else recorder.stop(); }
    @Override public int recordingSeconds() { return recorder.seconds(); }
    @Override public String news() { String n = voice.news(); return n != null ? n : recorder.news(); }
    @Override public Content.Movie openVideo(Video v) { return keep(new MovieContent(this, v)); }
    @Override public Content openComputer(Computer c) { return new Vnc(c.name, c.address, c.password); }
    @Override public Content openApp(String id, int w, int h) {
        String name = "the app";
        for (App a : phone.apps) if (a.id.equals(id)) name = a.name;
        return keep(new AppContent(apps, id, name, w, h));
    }
}
