package com.dreamdock;

import android.view.Surface;

/** Runs inside a process that Shizuku starts with adb-level rights. */
interface IShell {
    void destroy() = 16777114;
    /** Shows an app on a new display that draws into the surface. Returns the display, or a negative number. */
    int open(in Surface surface, int width, int height, int dpi, String component) = 1;
    String problem() = 2;
    oneway void touch(int display, int action, float x, float y, long down) = 3;
    oneway void scroll(int display, float x, float y, float h, float v) = 4;
    oneway void key(int display, int code) = 5;
    oneway void text(int display, String text) = 6;
    void close(int display) = 8;
}
