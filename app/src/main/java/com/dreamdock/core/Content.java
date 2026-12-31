package com.dreamdock.core;

/** Something live inside a window: a web page, an Android app, a computer or a video. */
public interface Content {
    int DOWN = 0, MOVE = 1, UP = 2;
    int BACKSPACE = 1, ENTER = 2, TAB = 3, ESCAPE = 4, LEFT = 5, RIGHT = 6, UP_KEY = 7, DOWN_KEY = 8;

    // GL thread, once per frame before texture() is used
    void latch();
    int texture();
    /** True for a GL_TEXTURE_EXTERNAL_OES texture. */
    boolean external();
    float[] matrix();

    /** Picture size in pixels; may change while running. */
    int width();
    int height();
    /** Part of the texture in use, from its top left: width and height, 0..1. */
    default float[] used() { return new float[]{1, 1}; }

    String title();
    /** Shown over the window while there is no picture yet, or when something went wrong. Null when all is well. */
    String message();

    /** Position runs from 0,0 at the top left to 1,1. */
    void pointer(int action, float u, float v);
    void rightClick(float u, float v);
    /** Positive dy moves towards the end of the page. In screen heights. */
    void scroll(float u, float v, float dx, float dy);
    void text(String s);
    void key(int key);
    /** Returns false when there is nothing to go back to. */
    boolean back();
    /** Changes the layout, never the size of an Android display while it is in use. */
    void resize(int w, int h);
    /** True once after the user picked a text field. */
    boolean takeKeyboardRequest();
    void close();
    /** Where the window is, in radians to the right of where the viewer looks. */
    default void hear(float azimuth, boolean spatial) { }
    /** Whether this window can be silenced by itself. */
    default boolean canMute() { return false; }
    default boolean muted() { return false; }
    default void mute(boolean on) { }

    int CUT = 0, COPY = 1, PASTE = 2, ALL = 3;
    /** Text is selected, or a text field was held, so {@link #edit} is useful. */
    default boolean selecting() { return false; }
    default void edit(int what) { }

    interface Web extends Content {
        String url();
        void open(String address);
        void reload();
        void forward();
        /** Size of the page's text in percent. */
        void textSize(int percent);
        /** Asks sites for their computer layout instead of the one for phones and tablets. */
        void desktop(boolean on);
        boolean isDesktop();
        /** Turns light pages dark where the phone can. */
        void dark(boolean on);
        /** Open tabs as {title, address}, and which one is in front. */
        String[][] tabs();
        int tab();
        /** False when there are too many already. */
        boolean newTab(String address);
        void selectTab(int i);
        void closeTab(int i);
    }

    interface Movie extends Content {
        boolean ready();
        boolean playing();
        int position();
        int duration();
        void toggle();
        void seek(int ms);
    }
}
