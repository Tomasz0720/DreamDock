package com.dreamdock.core;

/** A game controller. The phone fills in the state from its own thread; the VR side turns it into pointer actions. */
public final class Pad {
    public static final int A = 1, B = 2, X = 4, Y = 8, LB = 16, RB = 32, MENU = 64, VIEW = 128, L3 = 256, R3 = 512;

    public volatile float lx, ly, rx, ry, hatX, hatY;
    public volatile int buttons;
    /** Set by the phone when the controller is used or goes away. */
    public volatile boolean touched, gone;

    float moveX, moveY;                          // left stick after the dead zone, -1..1
    boolean keyboard, volume, both;
    int step;                                    // -1 or 1 for the shoulder buttons
    private int last;
    private float lastHatX, lastHatY;

    public void clear() { lx = ly = rx = ry = hatX = hatY = 0; buttons = 0; }

    static float shape(float v) {
        float a = Math.abs(v);
        if (a < .14f) return 0;
        a = (a - .14f)/.86f;
        return Math.signum(v)*(a*.35f + a*a*a*.65f);
    }

    void apply(Pointer p, float dt) {
        int b = buttons, down = b & ~last;
        both = (b & (L3 | R3)) == (L3 | R3) && (last & (L3 | R3)) != (L3 | R3);
        last = b;
        p.clear();
        p.connected = p.pad = true;
        p.held = (b & A) != 0;
        p.clicked = (down & A) != 0;
        p.back = (down & B) != 0;
        p.home = (down & MENU) != 0;
        p.recentering = (down & VIEW) != 0;
        keyboard = (down & X) != 0;
        volume = (down & Y) != 0;
        step = (down & RB) != 0 ? 1 : (down & LB) != 0 ? -1 : 0;
        moveX = shape(lx); moveY = shape(ly);
        float sx = shape(rx), sy = shape(ry);
        p.slideX = -sx*dt*1.7f; p.slideY = -sy*dt*1.7f;
        p.touching = sx != 0 || sy != 0;
        float hx = hatX, hy = hatY;
        if (hx != 0 && lastHatX == 0) p.swipeX = Math.signum(hx);
        if (hy != 0 && lastHatY == 0) p.volume = hy < 0 ? 1 : -1;
        lastHatX = hx; lastHatY = hy;
    }
}
