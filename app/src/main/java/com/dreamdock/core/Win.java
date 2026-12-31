package com.dreamdock.core;

/** One floating window: a live picture or a panel, with a handle below and optional controls. */
final class Win {
    static final int WEB = 0, APP = 1, COMPUTER = 2, MOVIE = 3, PANEL = 4;
    private static final float GAP = .035f;

    final int kind;
    final String key;                // remembers size and distance under this name
    Content content;                 // replaced when an app reopens in another size
    final Panel panel;
    final Node body;
    Panel handle, bar, cover, card;
    Apps.Recents recents;            // over the page while choosing an earlier one
    float[] real;                    // yaw, pitch, distance, width and height to go back to after the overview
    private boolean leaving;
    private float back;
    float yawGoal, barAbove;
    float barShown = 1, rise;        // rise: pointed at in the overview
    boolean closing, theatre, tall;
    int preset;                      // last of the ready-made sizes used
    int mode;                        // video layout

    Win(int kind, String key, Content content, Panel panel) {
        this.kind = kind; this.key = key; this.content = content; this.panel = panel;
        body = panel != null ? panel : new Node();
        body.shown = 0;
        body.radius = panel != null ? .06f : .035f;
    }

    boolean freeShape() { return kind == WEB; }
    boolean hasSizes() { return kind == WEB || kind == APP; }

    float aspect() {
        float a = content.width()/(float) Math.max(1, content.height());
        if (mode == Video.FLAT_3D && a > 2.6f) a /= 2;
        return a;
    }

    /** Glides to a place in the overview, bottom edge at the given height. */
    void toSlot(float yaw, float low, float dist, float boxW, float boxH, float dt) {
        if (real == null) real = new float[]{yawGoal, body.pitch, body.dist, body.width, body.height};
        leaving = false;
        float w = real[3], h = content != null && !freeShape() ? w/aspect() : real[4], s = Math.min(boxW/w, boxH/h);
        yawGoal = yaw;
        glide(low + (float) Math.toDegrees(Math.atan(h*s/2/dist)), dist, w*s, h*s, Math.min(1, dt*9));
    }
    private void glide(float pitch, float dist, float w, float h, float k) {
        body.pitch += (pitch - body.pitch)*k; body.dist += (dist - body.dist)*k;
        body.width += (w - body.width)*k; body.height += (h - body.height)*k;
    }
    void leaveSlot() { if (real != null && !leaving) { yawGoal = real[0]; leaving = true; back = .6f; } }
    /** Ends the way back at once, before anything measures or changes this window. */
    void settle() { if (real != null) { leaveSlot(); glide(real[1], real[2], real[3], real[4], 1); real = null; leaving = false; } }
    float angle() { return real != null ? real[3]/2/real[2] : body.width/2/body.dist; }

    void layout(float curve, float dt) {
        if (leaving) { if ((back -= dt) <= 0) settle(); else glide(real[1], real[2], real[3], real[4], Math.min(1, dt*10)); }
        if (Math.abs(M.wrap((float) Math.toRadians(yawGoal - body.yaw))) > .001f) body.yaw += Math.toDegrees(M.wrap((float) Math.toRadians(yawGoal - body.yaw)))*Math.min(1, dt*9);
        if (content != null && !freeShape()) body.height = body.width/aspect();
        body.bend = curve <= .02f ? 0 : curve/body.dist;
        body.lift = -.16f*(1 - body.shown) + .06f*rise;
        body.update();
        for (Panel p : new Panel[]{handle, bar, cover, recents}) if (p != null) scale(p);
        if (handle != null) under(handle, -(body.height/2 + (bar != null && barAbove == 0 ? bar.height + GAP : 0) + GAP + handle.height/2));
        if (bar != null) under(bar, barAbove > 0 ? body.height/2 + GAP + bar.height/2 : -(body.height/2 + GAP + bar.height/2));
        if (cover != null) under(cover, 0);
        if (recents != null) under(recents, 0);
    }

    /** Same apparent size however far away the window is. */
    private void scale(Panel p) {
        if (p.natural == 0) { p.natural = p.width; p.naturalRadius = p.radius; }
        p.width = p.natural*body.dist/2.1f; p.height = p.width*p.h/p.w;
        p.radius = p.naturalRadius*body.dist/2.1f;
    }

    private void under(Panel p, float dy) {
        p.dist = body.dist;
        p.bend = 0;
        p.lift = body.lift + .02f;
        p.yaw = body.yaw; p.pitch = body.pitch;
        p.model = body.pose(0, dy);
        // step slightly towards the viewer so attached bars float in front of the window
        for (int i = 0; i < 3; i++) p.model[12+i] += p.model[8+i]*.02f;
    }
}
