package com.dreamdock.core;

/** A possibly curved rectangle facing the viewer, placed by direction and distance. */
class Node {
    float yaw, pitch, dist;          // degrees right, degrees up, metres
    float width, height;             // metres
    float bend;                      // one over the radius, 0 is flat
    float radius = .05f;             // corner radius, metres
    float shown = 1, goal = 1;       // opacity now and wanted
    float fade = 1;                  // extra dimming that keeps it usable
    float outX, outY;                // metres outside the edges after a miss, for grabbing a border
    float lift;                      // moves towards the viewer, metres
    float hitU, hitV;                // 0..1 from the top left after a hit
    float reach;                     // distance to the surface, even beyond its edges
    float[] model = M.identity();

    /** Lifts the whole interface to where the viewer looks, for lying back or looking down. */
    static float[] base = {0, 0, 0, 1};
    private float yaw0, pitch0, dist0;

    void place(float yaw, float pitch, float dist) { this.yaw = yaw0 = yaw; this.pitch = pitch0 = pitch; this.dist = dist0 = dist; }

    /** Slides it nearer or further from where it was placed. Pitch stays within limits so nothing leaves view or overlaps. */
    void slide(float k, float low, float high) {
        double a = Math.toRadians(yaw0), p = Math.toRadians(pitch0);
        double x = Math.sin(a)*Math.cos(p)*dist0, y = Math.sin(p)*dist0, z = Math.cos(a)*Math.cos(p)*dist0*k;
        if (Math.abs(yaw0) > 40) x *= k;                     // panels at the side stay at the side
        dist = (float) Math.sqrt(x*x + y*y + z*z);
        float out = Math.abs(yaw0) > 40 && k < 1 ? Math.signum(yaw0)*(1/k - 1)*20 : 0;     // makes room for bigger icons
        yaw = (float) Math.toDegrees(Math.atan2(x, z)) + out;
        pitch = M.clamp((float) Math.toDegrees(Math.asin(y/dist)), low, high);
    }

    /** Offset in metres along the surface, used for bars attached to a window. */
    void update() { model = pose(0, 0); }

    float[] pose(float dx, float dy) {
        float[] q = M.qmul(base, M.qmul(M.yaw((float) -Math.toRadians(yaw)), M.q(1, 0, 0, (float) Math.toRadians(pitch))));
        float z = 0, turn = 0;
        if (bend > .001f) { turn = dx*bend; z = (1 - (float) Math.cos(turn))/bend; dx = (float) Math.sin(turn)/bend; }
        float[] at = M.rotate(q, dx, dy, z - dist + lift);
        return M.pose(turn == 0 ? q : M.qmul(q, M.yaw(-turn)), at);
    }

    /** Distance along the ray, or -1. Sets hitU and hitV. */
    float hit(float[] o, float[] d) {
        float[] m = model;
        float ox = o[0]-m[12], oy = o[1]-m[13], oz = o[2]-m[14];
        float lx = ox*m[0]+oy*m[1]+oz*m[2], ly = ox*m[4]+oy*m[5]+oz*m[6], lz = ox*m[8]+oy*m[9]+oz*m[10];
        float dx = d[0]*m[0]+d[1]*m[1]+d[2]*m[2], dy = d[0]*m[4]+d[1]*m[5]+d[2]*m[6], dz = d[0]*m[8]+d[1]*m[9]+d[2]*m[10];
        float t, s;
        outX = outY = 1;
        if (bend > .001f) {
            float r = 1/bend, cz = lz - r, a = dx*dx + dz*dz, b = lx*dx + cz*dz, c = lx*lx + cz*cz - r*r, q = b*b - a*c;
            if (q < 0 || a < 1e-8f) return -1;
            t = (-b + (float) Math.sqrt(q))/a;
            float x = lx + dx*t, z = lz + dz*t;
            if (z > r) return -1;                                // the half behind the viewer
            s = (float) Math.atan2(x, r - z)*r;
        } else {
            if (dz > -1e-4f) return -1;
            t = -lz/dz;
            s = lx + dx*t;
        }
        if (t <= 0) return -1;
        hitU = s/width + .5f;
        hitV = .5f - (ly + dy*t)/height;
        outX = (Math.abs(hitU - .5f) - .5f)*width;
        outY = (Math.abs(hitV - .5f) - .5f)*height;
        reach = t;
        return hitU < 0 || hitV < 0 || hitU > 1 || hitV > 1 ? -1 : t;
    }

    boolean visible() { return shown > .02f; }

    void animate(float dt) { shown += (goal - shown)*Math.min(1, dt*12); if (Math.abs(goal-shown) < .004f) shown = goal; }
}
