package com.dreamdock.core;

/** Takes the tremble out of a rotation without making quick movements lag. */
public final class Steady {
    private final float calm, quick;
    private float[] q;

    /** calm: how fast it follows at rest, per second. quick: extra per rad/s of movement. */
    public Steady(float calm, float quick) { this.calm = calm; this.quick = quick; }

    public void reset() { q = null; }

    public float[] follow(float[] to, float speed, float dt) {
        if (q == null) return q = to;
        float dot = q[0]*to[0] + q[1]*to[1] + q[2]*to[2] + q[3]*to[3], sign = dot < 0 ? -1 : 1;
        float k = 1 - (float) Math.exp(-dt*(calm + quick*Math.abs(speed)));
        float[] r = new float[4];
        float n = 0;
        for (int i = 0; i < 4; i++) { r[i] = q[i] + (to[i]*sign - q[i])*k; n += r[i]*r[i]; }
        n = (float) Math.sqrt(n);
        for (int i = 0; i < 4; i++) r[i] /= n;
        return q = r;
    }

    static float angle(float[] a, float[] b) {
        float[] d = M.qmul(M.qconj(a), b);
        return 2*(float) Math.atan2(Math.sqrt(d[0]*d[0] + d[1]*d[1] + d[2]*d[2]), Math.abs(d[3]));
    }
}
