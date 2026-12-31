package com.dreamdock.core;

import android.opengl.GLES20;
import java.util.ArrayList;
import java.util.List;

/** A board with drawn content and hot spots. Highlights are drawn by the glass shader, so pointing never repaints. */
abstract class Panel extends Node {
    static final int TEXT = 0xFFFFFFFF, SOFT = 0xB8FFFFFF, FAINT = 0x80FFFFFF, FILL = 0x24FFFFFF, FILL2 = 0x3CFFFFFF, WELL = 0x33000000;

    static final class Spot {
        final int id; final float x, y, w, h, r; final boolean drag;
        Spot(int id, float x, float y, float w, float h, float r, boolean drag) { this.id = id; this.x = x; this.y = y; this.w = w; this.h = h; this.r = r; this.drag = drag; }
    }

    final int w, h;                  // pixels
    boolean glass = true;
    float natural, naturalRadius;                   // width at normal distance, for bars attached to a window
    final List<Spot> spots = new ArrayList<>();
    Spot hot;                        // under the pointer
    Spot lit;                        // last one highlighted, still fading
    float glow, press;
    int texture;
    private Paint2D paint;
    private boolean dirty = true;

    Panel(int w, int h, float width) { this.w = w; this.h = h; this.width = width; this.height = width*h/w; }

    abstract void paint(Paint2D p);
    void click(int id) { }
    /** While holding a spot made with {@link #slider}: position 0..1 along it. */
    void drag(int id, float at) { }

    void dirty() { dirty = true; }

    void refresh(Host host) {
        if (!dirty) return;
        dirty = false;
        if (paint == null) paint = host.newPaint(w, h);
        spots.clear();
        paint.clear();
        paint(paint);
        if (texture == 0) texture = newTexture(true);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        paint.upload();
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
        if (hot != null) hot = find(hot.id);
        if (lit != null) lit = find(lit.id);
    }

    static int newTexture(boolean mipmap) {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, mipmap ? GLES20.GL_LINEAR_MIPMAP_LINEAR : GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return t[0];
    }

    void release() { if (texture != 0) GLES20.glDeleteTextures(1, new int[]{texture}, 0); texture = 0; dirty = true; }

    private Spot find(int id) { for (Spot s : spots) if (s.id == id) return s; return null; }

    /** Topmost hot spot under the last hit. */
    Spot spot() {
        float x = hitU*w, y = hitV*h;
        for (int i = spots.size()-1; i >= 0; i--) { Spot s = spots.get(i); if (x >= s.x && x <= s.x+s.w && y >= s.y && y <= s.y+s.h) return s; }
        return null;
    }

    @Override void animate(float dt) {
        super.animate(dt);
        if (hot != null) { if (lit == null || lit.id != hot.id) glow *= .4f; lit = hot; }
        glow += ((hot != null ? 1 : 0) - glow)*Math.min(1, dt*14);
        press -= press*Math.min(1, dt*9);
    }

    // ------------------------------------------------------------ controls

    /** Text that gets smaller instead of being cut off. */
    void fit(Paint2D p, String s, float x, float y, float size, int color, boolean bold, int align, float maxW) {
        float w = p.measure(s, size, bold);
        p.text(s, x, y, w > maxW ? size*maxW/w*.985f : size, color, bold, align, maxW);
    }

    /** Breaks text into lines. Returns the baseline after the last one. */
    float wrap(Paint2D p, String s, float x, float y, float size, int color, float maxW) {
        String line = "";
        for (String word : s.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && p.measure(longer, size, false) > maxW) { p.text(line, x, y, size, color, false, Paint2D.LEFT, maxW+20); y += size*1.36f; line = word; }
            else line = longer;
        }
        if (!line.isEmpty()) { p.text(line, x, y, size, color, false, Paint2D.LEFT, maxW+20); y += size*1.36f; }
        return y;
    }

    void area(int id, float x, float y, float aw, float ah, float r) { spots.add(new Spot(id, x, y, aw, ah, r, false)); }

    void button(Paint2D p, int id, float x, float y, float bw, float bh, String label, int fill) {
        area(id, x, y, bw, bh, bh/2);
        p.round(x, y, bw, bh, bh/2, fill);
        boolean light = (fill >>> 24) > 200 && ((fill >> 16 & 255)*3 + (fill >> 8 & 255)*6 + (fill & 255)) > 1450;
        p.text(label, x+bw/2, y+bh/2+bh*.135f, bh*.38f, light ? 0xFF101218 : TEXT, true, Paint2D.CENTER, bw-bh*.5f);
    }

    void icon(Paint2D p, int id, int glyph, float cx, float cy, float r, int fill, int color) {
        area(id, cx-r, cy-r, r*2, r*2, r);
        if (fill != 0) p.circle(cx, cy, r, fill);
        Glyph.draw(p, glyph, cx, cy, r*.45f, color);
    }

    void slider(Paint2D p, int id, float x, float y, float sw, float value, int accent) {
        float hh = 44;
        spots.add(new Spot(id, x-10, y-18, sw+20, hh+36, 40, true));
        p.round(x, y, sw, hh, hh/2, WELL);
        float at = hh + (sw-hh)*M.clamp(value, 0, 1);
        p.round(x, y, at, hh, hh/2, accent);
        p.circle(x+at-hh/2, y+hh/2, hh/2-5, 0xFFFFFFFF);
    }

    void toggle(Paint2D p, int id, float x, float y, float rowW, String label, String sub, boolean on, int accent) {
        area(id, x-16, y, rowW+32, 88, 28);
        p.text(label, x, sub == null ? y+54 : y+40, 30, TEXT, true, Paint2D.LEFT, rowW-130);
        if (sub != null) p.text(sub, x, y+72, 23, SOFT, false, Paint2D.LEFT, rowW-130);
        p.round(x+rowW-92, y+20, 92, 50, 25, on ? accent : WELL);
        p.circle(on ? x+rowW-25 : x+rowW-67, y+45, 20, 0xFFFFFFFF);
    }
}
