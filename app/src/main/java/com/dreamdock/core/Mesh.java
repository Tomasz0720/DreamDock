package com.dreamdock.core;

import android.opengl.GLES20;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Static triangles: position (3), colour (4), texture coordinate (2). */
public final class Mesh {
    static final int STRIDE = 9;

    private float[] v = new float[STRIDE * 256];
    private int n;
    private int vbo, count;

    public Mesh vert(float x, float y, float z, float[] c, float u, float w) {
        if (n + STRIDE > v.length) v = Arrays.copyOf(v, v.length * 2);
        v[n++] = x; v[n++] = y; v[n++] = z;
        v[n++] = c[0]; v[n++] = c[1]; v[n++] = c[2]; v[n++] = c.length > 3 ? c[3] : 1;
        v[n++] = u; v[n++] = w;
        return this;
    }

    public Mesh tri(float[] a, float[] b, float[] c, float[] ca, float[] cb, float[] cc) {
        return vert(a[0], a[1], a[2], ca, 0, 0).vert(b[0], b[1], b[2], cb, 0, 0).vert(c[0], c[1], c[2], cc, 0, 0);
    }

    public Mesh quad(float[] a, float[] b, float[] c, float[] d, float[] lo, float[] hi) {
        return tri(a, b, c, lo, lo, hi).tri(a, c, d, lo, hi, hi);
    }

    /** Unit square split into vertical strips so the vertex shader can bend it. */
    public static Mesh strips(int n) {
        float[] c = {1, 1, 1, 1};
        Mesh m = new Mesh();
        for (int i = 0; i < n; i++) {
            float a = i / (float) n, b = (i + 1) / (float) n;
            m.vert(a-.5f, -.5f, 0, c, a, 1).vert(b-.5f, -.5f, 0, c, b, 1).vert(b-.5f, .5f, 0, c, b, 0)
             .vert(a-.5f, -.5f, 0, c, a, 1).vert(b-.5f, .5f, 0, c, b, 0).vert(a-.5f, .5f, 0, c, a, 0);
        }
        return m.build();
    }

    /** Unit quad facing +Z, centred, with v = 0 at the top. */
    public static Mesh unitQuad() {
        float[] c = {1, 1, 1, 1};
        return new Mesh().vert(-.5f, -.5f, 0, c, 0, 1).vert(.5f, -.5f, 0, c, 1, 1).vert(.5f, .5f, 0, c, 1, 0)
                .vert(-.5f, -.5f, 0, c, 0, 1).vert(.5f, .5f, 0, c, 1, 0).vert(-.5f, .5f, 0, c, 0, 0).build();
    }

    public Mesh box(float cx, float cy, float cz, float sx, float sy, float sz, float[] top, float[] side) {
        float x0 = cx-sx/2, x1 = cx+sx/2, y0 = cy-sy/2, y1 = cy+sy/2, z0 = cz-sz/2, z1 = cz+sz/2;
        float[] a={x0,y0,z1}, b={x1,y0,z1}, c={x1,y1,z1}, d={x0,y1,z1}, e={x0,y0,z0}, f={x1,y0,z0}, g={x1,y1,z0}, h={x0,y1,z0};
        quad(a,b,c,d,side,side); quad(b,f,g,c,side,side); quad(f,e,h,g,side,side); quad(e,a,d,h,side,side);
        quad(d,c,g,h,top,top); quad(e,f,b,a,side,side);
        return this;
    }

    /** Box whose normals travel in the texture coordinate, as the land shader expects. */
    public Mesh slab(float cx, float cy, float cz, float sx, float sy, float sz, float[] c) {
        float x0 = cx-sx/2, x1 = cx+sx/2, y0 = cy-sy/2, y1 = cy+sy/2, z0 = cz-sz/2, z1 = cz+sz/2;
        vert(x0,y1,z1,c,0,0).vert(x1,y1,z1,c,0,0).vert(x1,y1,z0,c,0,0).vert(x0,y1,z1,c,0,0).vert(x1,y1,z0,c,0,0).vert(x0,y1,z0,c,0,0);
        for (int i = -1; i <= 1; i += 2) {
            float x = i < 0 ? x0 : x1, z = i < 0 ? z0 : z1;
            vert(x,y0,z0,c,i,0).vert(x,y0,z1,c,i,0).vert(x,y1,z1,c,i,0).vert(x,y0,z0,c,i,0).vert(x,y1,z1,c,i,0).vert(x,y1,z0,c,i,0);
            vert(x0,y0,z,c,0,i).vert(x1,y0,z,c,0,i).vert(x1,y1,z,c,0,i).vert(x0,y0,z,c,0,i).vert(x1,y1,z,c,0,i).vert(x0,y1,z,c,0,i);
        }
        return this;
    }

    private Mesh also;
    /** Draws a second mesh together with an already built one. */
    static Mesh join(Mesh built, Mesh open) { built.also = open.build(); return built; }

    /** Piece of an equirectangular sphere seen from inside. Angles in degrees, 0 is straight ahead. */
    public static Mesh sphere(float radius, float fromLon, float toLon, int nLon, int nLat) {
        Mesh m = new Mesh();
        float[] c = {1, 1, 1, 1};
        for (int i = 0; i < nLon; i++) for (int j = 0; j < nLat; j++) {
            int[][] k = {{i,j},{i+1,j},{i+1,j+1},{i,j},{i+1,j+1},{i,j+1}};
            for (int[] p : k) {
                float u = p[0] / (float) nLon, w = p[1] / (float) nLat;
                double lon = Math.toRadians(fromLon + (toLon - fromLon) * u), lat = Math.PI * (0.5 - w);
                m.vert((float) (radius*Math.cos(lat)*Math.sin(lon)), (float) (radius*Math.sin(lat)),
                        (float) (-radius*Math.cos(lat)*Math.cos(lon)), c, u, w);
            }
        }
        return m.build();
    }

    public Mesh build() {
        ByteBuffer b = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder());
        b.asFloatBuffer().put(v, 0, n);
        int[] id = new int[1];
        GLES20.glGenBuffers(1, id, 0);
        vbo = id[0];
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, n * 4, b, GLES20.GL_STATIC_DRAW);
        count = n / STRIDE;
        v = null;
        return this;
    }

    /** All programs bind position, colour and texture coordinate to attributes 0, 1 and 2. */
    public void draw() {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        GLES20.glEnableVertexAttribArray(2);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, STRIDE * 4, 0);
        GLES20.glVertexAttribPointer(1, 4, GLES20.GL_FLOAT, false, STRIDE * 4, 12);
        GLES20.glVertexAttribPointer(2, 2, GLES20.GL_FLOAT, false, STRIDE * 4, 28);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count);
        if (also != null) also.draw();
    }
}
