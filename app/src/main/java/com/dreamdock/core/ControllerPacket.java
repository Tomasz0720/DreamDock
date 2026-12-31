package com.dreamdock.core;

/**
 * One 20-byte notification from the Daydream controller.
 * Fields are packed most significant bit first: 9 bit time, 5 bit sequence, nine signed 13 bit
 * sensor values, two 8 bit touch coordinates, five button bits.
 * Bit layout as documented by the community (mrdoob/daydream-controller.js).
 */
public final class ControllerPacket {
    public static final int CLICK = 1, HOME = 2, APP = 4, VOL_DOWN = 8, VOL_UP = 16;

    /** Orientation as a rotation vector, radians. */
    public final float ox, oy, oz;
    /** Touch position, 0..1 from the top left. Only meaningful while touching. */
    public final float touchX, touchY;
    public final boolean touching;
    public final int buttons;

    private ControllerPacket(byte[] d) {
        float k = (float) (2 * Math.PI / 4095);
        ox = signed(d, 14) * k;
        oy = signed(d, 27) * k;
        oz = signed(d, 40) * k;
        int tx = bits(d, 131, 8), ty = bits(d, 139, 8);
        touchX = tx / 255f;
        touchY = ty / 255f;
        touching = tx > 0 && ty > 0;
        buttons = d[18] & 0x1f;
    }

    /** Returns null for anything too short to be a state packet. */
    public static ControllerPacket parse(byte[] d) {
        return d == null || d.length < 19 ? null : new ControllerPacket(d);
    }

    public boolean down(int button) { return (buttons & button) != 0; }

    static int bits(byte[] d, int start, int count) {
        int v = 0;
        for (int i = start; i < start + count; i++) v = v << 1 | (d[i >> 3] >> (7 - (i & 7)) & 1);
        return v;
    }

    private static int signed(byte[] d, int start) { return bits(d, start, 13) << 19 >> 19; }
}
