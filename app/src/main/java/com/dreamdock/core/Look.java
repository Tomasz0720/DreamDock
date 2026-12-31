package com.dreamdock.core;

/** Everything the user can customise in VR. Saved as it changes. */
public final class Look {
    public static final int LAKE = 0, DUNES = 1, NORTH = 2, ORBIT = 3, STUDIO = 4, PHOTO = 5;
    public static final String[] PLACES = {"Lakeside", "Dunes", "North", "Orbit", "Studio", "Your photo"};
    static final float[] DEFAULT_TIME = {.66f, .30f, 1f, 1f, .5f, .5f};
    public static final int[] ACCENTS = {0xFF5AA9FF, 0xFFB08CFF, 0xFFFF7FA8, 0xFFFF9F5A, 0xFF6BD9A0, 0xFFFFFFFF};

    /** Where values are kept between sessions. */
    public interface Store { float get(String key, float otherwise); void set(String key, float value); }

    private final Store store;
    int place, accent;
    float[] time = new float[PLACES.length];
    float light, glass, curve, sounds, near, text, screen, page;
    /** Brightness of everything, and of web pages on top of that. */
    static final float DIMMEST = .2f;
    boolean motion, widgets, beam, dimApps, spatial, desktop, dark;

    Look(Store s) {
        store = s;
        place = (int) s.get("place", LAKE);
        if (place < 0 || place >= PLACES.length) place = LAKE;
        for (int i = 0; i < time.length; i++) time[i] = s.get("time" + i, DEFAULT_TIME[i]);
        light = s.get("light", 1);
        glass = s.get("glass", .35f);
        curve = s.get("curve", .6f);
        accent = (int) M.clamp(s.get("accent", 0), 0, ACCENTS.length - 1);
        motion = s.get("motion", 1) > .5f;
        widgets = s.get("widgets", 1) > .5f;
        beam = s.get("beam", 1) > .5f;
        dimApps = s.get("dimApps", 1) > .5f;
        spatial = s.get("spatial", 1) > .5f;
        sounds = s.get("sounds", .6f);
        near = s.get("near", 1);
        text = s.get("text", 1.25f);
        desktop = s.get("desktop", 1) > .5f;
        screen = M.clamp(s.get("screen", 1), DIMMEST, 1);
        page = M.clamp(s.get("page", .85f), DIMMEST, 1);
        dark = s.get("dark", 0) > .5f;
    }

    int accentColor() { return ACCENTS[accent]; }
    float time() { return time[place]; }

    void save() {
        store.set("place", place); store.set("light", light); store.set("glass", glass); store.set("curve", curve);
        store.set("accent", accent); store.set("motion", motion ? 1 : 0); store.set("widgets", widgets ? 1 : 0); store.set("beam", beam ? 1 : 0); store.set("dimApps", dimApps ? 1 : 0); store.set("spatial", spatial ? 1 : 0); store.set("sounds", sounds); store.set("near", near); store.set("text", text); store.set("desktop", desktop ? 1 : 0); store.set("screen", screen); store.set("page", page); store.set("dark", dark ? 1 : 0);
        for (int i = 0; i < time.length; i++) store.set("time" + i, time[i]);
    }

    float get(String k, float d) { float v = store.get(k, d); return Float.isNaN(v) ? d : v; }
    void set(String k, float v) { store.set(k, v); }
}
