package com.dreamdock.core;

/** Small quaternion (x,y,z,w) and column-major 4x4 matrix helpers. No Android dependencies. */
public final class M {
    private M() {}

    public static float[] identity() { return new float[]{1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1}; }

    public static float[] mul(float[] a, float[] b) {
        float[] r = new float[16];
        for (int c = 0; c < 4; c++) for (int i = 0; i < 4; i++)
            r[c*4+i] = a[i]*b[c*4] + a[4+i]*b[c*4+1] + a[8+i]*b[c*4+2] + a[12+i]*b[c*4+3];
        return r;
    }

    public static float[] translate(float x, float y, float z) {
        float[] m = identity(); m[12] = x; m[13] = y; m[14] = z; return m;
    }

    public static float[] scale(float x, float y, float z) {
        float[] m = identity(); m[0] = x; m[5] = y; m[10] = z; return m;
    }

    /** Rigid transform from a rotation and a position. */
    public static float[] pose(float[] q, float[] p) {
        float x=q[0], y=q[1], z=q[2], w=q[3];
        return new float[]{
            1-2*(y*y+z*z), 2*(x*y+z*w), 2*(x*z-y*w), 0,
            2*(x*y-z*w), 1-2*(x*x+z*z), 2*(y*z+x*w), 0,
            2*(x*z+y*w), 2*(y*z-x*w), 1-2*(x*x+y*y), 0,
            p[0], p[1], p[2], 1};
    }

    /** Inverse of a rotation + translation matrix. */
    public static float[] rigidInverse(float[] m) {
        float[] r = identity();
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) r[i*4+j] = m[j*4+i];
        for (int j = 0; j < 3; j++) r[12+j] = -(r[j]*m[12] + r[4+j]*m[13] + r[8+j]*m[14]);
        return r;
    }

    /** Off-axis projection; arguments are the tangents of the half angles (all positive). */
    public static float[] frustum(float l, float r, float b, float t, float n, float f) {
        float[] m = new float[16];
        m[0] = 2/(l+r); m[5] = 2/(b+t);
        m[8] = (r-l)/(l+r); m[9] = (t-b)/(b+t);
        m[10] = -(f+n)/(f-n); m[11] = -1; m[14] = -2*f*n/(f-n);
        return m;
    }

    public static float[] q(float ax, float ay, float az, float rad) {
        float s = (float) Math.sin(rad/2);
        return new float[]{ax*s, ay*s, az*s, (float) Math.cos(rad/2)};
    }

    public static float[] yaw(float rad) { return q(0, 1, 0, rad); }

    public static float[] qmul(float[] a, float[] b) {
        return new float[]{
            a[3]*b[0]+a[0]*b[3]+a[1]*b[2]-a[2]*b[1],
            a[3]*b[1]-a[0]*b[2]+a[1]*b[3]+a[2]*b[0],
            a[3]*b[2]+a[0]*b[1]-a[1]*b[0]+a[2]*b[3],
            a[3]*b[3]-a[0]*b[0]-a[1]*b[1]-a[2]*b[2]};
    }

    public static float[] qconj(float[] a) { return new float[]{-a[0], -a[1], -a[2], a[3]}; }

    /** Rotation vector (axis times angle) to quaternion. */
    public static float[] fromRotationVector(float x, float y, float z) {
        float a = (float) Math.sqrt(x*x + y*y + z*z);
        return a < 1e-7f ? new float[]{0,0,0,1} : q(x/a, y/a, z/a, a);
    }

    public static float[] rotate(float[] q, float x, float y, float z) {
        float tx = 2*(q[1]*z-q[2]*y), ty = 2*(q[2]*x-q[0]*z), tz = 2*(q[0]*y-q[1]*x);
        return new float[]{
            x+q[3]*tx+q[1]*tz-q[2]*ty, y+q[3]*ty+q[2]*tx-q[0]*tz, z+q[3]*tz+q[0]*ty-q[1]*tx};
    }

    /** Heading of the -Z axis, positive to the left (same sign as {@link #yaw}). */
    public static float headingOf(float[] q) {
        float[] f = rotate(q, 0, 0, -1);
        if (Math.abs(f[1]) > 0.95f) {           // looking almost straight up or down: use the top edge
            float[] u = rotate(q, 0, 1, 0);
            float s = f[1] < 0 ? 1 : -1;
            return (float) Math.atan2(-u[0]*s, -u[2]*s);
        }
        return (float) Math.atan2(-f[0], -f[2]);
    }

    public static float wrap(float a) {
        while (a > Math.PI) a -= 2*Math.PI;
        while (a < -Math.PI) a += 2*Math.PI;
        return a;
    }

    public static float clamp(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }
}
