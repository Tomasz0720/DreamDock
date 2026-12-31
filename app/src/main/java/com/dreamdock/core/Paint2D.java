package com.dreamdock.core;

/** Minimal 2D drawing surface for panels, implemented with Canvas on the phone. */
public interface Paint2D {
    int LEFT = 0, CENTER = 1, RIGHT = 2;
    void clear();
    void round(float x, float y, float w, float h, float r, int argb);
    /** Rounded rectangle with a top-to-bottom gradient. */
    void grad(float x, float y, float w, float h, float r, int top, int bottom);
    void circle(float x, float y, float r, int argb);
    void ring(float x, float y, float r, float width, int argb);
    /** Open line with round ends and joins. */
    void line(float width, int argb, float... xy);
    void poly(int argb, float... xy);
    /** y is the baseline. Text longer than maxW is ended with an ellipsis. */
    void text(String s, float x, float y, float size, int argb, boolean bold, int align, float maxW);
    float measure(String s, float size, boolean bold);
    void image(Object image, float x, float y, float w, float h, float r);
    /** Uploads into the texture that is currently bound to GL_TEXTURE_2D. */
    void upload();
}
