package com.dreamdock.core;

import android.opengl.GLES20;
import android.opengl.GLES30;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Renders the world once per eye, then bends each image to cancel the headset's lenses. */
public final class StereoView {
    private static final int GRID = 40;
    private static final float NEAR = .06f, FAR = 3000;

    private final World world;
    private int width, height, eyeW, eyeH;
    private Lens lens;
    private Shader warp, copy;
    private Mesh page;
    private final int[] vbo = new int[2], tex = new int[1], fbo = new int[1];
    private final int[] msFbo = new int[1], msBuf = new int[2];
    /** Draw straight into the texture, without smoothing edges through a second buffer. */
    private boolean direct;
    private float scale = 1, pace = .016f, sinceChange;
    private int frames;
    /** Seconds between screen refreshes, and set when the phone can't keep up with them. */
    public float period = 1/60f;
    public volatile boolean tooSlow;
    /** What the graphics chip did, for tracking down problems on phones we can't test. */
    public volatile String report = "";

    public StereoView(World world) { this.world = world; }

    public void init() {
        // Both eyes are one mesh reading one texture. The right eye's u runs from 2 to 3.
        warp = new Shader(
            "attribute vec4 aPos; attribute vec4 aCol; attribute vec2 aUv; varying vec2 vUv; varying vec2 vTex;\n" +
            "void main(){ float e=step(1.5,aPos.z); vUv=vec2(aPos.z-2.0*e,aPos.w); vTex=vec2((vUv.x+e)*0.5,vUv.y); gl_Position=vec4(aPos.xy,0.0,1.0); }\n",
            Shader.PREC + "varying vec2 vUv; varying vec2 vTex; uniform sampler2D uTex; uniform float uLight;\n" +
            "void main(){ vec2 e=smoothstep(vec2(0.0),vec2(0.025),vUv)*smoothstep(vec2(0.0),vec2(0.025),1.0-vUv);\n" +
            " gl_FragColor=vec4(texture2D(uTex,vTex).rgb*e.x*e.y*uLight,1.0); }\n");
        width = 0;
        frames = 0;
        copy = new Shader(Shader.VERT, Shader.PREC + Shader.VARY +
            "uniform vec4 uRect; uniform sampler2D uTex; void main(){ gl_FragColor=vec4(texture2D(uTex,uRect.xy+vec2(vUv.x,1.0-vUv.y)*uRect.zw).rgb,1.0); }");
        page = Mesh.unitQuad();
        world.init();
    }

    public void resize(int w, int h, Lens l) {
        if (w == width && h == height && l == lens) return;
        if (width != 0) {
            GLES20.glDeleteBuffers(2, vbo, 0); GLES20.glDeleteTextures(1, tex, 0); GLES20.glDeleteFramebuffers(1, fbo, 0);
            GLES20.glDeleteFramebuffers(1, msFbo, 0); GLES20.glDeleteRenderbuffers(2, msBuf, 0);
        }
        width = w; height = h; lens = l;
        float[] t = l.tangents(0);
        float perTan = l.screenToLens * w / l.screenW;          // screen pixels per tangent unit at the centre
        int[] limit = new int[1];
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, limit, 0);
        float most = Math.min(1824, limit[0]/2f);
        eyeW = Math.round(Math.min(most, perTan * (t[0] + t[1]) * 1.06f) * scale);
        eyeH = Math.round(Math.min(most, perTan * (t[2] + t[3]) * 1.06f) * scale);

        GLES20.glGenBuffers(2, vbo, 0);
        float[] left = l.mesh(0, GRID), right = l.mesh(1, GRID);
        for (int i = 2; i < right.length; i += 4) right[i] += 2;
        ByteBuffer b = ByteBuffer.allocateDirect(left.length * 8).order(ByteOrder.nativeOrder());
        b.asFloatBuffer().put(left).put(right);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, left.length * 8, b, GLES20.GL_STATIC_DRAW);
        ByteBuffer ib = ByteBuffer.allocateDirect(GRID * GRID * 24).order(ByteOrder.nativeOrder());
        for (int e = 0; e < 2; e++) for (int j = 0; j < GRID; j++) for (int i = 0; i < GRID; i++) {
            int a = e * (GRID + 1) * (GRID + 1) + j * (GRID + 1) + i, c = a + GRID + 1;
            for (int k : new int[]{a, a + 1, c + 1, a, c + 1, c}) ib.putShort((short) k);
        }
        ((java.nio.Buffer) ib).position(0);        // the ByteBuffer version of this method is missing on Android 8
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, vbo[1]);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, GRID * GRID * 24, ib, GLES20.GL_STATIC_DRAW);

        GLES20.glGenTextures(1, tex, 0);
        GLES20.glGenFramebuffers(1, fbo, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, eyeW * 2, eyeH, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glGenFramebuffers(1, msFbo, 0);
        GLES20.glGenRenderbuffers(2, msBuf, 0);
        if (!direct && !attach(4)) direct = true;
        attachTexture();
    }

    /** The texture both eyes end up in. In direct mode it also gets a depth buffer. */
    private void attachTexture() {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex[0], 0);
        if (direct) {
            GLES20.glDeleteRenderbuffers(2, msBuf, 0);
            GLES20.glGenRenderbuffers(2, msBuf, 0);
            GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, msBuf[1]);
            GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, eyeW * 2, eyeH);
            GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, msBuf[1]);
        }
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) report += "texture target incomplete; ";
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
    }

    private boolean attach(int samples) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, msFbo[0]);
        int[] formats = {GLES30.GL_RGBA8, GLES30.GL_DEPTH_COMPONENT24};
        int[] points = {GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_DEPTH_ATTACHMENT};
        for (int i = 0; i < 2; i++) {
            GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, msBuf[i]);
            GLES30.glRenderbufferStorageMultisample(GLES20.GL_RENDERBUFFER, samples, formats[i], eyeW * 2, eyeH);
            GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, points[i], GLES20.GL_RENDERBUFFER, msBuf[i]);
        }
        return GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE;
    }

    /** How many of a few points in one half of the bound framebuffer are not black. */
    private int lit(int w, int h, int half) {
        ByteBuffer p = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
        int n = 0;
        for (int i = 0; i < 9; i++) {
            GLES20.glReadPixels(w / 2 * half + w / 2 * (3 + i % 3 * 2) / 10, h * (3 + i / 3 * 2) / 10, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, p);
            if ((p.get(0) & 255) + (p.get(1) & 255) + (p.get(2) & 255) > 6) n++;
        }
        return n;
    }

    /** Some drivers lose part of a smoothed picture. If one eye comes out black, stop smoothing. */
    private void check(String when) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0]);
        int l = lit(eyeW * 2, eyeH, 0), r = lit(eyeW * 2, eyeH, 1);
        report += when + (direct ? " direct" : " smoothed") + " eyes " + l + "/" + r + "; ";
        if (!direct && (l == 0) != (r == 0)) { direct = true; attachTexture(); }
    }

    /** headRotation is head-to-world. */
    public void frame(float dt, float[] headRotation, ControllerPacket packet) {
        // Smooth motion matters more than sharpness: draw smaller when the phone can't keep up.
        pace += (Math.min(dt, .05f) - pace) * .02f;
        sinceChange += dt;
        if (sinceChange > 4 && pace > period*1.17f && period < .015f && scale < .92f) { tooSlow = true; scale = 1.11f; }
        if (sinceChange > 4 && pace > period*1.17f && scale > .66f) {
            scale -= .11f;
            sinceChange = 0;
            Lens l = lens;
            int w = width, h = height;
            lens = null;
            resize(w, h, l);
        }
        // Simple neck: the eyes sit above and in front of the point the head turns around.
        float[] eyes = M.rotate(headRotation, 0, .075f, -.08f);
        eyes[1] -= .075f; eyes[2] += .08f;
        float[] head = M.pose(headRotation, eyes);
        world.update(dt, head, packet);

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, direct ? fbo[0] : msFbo[0]);
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
        for (int e = 0; e < 2; e++) {
            GLES20.glViewport(e * eyeW, 0, eyeW, eyeH);
            GLES20.glScissor(e * eyeW, 0, eyeW, eyeH);
            float[] t = lens.tangents(e);
            float[] eyePose = M.mul(head, M.translate((e == 0 ? -.5f : .5f) * lens.separation, 0, 0));
            world.draw(e, M.frustum(t[0], t[1], t[2], t[3], NEAR, FAR), M.rigidInverse(eyePose));
        }
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
        if (!direct) {
            GLES20.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, msFbo[0]);
            GLES20.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, fbo[0]);
            GLES30.glBlitFramebuffer(0, 0, eyeW * 2, eyeH, 0, 0, eyeW * 2, eyeH, GLES20.GL_COLOR_BUFFER_BIT, GLES20.GL_NEAREST);
        }
        frames++;
        if (frames == 1) report = GLES20.glGetString(GLES20.GL_RENDERER) + ", " + GLES20.glGetString(GLES20.GL_VERSION) + "; screen " + width + "x" + height
                + " " + Math.round(lens.screenW * 1000) + "x" + Math.round(lens.screenH * 1000) + " mm; eye " + eyeW + "x" + eyeH + "; ";
        boolean checking = frames == 20 || frames == 30 || frames == 200;
        if (checking) check("frame " + frames);

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        warp(width, height, world.brightness());
        if (checking) {
            report += "screen " + lit(width, height, 0) + "/" + lit(width, height, 1) + " " + Math.round(pace * 1000) + " ms";
            int err = GLES20.glGetError();
            report += err == 0 ? "; " : ", error " + Integer.toHexString(err) + "; ";
        }
        int shot = world.takeShot();
        if (shot > 0) photo(shot == 2);
    }

    /** Both eyes, bent for the lenses, into whatever is bound. */
    private void warp(int w, int h, float light) {
        GLES20.glViewport(0, 0, w, h);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glClearColor(0, 0, 0, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        warp.use();
        warp.set("uLight", light);
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glDisableVertexAttribArray(2);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glUniform1i(warp.at("uTex"), 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0]);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo[0]);
        GLES20.glVertexAttribPointer(0, 4, GLES20.GL_FLOAT, false, 16, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, vbo[1]);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, GRID * GRID * 12, GLES20.GL_UNSIGNED_SHORT, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
    }

    /** The current picture into whatever is bound: both eyes as on the screen, or one eye as an ordinary flat picture. */
    public void output(boolean both, int w, int h) {
        if (both) { warp(w, h, 1); return; }        // pictures and videos keep full brightness
        GLES20.glViewport(0, 0, w, h);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        float[] t = lens.tangents(0), fill = M.scale(2, 2, 1);
        // The part of the left eye's picture around straight ahead, about 90 degrees wide.
        float half = Math.min(1, Math.min(t[0], t[1])), tall = Math.min(Math.min(t[2], t[3]), half*h/w);
        copy.use();
        GLES20.glUniformMatrix4fv(copy.at("uMvp"), 1, false, fill, 0);
        GLES20.glUniformMatrix4fv(copy.at("uModel"), 1, false, fill, 0);
        copy.set4("uRect", (t[0] - half)/(t[0] + t[1])/2, (t[2] - tall)/(t[2] + t[3]), 2*half/(t[0] + t[1])/2, 2*tall/(t[2] + t[3]));
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glUniform1i(copy.at("uTex"), 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0]);
        page.draw();
    }

    /** Size of a picture or video, {width, height}. */
    public int[] outputSize(boolean both) { return both ? new int[]{1920, Math.max(16, Math.round(1920f*height/width/16)*16)} : new int[]{1920, 1080}; }

    private void photo(boolean both) {
        int[] size = outputSize(both), t = new int[1], b = new int[1];
        t[0] = Panel.newTexture(false);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, size[0], size[1], 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glGenFramebuffers(1, b, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, b[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t[0], 0);
        output(both, size[0], size[1]);
        ByteBuffer p = ByteBuffer.allocateDirect(size[0]*size[1]*4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, size[0], size[1], GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, p);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glDeleteFramebuffers(1, b, 0);
        GLES20.glDeleteTextures(1, t, 0);
        world.savePhoto(p, size[0], size[1]);
    }
}
