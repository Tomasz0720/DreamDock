package com.dreamdock;

import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import com.dreamdock.core.Content;

/** A window picture that some other part of Android draws into. GL calls on the GL thread, the rest on main. */
abstract class SurfaceContent implements Content {
    final Handler main = new Handler(Looper.getMainLooper());
    volatile int width, height;                  // the part in use
    final int bufferWidth, bufferHeight;         // fixed for as long as this lives
    volatile boolean drawn;
    volatile boolean closed;                              // main thread
    Surface surface;                             // main thread

    private final float[] matrix = new float[16];
    private SurfaceTexture source;               // GL thread
    private int texture;
    private volatile boolean fresh;

    SurfaceContent(int w, int h) { width = bufferWidth = w; height = bufferHeight = h; }

    /** Main thread: the surface is ready to draw into. */
    abstract void begin();
    /** Main thread: stop drawing. */
    abstract void end();

    @Override public void latch() {
        if (source == null) {
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            texture = t[0];
            int ext = GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
            GLES20.glBindTexture(ext, texture);
            GLES20.glTexParameteri(ext, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(ext, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(ext, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(ext, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            source = new SurfaceTexture(texture);
            source.setDefaultBufferSize(bufferWidth, bufferHeight);
            source.setOnFrameAvailableListener(new SurfaceTexture.OnFrameAvailableListener() {
                @Override public void onFrameAvailable(SurfaceTexture s) { fresh = true; }
            }, main);
            final SurfaceTexture s = source;
            main.post(new Runnable() { @Override public void run() { if (!closed) { surface = new Surface(s); begin(); } } });
        }
        if (fresh) { fresh = false; source.updateTexImage(); source.getTransformMatrix(matrix); drawn = true; }
    }

    /** Zero until there is something to show, so the window stays glass instead of black. */
    @Override public int texture() { return drawn ? texture : 0; }
    @Override public boolean external() { return true; }
    @Override public float[] matrix() { return matrix; }
    @Override public int width() { return width; }
    @Override public int height() { return height; }

    @Override public void resize(int w, int h) { }

    /** Main thread. Stops drawing, then runs the rest once nothing uses the surface any more. */
    void finish(Runnable then) { end(); then.run(); }

    @Override public void close() {
        final SurfaceTexture s = source;
        if (texture != 0) GLES20.glDeleteTextures(1, new int[]{texture}, 0);
        texture = 0; source = null; drawn = false; fresh = false;
        main.post(new Runnable() { @Override public void run() {
            if (closed) return;
            closed = true;
            finish(new Runnable() { @Override public void run() {
                if (surface != null) surface.release();
                if (s != null) s.release();
            } });
        } });
    }

    @Override public void rightClick(float u, float v) { }
    @Override public void scroll(float u, float v, float dx, float dy) { }
    @Override public void text(String s) { }
    @Override public void key(int k) { }
    @Override public boolean back() { return false; }
    @Override public boolean takeKeyboardRequest() { return false; }
}
