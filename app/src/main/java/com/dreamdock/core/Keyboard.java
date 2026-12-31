package com.dreamdock.core;

final class Keyboard extends Panel {
    private static final String[][] ROWS = {
        {"1234567890", "qwertyuiop", "asdfghjkl'", "zxcvbnm,."},
        {"1234567890", "@#$%&-+()/", "*\"':;!?=_~", "\\|<>[]{}^"}};
    private static final int SHIFT = 1, BACK = 2, ENTER = 3, SPACE = 4, SYMBOLS = 5, HIDE = 6, TAB = 7, ESC = 8, LEFT = 9, RIGHT = 10, UP = 11, DOWN = 12, WWW = 13;

    private final World world;
    private boolean shift, symbols;

    Keyboard(World w) { super(1180, 500, 1.2f); world = w; radius = .05f; }

    @Override void paint(Paint2D p) {
        float k = 94, g = 10, x0 = 30, y = 28;
        for (int r = 0; r < 4; r++, y += k*.86f + g) {
            String s = ROWS[symbols ? 1 : 0][r];
            float x = x0 + (r == 3 ? k*1.0f + g : 0);
            if (r == 3) key(p, SHIFT, x0, y, k, "", Glyph.SHIFT, shift);
            for (int i = 0; i < s.length(); i++, x += k + g) {
                char c = shift && !symbols ? Character.toUpperCase(s.charAt(i)) : s.charAt(i);
                key(p, 1000 + c, x, y, k, String.valueOf(c), -1, false);
            }
            float side = w - 30 - x + 0;
            if (r == 0) key(p, BACK, x, y, side, "", Glyph.ERASE, false);
            if (r == 1) key(p, TAB, x, y, side, "Tab", -1, false);
            if (r == 2) key(p, ENTER, x, y, side, "Go", -1, true);
            if (r == 3) key(p, UP, x, y, side, "↑", -1, false);
        }
        float x = x0;
        key(p, SYMBOLS, x, y, 130, symbols ? "abc" : "&#!", -1, false); x += 140;
        key(p, ESC, x, y, 94, "Esc", -1, false); x += 104;
        key(p, WWW, x, y, 114, ".com", -1, false); x += 124;
        key(p, SPACE, x, y, 380, "", -1, false); x += 390;
        key(p, LEFT, x, y, 80, "←", -1, false); x += 88;
        key(p, DOWN, x, y, 80, "↓", -1, false); x += 88;
        key(p, RIGHT, x, y, 80, "→", -1, false); x += 88;
        key(p, HIDE, x, y, w - 30 - x, "", Glyph.CLOSE, false);
    }

    private void key(Paint2D p, int id, float x, float y, float kw, String label, int glyph, boolean strong) {
        float kh = 81;
        area(id, x, y, kw, kh, 20);
        p.round(x, y, kw, kh, 20, strong ? world.look.accentColor() : FILL);
        int c = strong ? 0xFF101218 : TEXT;
        if (glyph >= 0) Glyph.draw(p, glyph, x+kw/2, y+kh/2, 19, c);
        else p.text(label, x+kw/2, y+kh/2+12, label.length() > 1 ? 28 : 36, c, true, Paint2D.CENTER, kw-8);
    }

    @Override void click(int id) {
        if (id >= 1000) {
            world.type(String.valueOf((char) (id-1000)));
            if (shift) { shift = false; dirty(); }
            return;
        }
        switch (id) {
            case SHIFT: shift = !shift; dirty(); break;
            case SYMBOLS: symbols = !symbols; dirty(); break;
            case SPACE: world.type(" "); break;
            case WWW: world.type(".com"); break;
            case BACK: world.key(Content.BACKSPACE); break;
            case ENTER: world.key(Content.ENTER); break;
            case TAB: world.key(Content.TAB); break;
            case ESC: world.key(Content.ESCAPE); break;
            case LEFT: world.key(Content.LEFT); break;
            case RIGHT: world.key(Content.RIGHT); break;
            case UP: world.key(Content.UP_KEY); break;
            case DOWN: world.key(Content.DOWN_KEY); break;
            case HIDE: world.showKeys(false); break;
            default:
        }
    }
}
