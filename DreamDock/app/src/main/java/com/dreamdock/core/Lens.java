package com.dreamdock.core;

/** Lens model of the headset, using the same conventions as the Google Cardboard SDK. */
public final class Lens {
    public final float k1, k2, k3, separation, screenToLens, maxTan;
    public final float screenW, screenH;      // metres, landscape

    public Lens(boolean model2017, float separationMm, float screenW, float screenH) {
        // Google's own coefficients for each headset (googlevr/cardboard issue 17).
        k1 = model2017 ? 0.4331f : 0.385f;
        k2 = model2017 ? -0.0856f : 0.593f;
        k3 = model2017 ? 1.4535f : 0f;
        separation = separationMm / 1000f;
        screenToLens = 0.0393f;
        maxTan = (float) Math.tan(Math.toRadians(model2017 ? 51 : 48));
        this.screenW = screenW;
        this.screenH = screenH;
    }

    /** Tangent on the screen side of the lens to the tangent the eye sees. */
    public float distort(float r) {
        float r2 = r * r;
        return r * (1 + r2 * (k1 + r2 * (k2 + r2 * k3)));
    }

    public float undistort(float seen) {
        float lo = 0, hi = Math.max(seen, 0);
        for (int i = 0; i < 28; i++) {
            float mid = (lo + hi) / 2;
            if (distort(mid) < seen) lo = mid; else hi = mid;
        }
        return (lo + hi) / 2;
    }

    /** Field of view tangents {left, right, bottom, top} for eye 0 (left) or 1 (right). */
    public float[] tangents(int eye) {
        float inner = limit(separation / 2);
        float outer = limit((screenW - separation) / 2);
        float v = limit(screenH / 2);
        return eye == 0 ? new float[]{outer, inner, v, v} : new float[]{inner, outer, v, v};
    }

    private float limit(float metres) {
        return Math.min(maxTan, distort(Math.max(0.005f, metres) / screenToLens));
    }

    /** Grid of (x, y, u, v): where on the whole screen each point of an eye image has to go. */
    public float[] mesh(int eye, int n) {
        float[] t = tangents(eye), out = new float[(n + 1) * (n + 1) * 4];
        float cx = (eye == 0 ? -1 : 1) * separation / 2;
        int o = 0;
        for (int j = 0; j <= n; j++) for (int i = 0; i <= n; i++) {
            float u = i / (float) n, v = j / (float) n;
            float x = -t[0] + u * (t[0] + t[1]), y = -t[2] + v * (t[2] + t[3]);
            float seen = (float) Math.hypot(x, y);
            float s = seen < 1e-5f ? 1 : undistort(seen) / seen;
            out[o++] = (cx + x * s * screenToLens) / (screenW / 2);
            out[o++] = y * s * screenToLens / (screenH / 2);
            out[o++] = u;
            out[o++] = v;
        }
        return out;
    }
}
