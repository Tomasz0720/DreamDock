package com.dreamdock.core;

final class Keyboard extends Panel {
    private static final String[][] ROWS = {
        {"1234567890", "qwertyuiop", "asdfghjkl'", "zxcvbnm,."},
        {"1234567890", "@#$%&-+()/", "*\"':;!?=_~", "\\|<>[]{}^"}};
    private static final int SHIFT = 1, BACK = 2, ENTER = 3, SPACE = 4, SYMBOLS = 5, HIDE = 6, TAB = 7, ESC = 8, LEFT = 9, RIGHT = 10, UP = 11, DOWN = 12, WWW = 13, MIC = 14, PASTE = 15;
    static final int MOVE = 20;

    private final World world;
    private static final int ONCE = 1, LOCKED = 2;
    private int shift;
    private boolean symbols;

    Keyboard(World w) { super(1180, 552, 1.2f); world = w; radius = .05f; }

    @Override void paint(Paint2D p) {
        float k = 94, g = 10, x0 = 30, y = 28;
        for (int r = 0; r < 4; r++, y += k*.86f + g) {
            String s = ROWS[symbols ? 1 : 0][r];
            float x = x0 + (r == 3 ? k*1.0f + g : 0);
            if (r == 3) key(p, SHIFT, x0, y, k, "", Glyph.SHIFT, shift > 0);
            if (r == 3 && shift == LOCKED) p.round(x0+k/2-17, y+64, 34, 6, 3, 0xFF101218);     // capitals stay on
            for (int i = 0; i < s.length(); i++, x += k + g) {
                char c = shift > 0 && !symbols ? Character.toUpperCase(s.charAt(i)) : s.charAt(i);
                key(p, 1000 + c, x, y, k, String.valueOf(c), -1, false);
            }
            float side = w - 30 - x + 0;
            if (r == 0) key(p, BACK, x, y, side, "", Glyph.ERASE, false);
            if (r == 1) key(p, TAB, x, y, side, "Tab", -1, false);
            if (r == 2) key(p, ENTER, x, y, side, "Go", -1, true);
            if (r == 3) key(p, UP, x, y, side, "↑", -1, false);
        }
        float x = x0;
        boolean on = world.host.listening();
        key(p, SYMBOLS, x, y, 110, symbols ? "abc" : "&#!", -1, false); x += 120;
        key(p, ESC, x, y, 84, "Esc", -1, false); x += 94;
        key(p, WWW, x, y, 104, ".com", -1, false); x += 114;
        key(p, MIC, x, y, 84, "", Glyph.MIC, on); x += 94;
        key(p, SPACE, x, y, 236, on ? "Listening…" : "", -1, false); x += 246;
        key(p, PASTE, x, y, 108, "Paste", -1, false); x += 118;
        key(p, LEFT, x, y, 72, "←", -1, false); x += 82;
        key(p, DOWN, x, y, 72, "↓", -1, false); x += 82;
        key(p, RIGHT, x, y, 72, "→", -1, false); x += 82;
        key(p, HIDE, x, y, w - 30 - x, "", Glyph.CLOSE, false);
        area(MOVE, w/2f-260, h-46, 520, 42, 21);
        p.round(w/2f-170, h-30, 340, 10, 5, 0xC0FFFFFF);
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
            if (shift == ONCE) { shift = 0; dirty(); }
            return;
        }
        switch (id) {
            case SHIFT: shift = (shift + 1) % 3; dirty(); break;    // once, locked, off
            case MIC: world.host.listen(!world.host.listening()); dirty(); break;
            case PASTE: world.paste(); break;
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
