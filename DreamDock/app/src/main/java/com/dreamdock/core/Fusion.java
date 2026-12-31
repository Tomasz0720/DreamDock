package com.dreamdock.core;

/**
 * Head rotation that can't jump. Turning comes from the gyroscope alone; the phone's own fused reading is only
 * used to keep "down" pointing down. Its heading is ignored, because phones sometimes correct it in one step,
 * which would throw the whole room to the side.
 */
public final class Fusion {
    private float[] q;                           // device-to-world, Android axes (Z up)
    private long last;

    public void reset() { q = null; last = 0; }
    public float[] rotation() { return q; }

    /** Turn rate in rad/s around the device axes. */
    public void gyro(float x, float y, float z, long nanos) {
        float dt = (nanos - last)/1e9f;
        boolean first = last == 0;
        last = nanos;
        if (Float.isNaN(x + y + z)) return;
        if (q == null || first || dt <= 0 || dt > .25f) return;
        q = unit(M.qmul(q, M.fromRotationVector(x*dt, y*dt, z*dt)));
    }

    /** The phone's own estimate, device-to-world. */
    public void reference(float[] r) {
        if (!(r[0]*r[0] + r[1]*r[1] + r[2]*r[2] + r[3]*r[3] > .5f)) return;      // also catches unusable readings
        if (q == null) { q = unit(r); return; }
        float[] down = M.rotate(M.qconj(r), 0, 0, 1), up = M.rotate(q, down[0], down[1], down[2]);
        // Rotating around a level axis fixes tilt and leaves the heading alone.
        float ax = up[1], ay = -up[0], s = (float) Math.sqrt(ax*ax + ay*ay);
        if (s < 1e-5f) return;
        float angle = (float) Math.atan2(s, up[2]), step = angle > .35f ? angle : angle*.02f;
        q = unit(M.qmul(M.q(ax/s, ay/s, 0, step), q));
    }

    private static float[] unit(float[] a) {
        float n = (float) Math.sqrt(a[0]*a[0] + a[1]*a[1] + a[2]*a[2] + a[3]*a[3]);
        return new float[]{a[0]/n, a[1]/n, a[2]/n, a[3]/n};
    }
}
