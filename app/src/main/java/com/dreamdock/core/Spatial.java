package com.dreamdock.core;

/** How loud and how dull each ear hears something, from its direction. */
public final class Spatial {
    private Spatial() {}

    /** azimuth in radians, 0 ahead, positive right. Returns {left, right, left treble cut dB, right treble cut dB}. */
    public static float[] ears(float azimuth) {
        float side = (float) Math.sin(azimuth), behind = Math.max(0, -(float) Math.cos(azimuth));
        double p = (side*.88f + 1)*Math.PI/4;
        float level = 1 - .15f*behind;
        float l = Math.min(1, (float) (Math.cos(p)*Math.sqrt(2)))*level, r = Math.min(1, (float) (Math.sin(p)*Math.sqrt(2)))*level;
        // The head shades high notes on the far side, and the ears themselves shade what is behind.
        return new float[]{l, r, 13*Math.max(0, side) + 5*behind, 13*Math.max(0, -side) + 5*behind};
    }
}
