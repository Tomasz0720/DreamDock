package com.dreamdock.core;

/** Turns raw controller packets into a recentred pose, button edges and swipes. */
public final class Pointer {
    private static final float RECENTER_HOLD = 0.6f;

    public float[] rotation = {0, 0, 0, 1};
    public boolean connected;
    public boolean clicked, held, back, home, recentering;
    public int volume;
    public float swipeX, swipeY;
    /** Finger movement on the touchpad this frame, in pad widths. */
    public float slideX, slideY;
    public boolean touching;
    public float touchX = 0.5f, touchY = 0.5f;
    public int buttons;

    public boolean invertYaw, invertPitch;

    /** True while a game controller does the pointing instead of the remote. */
    public boolean pad;
    /** Heading that "straight ahead" gets, so the beam from a hand at one side meets the middle. */
    float ahead;
    /** How this person holds the remote, found by calibrating. */
    float[] grip = {0, 0, 0, 1};
    /** The remote started sending and has not been pointed ahead on purpose yet. */
    boolean guessing;

    private final Steady steady = new Steady(16, 90);
    private float[] raw = {0, 0, 0, 1}, before;
    private float yawOffset;
    private boolean aligned;
    private int last;
    /** App and Home are held together. */
    public boolean gather;
    /** App held while a volume button was pressed: down takes a picture, up starts or stops a video. */
    public boolean snap, film;
    private float bothHeld, appHeld;
    private boolean combo;
    private float homeHeld;
    private float startX, startY, startT, endX, endY;
    private boolean wasTouching, clickedDuringTouch;

    /** Makes wherever the controller points now "straight ahead". */
    public void align() { aligned = false; }

    /** The room turned by this much; the remote turns along. */
    void turn(float by) { yawOffset += by; steady.reset(); }

    /** Whatever the remote does right now becomes the given rotation. */
    void calibrate(float[] target) {
        yawOffset = -M.headingOf(raw);
        grip = M.qmul(M.qconj(M.qmul(M.yaw(yawOffset), raw)), target);
        aligned = true; guessing = false;
        rotation = target;
        steady.reset();
    }

    void clear() {
        clicked = held = back = home = recentering = touching = gather = snap = film = false;
        volume = buttons = 0;
        swipeX = swipeY = slideX = slideY = 0;
    }

    /** p is the newest packet, or null when the controller is not sending. */
    public void update(ControllerPacket p, float dt) {
        clicked = back = home = recentering = gather = snap = film = false;
        volume = 0;
        swipeX = swipeY = slideX = slideY = 0;
        connected = p != null;
        pad = false;
        if (p == null) {
            last = 0; combo = false; bothHeld = appHeld = 0; held = false; homeHeld = 0; wasTouching = touching = false; aligned = false; buttons = 0;
            return;
        }
        int pressed = p.buttons & ~last, released = last & ~p.buttons;
        boolean app = p.down(ControllerPacket.APP), homeDown = p.down(ControllerPacket.HOME);
        if (app && homeDown) { combo = true; bothHeld += dt; gather = bothHeld > .35f; } else bothHeld = 0;
        if (app) appHeld += dt;
        if (homeDown && !combo) {
            homeHeld += dt;
            // Keeps following until release, so the pose at the moment of letting go counts.
            if (homeHeld >= RECENTER_HOLD) { recentering = true; aligned = false; guessing = false; }
        }
        if ((released & ControllerPacket.HOME) != 0) {
            home = homeHeld < RECENTER_HOLD && !combo;
            homeHeld = 0;
        }
        held = p.down(ControllerPacket.CLICK);
        clicked = (pressed & ControllerPacket.CLICK) != 0;
        // On release, so that pressing Home as well can still turn it into something else.
        if ((released & ControllerPacket.APP) != 0) { back = !combo && appHeld < .8f; appHeld = 0; }
        if ((pressed & ControllerPacket.VOL_UP) != 0) volume = 1;
        if ((pressed & ControllerPacket.VOL_DOWN) != 0) volume = -1;
        if (app && volume != 0) { snap = volume < 0; film = volume > 0; volume = 0; combo = true; }
        if (!app && !homeDown) combo = false;
        last = buttons = p.buttons;

        raw = M.fromRotationVector(p.ox, p.oy, p.oz);
        float[] body = M.qmul(raw, grip);
        if (!aligned) {
            yawOffset = (invertYaw ? -ahead : ahead) - M.headingOf(body);
            aligned = true;
            guessing = homeHeld < RECENTER_HOLD;
            steady.reset();
        }
        float[] q = M.qmul(M.yaw(yawOffset), body);
        // Mirroring a rotation across a plane negates the two components lying in that plane.
        if (invertYaw) q = new float[]{q[0], -q[1], -q[2], q[3]};
        if (invertPitch) q = new float[]{-q[0], q[1], -q[2], q[3]};
        float speed = before == null || dt <= 0 ? 0 : Steady.angle(before, q)/dt;
        before = q;
        rotation = steady.follow(q, speed, dt);

        touching = p.touching;
        if (touching) {
            touchX = p.touchX; touchY = p.touchY;
            if (!wasTouching) { startX = touchX; startY = touchY; startT = 0; clickedDuringTouch = false; }
            else { slideX = touchX - endX; slideY = touchY - endY; }
            startT += dt;
            endX = touchX; endY = touchY;
            if (p.down(ControllerPacket.CLICK)) clickedDuringTouch = true;
        } else if (wasTouching && !clickedDuringTouch && startT < 0.6f) {
            float dx = endX - startX, dy = endY - startY;
            if (Math.abs(dx) > 0.3f && Math.abs(dx) > Math.abs(dy)) swipeX = Math.signum(dx);
            else if (Math.abs(dy) > 0.3f) swipeY = Math.signum(dy);
        }
        wasTouching = touching;
    }
}
