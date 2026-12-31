package com.dreamdock.core;

import java.util.Locale;

public final class Video {
    /** How a frame is laid out. */
    public static final int FLAT = 0, FLAT_3D = 1, FULL_360 = 2, FULL_360_3D = 3, HALF_180_3D = 4;
    public static final String[] MODES = {"Flat screen", "3D screen", "360°", "360° 3D", "180° 3D"};

    public final String id, title;
    public final int durationMs, width, height;
    public volatile Object thumb;

    public Video(String id, String title, int durationMs, int width, int height) {
        this.id = id; this.title = title; this.durationMs = durationMs;
        this.width = width; this.height = height;
    }

    /** Best guess from the usual naming habits; the viewer can change it while watching. */
    public int guessMode() {
        String t = title.toLowerCase(Locale.ROOT);
        boolean sbs = t.matches(".*(^|[^a-z])(sbs|lr|3dh)([^a-z]|$).*");
        boolean tb = t.matches(".*(^|[^a-z])(tb|ou|3dv)([^a-z]|$).*");
        if (t.matches(".*(^|[^0-9])(vr)?180([^0-9p]|$).*")) return HALF_180_3D;
        if (t.matches(".*(^|[^0-9])360([^0-9p]|$).*") || t.contains("equirect")) return tb ? FULL_360_3D : FULL_360;
        return sbs ? FLAT_3D : FLAT;
    }

    public static String time(int ms) {
        int s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s/3600, s/60%60, s%60)
                : String.format(Locale.ROOT, "%d:%02d", s/60, s%60);
    }
}
