package com.dreamdock.core;

/** Line icons drawn with a few strokes. */
final class Glyph {
    static final int GRID = 0, KEYS = 1, PLACE = 2, TUNE = 3, FILM = 4, GLOBE = 5, SCREEN = 6, LANTERN = 7, CLOSE = 8, RESIZE = 9, BACK = 10,
            FORWARD = 11, RELOAD = 12, PIN = 13, PLAY = 14, PAUSE = 15, NEXT = 16, PREV = 17, EXIT = 18, PHONE = 19, SHAPE = 20, SHIFT = 21, ERASE = 22,
            SKIP_BACK = 23, SKIP_ON = 24, BELL = 25, LAYOUT = 26, TRASH = 27, CENTRE = 28, SOUND = 29, REMOTE = 30, PAD = 31, CAMERA = 32, MUTED = 33, MIC = 34, SUN = 35, PLUS = 36, CLOCK = 37, DEPTH = 38;

    private Glyph() {}

    /** s is half the height of the icon. */
    static void draw(Paint2D p, int g, float x, float y, float s, int c) {
        float w = s * .17f;
        switch (g) {
            case GRID: for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) p.round(x+i*s*.46f-s*.32f, y+j*s*.46f-s*.32f, s*.64f, s*.64f, s*.2f, c); break;
            case KEYS:
                box(p, x, y, s*1.15f, s*.75f, s*.24f, w, c);
                for (int i = -2; i <= 2; i++) { p.circle(x+i*s*.38f, y-s*.28f, w*.62f, c); p.circle(x+i*s*.38f, y+s*.02f, w*.62f, c); }
                p.line(w, c, x-s*.45f, y+s*.36f, x+s*.45f, y+s*.36f); break;
            case PLACE:
                p.circle(x+s*.5f, y-s*.5f, s*.24f, c);
                p.line(w, c, x-s, y+s*.72f, x-s*.28f, y-s*.5f, x+s*.2f, y+s*.28f);
                p.line(w, c, x-s*.02f, y+s*.02f, x+s*.35f, y-s*.12f, x+s, y+s*.72f, x-s, y+s*.72f); break;
            case TUNE:
                float[] at = {.35f, -.4f, .15f};
                for (int i = 0; i < 3; i++) { float h = y+(i-1)*s*.62f; p.line(w, c, x-s*.9f, h, x+s*.9f, h); p.circle(x+at[i]*s, h, s*.23f, c); } break;
            case FILM: box(p, x, y, s, s*.76f, s*.22f, w, c); p.poly(c, x-s*.22f, y-s*.34f, x-s*.22f, y+s*.34f, x+s*.38f, y); break;
            case GLOBE:
                p.ring(x, y, s*.9f, w, c); p.line(w*.85f, c, x-s*.9f, y, x+s*.9f, y);
                float[] arc = new float[34];
                for (int k = -1; k <= 1; k += 2) { for (int i = 0; i <= 16; i++) { double a = Math.PI*i/16 - Math.PI/2; arc[i*2] = x+k*(float) Math.cos(a)*s*.42f; arc[i*2+1] = y+(float) Math.sin(a)*s*.9f; } p.line(w*.85f, c, arc); } break;
            case SCREEN: box(p, x, y-s*.18f, s, s*.62f, s*.18f, w, c); p.line(w, c, x, y+s*.44f, x, y+s*.78f); p.line(w, c, x-s*.42f, y+s*.8f, x+s*.42f, y+s*.8f); break;
            case LANTERN: p.line(w, c, x-s*.4f, y-s*.75f, x+s*.4f, y-s*.75f, x+s*.68f, y, x+s*.4f, y+s*.6f, x-s*.4f, y+s*.6f, x-s*.68f, y, x-s*.4f, y-s*.75f); p.line(w, c, x-s*.22f, y+s*.88f, x+s*.22f, y+s*.88f); break;
            case CLOSE: p.line(w*1.1f, c, x-s*.6f, y-s*.6f, x+s*.6f, y+s*.6f); p.line(w*1.1f, c, x+s*.6f, y-s*.6f, x-s*.6f, y+s*.6f); break;
            case RESIZE: p.line(w, c, x-s*.6f, y+s*.65f, x+s*.2f, y+s*.65f, x+s*.52f, y+s*.52f, x+s*.65f, y+s*.2f, x+s*.65f, y-s*.6f); break;
            case BACK: p.line(w*1.1f, c, x+s*.35f, y-s*.7f, x-s*.35f, y, x+s*.35f, y+s*.7f); break;
            case FORWARD: p.line(w*1.1f, c, x-s*.35f, y-s*.7f, x+s*.35f, y, x-s*.35f, y+s*.7f); break;
            case RELOAD: arc(p, x, y, s*.7f, w, c, -50, 250); p.line(w, c, x+s*.45f, y-s*1.0f, x+s*.47f, y-s*.52f, x-s*.02f, y-s*.5f); break;
            case PIN: float[] st = new float[22]; for (int i = 0; i <= 10; i++) { double a = -Math.PI/2 + i*Math.PI/5; float r = (i & 1) == 0 ? s*.95f : s*.42f; st[i*2] = x+(float) Math.cos(a)*r; st[i*2+1] = y+(float) Math.sin(a)*r; } p.line(w, c, st); break;
            case PLAY: p.poly(c, x-s*.45f, y-s*.72f, x-s*.45f, y+s*.72f, x+s*.78f, y); break;
            case PAUSE: p.round(x-s*.55f, y-s*.68f, s*.38f, s*1.36f, s*.1f, c); p.round(x+s*.17f, y-s*.68f, s*.38f, s*1.36f, s*.1f, c); break;
            case NEXT: p.poly(c, x-s*.7f, y-s*.55f, x-s*.7f, y+s*.55f, x+s*.4f, y); p.round(x+s*.42f, y-s*.55f, s*.2f, s*1.1f, s*.08f, c); break;
            case PREV: p.poly(c, x+s*.7f, y-s*.55f, x+s*.7f, y+s*.55f, x-s*.4f, y); p.round(x-s*.62f, y-s*.55f, s*.2f, s*1.1f, s*.08f, c); break;
            case EXIT: p.line(w, c, x-s*.1f, y-s*.8f, x-s*.8f, y-s*.8f, x-s*.8f, y+s*.8f, x-s*.1f, y+s*.8f); p.line(w, c, x-s*.3f, y, x+s*.85f, y); p.line(w, c, x+s*.45f, y-s*.4f, x+s*.85f, y, x+s*.45f, y+s*.4f); break;
            case PHONE: box(p, x, y, s*.55f, s*.95f, s*.2f, w, c); p.line(w, c, x-s*.14f, y+s*.66f, x+s*.14f, y+s*.66f); break;
            case SHAPE: box(p, x-s*.4f, y, s*.42f, s*.78f, s*.14f, w, c); p.line(w, c, x+s*.3f, y-s*.42f, x+s*.95f, y-s*.42f, x+s*.95f, y+s*.42f, x+s*.3f, y+s*.42f); break;
            case SHIFT: p.line(w, c, x-s*.3f, y+s*.7f, x-s*.3f, y, x-s*.75f, y, x, y-s*.75f, x+s*.75f, y, x+s*.3f, y, x+s*.3f, y+s*.7f, x-s*.3f, y+s*.7f); break;
            case ERASE: p.line(w, c, x-s*.35f, y-s*.6f, x+s*.95f, y-s*.6f, x+s*.95f, y+s*.6f, x-s*.35f, y+s*.6f, x-s*.95f, y, x-s*.35f, y-s*.6f); p.line(w, c, x, y-s*.25f, x+s*.5f, y+s*.25f); p.line(w, c, x+s*.5f, y-s*.25f, x, y+s*.25f); break;
            case SKIP_BACK: case SKIP_ON: {
                float k = g == SKIP_ON ? 1 : -1;
                arcDir(p, x, y, s*.85f, w, c, k);
                p.line(w, c, x-k*s*.05f, y-s*1.15f, x+k*s*.3f, y-s*.84f, x-k*s*.05f, y-s*.5f);
                p.text("10", x, y+s*.3f, s*.78f, c, true, Paint2D.CENTER, s*2); break; }
            case BELL: p.line(w, c, x-s*.8f, y+s*.45f, x-s*.55f, y+s*.1f, x-s*.5f, y-s*.3f, x-s*.25f, y-s*.7f, x+s*.25f, y-s*.7f, x+s*.5f, y-s*.3f, x+s*.55f, y+s*.1f, x+s*.8f, y+s*.45f, x-s*.8f, y+s*.45f); p.circle(x, y+s*.76f, s*.16f, c); break;
            case LAYOUT: box(p, x-s*.45f, y, s*.42f, s*.7f, s*.14f, w, c); box(p, x+s*.55f, y-s*.38f, s*.36f, s*.32f, s*.12f, w, c); box(p, x+s*.55f, y+s*.42f, s*.36f, s*.28f, s*.12f, w, c); break;
            case TRASH: p.line(w, c, x-s*.75f, y-s*.5f, x+s*.75f, y-s*.5f); p.line(w, c, x-s*.55f, y-s*.5f, x-s*.42f, y+s*.8f, x+s*.42f, y+s*.8f, x+s*.55f, y-s*.5f); p.line(w, c, x-s*.25f, y-s*.8f, x+s*.25f, y-s*.8f); break;
            case CENTRE: p.ring(x, y, s*.62f, w, c); p.circle(x, y, s*.2f, c);
                for (int i = 0; i < 4; i++) { float a = i == 0 ? 1 : i == 1 ? -1 : 0, b = i == 2 ? 1 : i == 3 ? -1 : 0; p.line(w, c, x+a*s*.62f, y+b*s*.62f, x+a*s, y+b*s); } break;
            case SOUND: p.poly(c, x-s*.85f, y-s*.28f, x-s*.5f, y-s*.28f, x-s*.02f, y-s*.68f, x-s*.02f, y+s*.68f, x-s*.5f, y+s*.28f, x-s*.85f, y+s*.28f);
                arc(p, x, y, s*.45f, w, c, -48, 48); arc(p, x, y, s*.85f, w, c, -48, 48); break;
            case REMOTE: box(p, x, y, s*.42f, s*.95f, s*.41f, w, c); p.circle(x, y-s*.48f, s*.17f, c); p.circle(x, y+s*.08f, s*.09f, c); p.circle(x, y+s*.4f, s*.09f, c); break;
            case MUTED: p.poly(c, x-s*.85f, y-s*.28f, x-s*.5f, y-s*.28f, x-s*.02f, y-s*.68f, x-s*.02f, y+s*.68f, x-s*.5f, y+s*.28f, x-s*.85f, y+s*.28f);
                p.line(w, c, x+s*.3f, y-s*.3f, x+s*.9f, y+s*.3f); p.line(w, c, x+s*.9f, y-s*.3f, x+s*.3f, y+s*.3f); break;
            case MIC: p.round(x-s*.3f, y-s*.95f, s*.6f, s*1.15f, s*.3f, c); arc(p, x, y-s*.12f, s*.6f, w, c, 0, 180); p.line(w, c, x, y+s*.5f, x, y+s*.9f); p.line(w, c, x-s*.35f, y+s*.9f, x+s*.35f, y+s*.9f); break;
            case SUN: p.circle(x, y, s*.42f, c); for (int i = 0; i < 8; i++) { double a = i*Math.PI/4; float u = (float) Math.cos(a), v = (float) Math.sin(a); p.line(w, c, x+u*s*.68f, y+v*s*.68f, x+u*s*.95f, y+v*s*.95f); } break;
            case PLUS: p.line(w*1.1f, c, x-s*.7f, y, x+s*.7f, y); p.line(w*1.1f, c, x, y-s*.7f, x, y+s*.7f); break;
            case CLOCK: p.ring(x, y, s*.88f, w, c); p.line(w, c, x, y-s*.48f, x, y+s*.06f, x+s*.4f, y+s*.26f); break;
            case DEPTH: p.line(w, c, x-s*.28f, y+s*.95f, x-s*.28f, y-s*.05f); p.line(w, c, x-s*.62f, y+s*.6f, x-s*.28f, y+s*.95f, x+s*.06f, y+s*.6f);
                p.line(w, c, x+s*.38f, y+s*.05f, x+s*.38f, y-s*.95f); p.line(w, c, x+s*.04f, y-s*.6f, x+s*.38f, y-s*.95f, x+s*.72f, y-s*.6f); break;
            case CAMERA: box(p, x, y+s*.1f, s, s*.68f, s*.26f, w, c); p.ring(x, y+s*.12f, s*.32f, w, c); p.line(w, c, x-s*.3f, y-s*.72f, x+s*.3f, y-s*.72f); break;
            case PAD: box(p, x, y, s*1.05f, s*.62f, s*.6f, w, c); p.line(w, c, x-s*.68f, y, x-s*.24f, y); p.line(w, c, x-s*.46f, y-s*.22f, x-s*.46f, y+s*.22f); p.circle(x+s*.34f, y+s*.12f, s*.12f, c); p.circle(x+s*.6f, y-s*.12f, s*.12f, c); break;
            default:
        }
    }

    static void arc(Paint2D p, float x, float y, float r, float w, int c, float from, float to) {
        float[] v = new float[42];
        for (int i = 0; i <= 20; i++) { double a = Math.toRadians(from + (to-from)*i/20); v[i*2] = x+(float) Math.cos(a)*r; v[i*2+1] = y+(float) Math.sin(a)*r; }
        p.line(w, c, v);
    }
    private static void arcDir(Paint2D p, float x, float y, float r, float w, int c, float k) {
        float[] v = new float[42];
        for (int i = 0; i <= 20; i++) { double a = Math.toRadians(-60 + 285f*i/20); v[i*2] = x+k*(float) Math.cos(a)*r; v[i*2+1] = y+(float) Math.sin(a)*r; }
        p.line(w, c, v);
    }

    /** Outlined rounded box given by its centre and half sizes. */
    static void box(Paint2D p, float x, float y, float hw, float hh, float r, float w, int c) {
        float[] v = new float[42];
        int n = 0;
        float[][] k = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
        for (int q = 0; q < 4; q++) for (int i = 0; i < 5; i++) {
            double a = Math.PI/2*(q + i/4.0);
            v[n++] = x + k[q][0]*(hw-r) + (float) Math.cos(a)*r;
            v[n++] = y + k[q][1]*(hh-r) + (float) Math.sin(a)*r;
        }
        v[n++] = v[0]; v[n] = v[1];
        p.line(w, c, v);
    }
}
