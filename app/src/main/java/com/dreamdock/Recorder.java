package com.dreamdock;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.MediaRecorder;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.view.Surface;
import com.dreamdock.core.StereoView;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Saves what is seen in VR as pictures and silent videos in the phone's gallery. */
final class Recorder {
    private static final String FOLDER = "/DreamDock";

    /** The plain display mode used before, in the version that can also feed a video if the phone has one. */
    static final class Chooser implements android.opengl.GLSurfaceView.EGLConfigChooser {
        @Override public javax.microedition.khronos.egl.EGLConfig chooseConfig(javax.microedition.khronos.egl.EGL10 egl, javax.microedition.khronos.egl.EGLDisplay d) {
            final int red = 0x3024, green = 0x3023, blue = 0x3022, alpha = 0x3021, renderable = 0x3040, recordable = 0x3142, none = 0x3038;
            int[][] wanted = {{red, 8, green, 8, blue, 8, alpha, 0, renderable, 0x40, recordable, 1, none}, {red, 8, green, 8, blue, 8, alpha, 0, renderable, 0x40, none}};
            int[] n = new int[1], r = new int[1], a = new int[1], dep = new int[1];
            for (int pass = 0; pass < 3; pass++) {
                int[] ask = wanted[Math.min(pass, 1)];
                if (!egl.eglChooseConfig(d, ask, null, 0, n) || n[0] < 1) continue;
                javax.microedition.khronos.egl.EGLConfig[] all = new javax.microedition.khronos.egl.EGLConfig[n[0]];
                egl.eglChooseConfig(d, ask, all, all.length, n);
                for (javax.microedition.khronos.egl.EGLConfig c : all) {
                    egl.eglGetConfigAttrib(d, c, red, r);
                    egl.eglGetConfigAttrib(d, c, alpha, a);
                    egl.eglGetConfigAttrib(d, c, 0x3025, dep);
                    if (pass == 2 || r[0] == 8 && a[0] == 0 && dep[0] == 0) return c;
                }
            }
            throw new IllegalArgumentException("No display mode for VR");
        }
    }

    private final Context context;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private volatile String news;

    // set by the worker, used by the GL thread
    private static final class Session { MediaRecorder recorder; Surface surface; Uri file; ParcelFileDescriptor out; int w, h; boolean both; }
    private volatile Session session;
    private volatile boolean starting, stopping;

    // GL thread
    private EGLSurface target;
    private Session drawing;
    private long began, last;

    Recorder(Context c) { context = c.getApplicationContext(); }

    /** The latest result to show, once. */
    String news() { String n = news; if (n != null) news = null; return n; }
    int seconds() { return stopping ? -1 : drawing == null || began == 0 ? starting || session != null ? 0 : -1 : (int) ((System.nanoTime() - began)/1000000000L); }

    private static String name() { return "DreamDock " + new SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(new Date()); }

    private Uri insert(Uri where, String folder, String type) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name());
        v.put(MediaStore.MediaColumns.MIME_TYPE, type);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, folder + FOLDER);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri u = context.getContentResolver().insert(where, v);
        if (u == null) throw new IllegalStateException("no file");
        return u;
    }
    private void publish(Uri u) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.IS_PENDING, 0);
        context.getContentResolver().update(u, v, null, null);
    }

    void photo(final ByteBuffer pixels, final int w, final int h) {
        if (Build.VERSION.SDK_INT < 29) { news = "Saving pictures needs Android 10 or newer"; return; }
        work.execute(new Runnable() { @Override public void run() {
            Uri u = null;
            ContentResolver r = context.getContentResolver();
            try {
                Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                b.copyPixelsFromBuffer(pixels);
                Matrix m = new Matrix();
                m.setScale(1, -1);                   // OpenGL starts at the bottom
                Bitmap up = Bitmap.createBitmap(b, 0, 0, w, h, m, false);
                u = insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_PICTURES, "image/jpeg");
                try (OutputStream o = r.openOutputStream(u)) { up.compress(Bitmap.CompressFormat.JPEG, 95, o); }
                publish(u);
                news = "Picture saved to your gallery";
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("DreamDock", "photo", e);
                if (u != null) r.delete(u, null, null);
                news = "Couldn't save the picture";
            }
        } });
    }

    void start(final boolean both, final int w, final int h) {
        if (Build.VERSION.SDK_INT < 29) { news = "Recording needs Android 10 or newer"; return; }
        if (session != null || starting) return;
        starting = true; stopping = false;
        work.execute(new Runnable() { @Override public void run() {
            Session s = new Session();
            s.w = w; s.h = h; s.both = both;
            try {
                s.file = insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_MOVIES, "video/mp4");
                s.out = context.getContentResolver().openFileDescriptor(s.file, "rw");
                MediaRecorder m = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(context) : new MediaRecorder();
                s.recorder = m;
                m.setVideoSource(MediaRecorder.VideoSource.SURFACE);
                m.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                m.setOutputFile(s.out.getFileDescriptor());
                m.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
                m.setVideoSize(w, h);
                m.setVideoFrameRate(30);
                m.setVideoEncodingBitRate(18000000);
                m.prepare();
                s.surface = m.getSurface();
                m.start();
                session = s;
            } catch (Exception e) {
                android.util.Log.w("DreamDock", "record", e);
                news = "Couldn't start recording";
                discard(s);
            }
            starting = false;
        } });
    }

    private void discard(Session s) {
        try { if (s.recorder != null) s.recorder.release(); } catch (RuntimeException ignored) { }
        try { if (s.out != null) s.out.close(); } catch (Exception ignored) { }
        try { if (s.file != null) context.getContentResolver().delete(s.file, null, null); } catch (RuntimeException ignored) { }
    }

    void stop() { stopping = true; }

    private void finish(final Session s) {
        session = null;
        work.execute(new Runnable() { @Override public void run() {
            try {
                s.recorder.stop();                   // fails when no picture ever arrived
                s.recorder.release();
                s.surface.release();
                s.out.close();
                publish(s.file);
                news = "Video saved to your gallery";
            } catch (Exception e) {
                android.util.Log.w("DreamDock", "record", e);
                discard(s);
                news = "That recording couldn't be saved";
            }
        } });
    }

    /** GL thread, after the screen was drawn. Adds a picture to the video up to 30 times a second. */
    void frame(StereoView view) {
        Session s = session;
        if (s == null) return;
        EGLDisplay d = EGL14.eglGetCurrentDisplay();
        EGLContext c = EGL14.eglGetCurrentContext();
        EGLSurface screen = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW);
        if (stopping) { release(d); finish(s); return; }
        if (drawing != s) {
            release(d);
            int[] id = new int[1], n = new int[1];
            EGL14.eglQueryContext(d, c, EGL14.EGL_CONFIG_ID, id, 0);
            EGLConfig[] config = new EGLConfig[1];
            EGL14.eglChooseConfig(d, new int[]{EGL14.EGL_CONFIG_ID, id[0], EGL14.EGL_NONE}, 0, config, 0, 1, n, 0);
            EGLSurface made = n[0] < 1 ? null : EGL14.eglCreateWindowSurface(d, config[0], s.surface, new int[]{EGL14.EGL_NONE}, 0);
            if (made == null || made == EGL14.EGL_NO_SURFACE) {
                EGL14.eglGetError();
                news = "This phone can't record VR";
                session = null;
                final Session bad = s;
                work.execute(new Runnable() { @Override public void run() { discard(bad); } });
                return;
            }
            target = made; drawing = s; last = 0; began = System.nanoTime();
        }
        long now = System.nanoTime();
        if (now - last < 31000000L) return;
        last = now;
        if (EGL14.eglMakeCurrent(d, target, target, c)) {
            view.output(s.both, s.w, s.h);
            EGLExt.eglPresentationTimeANDROID(d, target, now);
            EGL14.eglSwapBuffers(d, target);
        }
        EGL14.eglMakeCurrent(d, screen, screen, c);
    }

    private void release(EGLDisplay d) {
        if (target != null) EGL14.eglDestroySurface(d, target);
        target = null; drawing = null; began = 0;
    }

    /** VR is closing. Saves what was recorded so far. */
    void end() {
        Session s = session;
        target = null; drawing = null; began = 0;
        if (s != null) finish(s);
        work.shutdown();
    }
}
