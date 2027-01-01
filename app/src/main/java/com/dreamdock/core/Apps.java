package com.dreamdock.core;

import java.util.ArrayList;
import java.util.List;

/** The panels behind DreamDock's own icons, and the control bars of its windows. */
final class Apps {
    private Apps() {}

    /** Panels that load things in the background or have pages. */
    abstract static class Live extends Panel {
        final World world;
        int page;
        private int seen = -1;
        Live(World w, int pw, int ph, float width) { super(pw, ph, width); world = w; }
        /** A number that changes whenever the panel has something new to show. */
        abstract int state();
        abstract int pages();
        void check() { int s = state(); if (s != seen) { seen = s; dirty(); } }
        void swipe(int by) { int n = (int) M.clamp(page + by, 0, Math.max(0, pages()-1)); if (n != page) { page = n; dirty(); } }
        void pager(Paint2D p, float y) {
            if (pages() < 2) return;
            icon(p, 9001, Glyph.BACK, w/2f-120, y, 32, page > 0 ? FILL2 : 0, page > 0 ? TEXT : FAINT);
            p.text((page+1) + " of " + pages(), w/2f, y+10, 28, SOFT, false, Paint2D.CENTER, 170);
            icon(p, 9002, Glyph.FORWARD, w/2f+120, y, 32, page < pages()-1 ? FILL2 : 0, page < pages()-1 ? TEXT : FAINT);
        }
        @Override void click(int id) { if (id == 9001) swipe(-1); else if (id == 9002) swipe(1); }
    }

    // ------------------------------------------------------------ places

    static final class Places extends Live {
        Places(World w) { super(w, 1180, 800, 1.7f); }
        private boolean choosing;

        @Override int state() { int n = 0; List<Host.Photo> l = world.host.photos(); if (l != null) for (Host.Photo p : l) if (p.thumb != null) n++; return n*31 + (l == null ? 0 : l.size()+1); }
        @Override int pages() { List<Host.Photo> l = world.host.photos(); return choosing && l != null ? (l.size()+5)/6 : 1; }

        @Override void paint(Paint2D p) {
            Look k = world.look;
            if (choosing) { paintPhotos(p); return; }
            p.text("Places", 52, 88, 50, TEXT, true, Paint2D.LEFT, 500);
            for (int i = 0; i < Look.PLACES.length; i++) {
                float x = 52 + (i % 3)*366, y = 122 + (i/3)*206, cw = 344, ch = 186;
                area(i, x, y, cw, ch, 30);
                picture(p, i, x, y, cw, ch);
                if (k.place == i) { Glyph.box(p, x+cw/2, y+ch/2, cw/2-2, ch/2-2, 28, 7, 0xFFFFFFFF); }
                p.text(Look.PLACES[i], x+22, y+ch-22, 28, TEXT, true, Paint2D.LEFT, cw-40);
            }
            float y = 566;
            boolean timed = k.place != Look.ORBIT && k.place != Look.PHOTO;
            p.text(k.place == Look.STUDIO ? "Shade" : "Time of day", 56, y+34, 28, timed ? TEXT : FAINT, true, Paint2D.LEFT, 300);
            if (timed) slider(p, 20, 330, y, 480, k.time(), k.accentColor());
            if (timed) p.text(k.place == Look.STUDIO ? (k.time() < .5f ? "Light" : "Dark") : moment(k.time()), 850, y+34, 28, SOFT, false, Paint2D.LEFT, 280);
            else p.text("Always the same here", 330, y+34, 28, FAINT, false, Paint2D.LEFT, 480);
            p.text("Brightness", 56, y+110, 28, TEXT, true, Paint2D.LEFT, 300);
            slider(p, 21, 330, y+76, 480, k.light, k.accentColor());
            toggle(p, 22, 850, y+54, 280, "Motion", null, k.motion, k.accentColor());
            if (k.place == Look.PHOTO) button(p, 23, 850, y-14, 280, 68, "Change photo", FILL2);
        }

        private static String moment(float t) { return t < .14f ? "Sunrise" : t < .24f ? "Morning" : t < .42f ? "Midday" : t < .56f ? "Afternoon" : t < .75f ? "Sunset" : t < .9f ? "Dusk" : "Night"; }

        private void picture(Paint2D p, int i, float x, float y, float cw, float ch) {
            int[][] sky = {{0xFF3B3560, 0xFFF08A5A}, {0xFF4E97DA, 0xFFE9D9BE}, {0xFF050A1C, 0xFF123A3E}, {0xFF020308, 0xFF060A16}, {0xFF6A7280, 0xFF9AA2AE}, {0xFF59607A, 0xFF2C3146}};
            float b = y+ch;
            p.grad(x, y, cw, ch, 30, sky[i][0], sky[i][1]);
            if (i == 0) {
                p.poly(0xFF4A3558, x, y+104, x+70, y+62, x+130, y+98, x+190, y+48, x+262, y+92, x+cw, y+60, x+cw, y+118, x, y+118);
                p.poly(0xFF2A2748, x, y+112, x+cw, y+112, x+cw, b-30, x+cw-30, b, x+30, b, x, b-30);
                p.round(x+212, y+118, 40, 5, 2, 0xFFFFB07A); p.round(x+222, y+130, 24, 4, 2, 0xB0FFB07A);
            } else if (i == 1) {
                p.circle(x+250, y+48, 17, 0xFFFFFBEF);
                p.poly(0xFFD9A46B, x, y+112, x+90, y+84, x+190, y+122, x+280, y+90, x+cw, y+110, x+cw, b-30, x+cw-30, b, x+30, b, x, b-30);
                p.poly(0xFFB97D4A, x, y+140, x+150, y+112, x+210, y+150, x+cw, y+136, x+cw, b-30, x+cw-30, b, x+30, b, x, b-30);
            } else if (i == 2) {
                p.line(20, 0x5540E8A0, x+30, y+70, x+110, y+38, x+200, y+64, x+310, y+30); p.line(9, 0x9048F0B0, x+30, y+76, x+110, y+44, x+200, y+70, x+310, y+36);
                p.poly(0xFF93A6C0, x, y+128, x+cw, y+122, x+cw, b-30, x+cw-30, b, x+30, b, x, b-30);
                for (int t = 0; t < 9; t++) { float tx = x+24+t*37, th = 30 + (t*37 % 26); p.poly(0xFF0B1A20, tx-11, y+130, tx+11, y+130, tx, y+130-th); }
            } else if (i == 3) {
                for (int s = 0; s < 26; s++) p.circle(x+16+(s*97 % 312), y+12+(s*53 % 110), 1.2f + s%3*.5f, 0xC0FFFFFF);
                float[] arc = new float[2*22];
                for (int s = 0; s <= 19; s++) { arc[s*2] = x+30+(cw-60)*s/19f; arc[s*2+1] = y+124-46*(float) Math.sin(Math.PI*s/19); }
                arc[40] = x+cw-30; arc[41] = b; arc[42] = x+30; arc[43] = b;
                p.poly(0xFF1B5BA8, arc);
                p.line(4, 0xFF9CCBFF, java.util.Arrays.copyOf(arc, 40));
            } else if (i == 4) { p.circle(x+cw/2, y+88, 70, 0x18FFFFFF); p.circle(x+cw/2, y+88, 46, 0x22FFFFFF); }
            else {
                List<Host.Photo> l = world.host.photos();
                if (l != null && !l.isEmpty() && l.get(0).thumb != null) p.image(l.get(0).thumb, x, y, cw, ch, 30);
                else Glyph.draw(p, Glyph.PLACE, x+cw/2, y+76, 36, SOFT);
            }
            p.grad(x, b-84, cw, 84, 30, 0x00000000, 0x90000000);
        }

        private void paintPhotos(Paint2D p) {
            icon(p, 30, Glyph.BACK, 84, 72, 36, FILL2, TEXT);
            p.text("Your 360° photos", 144, 88, 46, TEXT, true, Paint2D.LEFT, 700);
            List<Host.Photo> l = world.host.photos();
            if (l == null || l.isEmpty()) {
                p.text(l == null ? "Looking for photos…" : "No 360° photos found", w/2f, 380, 38, TEXT, true, Paint2D.CENTER, w-100);
                if (l != null) p.text("Photo spheres and other pictures twice as wide as they are tall show up here.", w/2f, 432, 27, SOFT, false, Paint2D.CENTER, w-100);
                return;
            }
            for (int i = 0; i < 6 && page*6+i < l.size(); i++) {
                Host.Photo f = l.get(page*6+i);
                float x = 52 + (i % 3)*366, y = 140 + (i/3)*270;
                area(100+page*6+i, x, y, 344, 250, 30);
                p.round(x, y, 344, 250, 30, FILL);
                if (f.thumb != null) p.image(f.thumb, x, y, 344, 250, 30);
            }
            pager(p, 736);
        }

        @Override void click(int id) {
            Look k = world.look;
            if (id < 5) k.place = id;
            else if (id == 5) { choosing = true; page = 0; }
            else if (id == 22) k.motion = !k.motion;
            else if (id == 23) { choosing = true; page = 0; }
            else if (id == 30) choosing = false;
            else if (id >= 100 && id < 9000) { List<Host.Photo> l = world.host.photos(); if (l != null && id-100 < l.size()) { world.choosePhoto(l.get(id-100).id); choosing = false; } }
            else super.click(id);
            world.changedLook();
            dirty();
        }

        @Override void drag(int id, float at) {
            Look k = world.look;
            if (id == 20) k.time[k.place] = at; else k.light = at;
            world.changedLook();
            dirty();
        }
    }

    // ------------------------------------------------------------ settings

    /** Everything the remote can do, on one page. */
    static final class Guide extends Panel {
        private static final String[][] ROWS = {
            {"Click the touchpad", "Choose what you point at"}, {"Slide on the touchpad", "Scroll, or turn the page"}, {"App", "Back"}, {"Home", "Home screen"},
            {"Home twice", "See and close open apps"}, {"Hold Home", "Centre the remote"}, {"Hold App + Home", "Bring everything in front"},
            {"App + Volume down", "Take a picture"}, {"App + Volume up", "Start or stop a video"}, {"Bar under a window", "Drag to move, slide for distance"},
            {"Edge or corner", "Drag to resize"}, {"Hold on text", "Copy and paste"}, {"X under a window", "Close it"}};
        private final World world;
        Guide(World w) { super(1000, 1128, 1.36f); world = w; }
        @Override void paint(Paint2D p) {
            p.text("Guide", 56, 96, 52, TEXT, true, Paint2D.LEFT, 300);
            button(p, 1, 640, 40, 304, 82, "Start training", 0xFFFFFFFF);
            p.round(40, 152, w-80, ROWS.length*68 + 16, 36, FILL);
            for (int i = 0; i < ROWS.length; i++) {
                float y = 160 + i*68;
                if (i > 0) p.line(1.5f, 0x20FFFFFF, 76, y, w-76, y);
                p.text(ROWS[i][0], 76, y+45, 29, TEXT, true, Paint2D.LEFT, 380);
                p.text(ROWS[i][1], 470, y+45, 28, SOFT, false, Paint2D.LEFT, 454);
            }
            p.text("DreamDock " + World.VERSION, w/2f, h-36, 24, FAINT, false, Paint2D.CENTER, 400);
        }
        @Override void click(int id) { world.startTraining(); }
    }

    /** The window people try things on during training. */
    static final class Practice extends Panel {
        Practice() { super(900, 560, 1.1f); }
        @Override void paint(Paint2D p) {
            p.grad(0, 0, w, h, 50, 0xFF5B7CFF, 0xFF7A3FD0);
            p.text("Practice window", w/2f, h/2f+8, 58, TEXT, true, Paint2D.CENTER, w-80);
            p.text("Nothing here can go wrong", w/2f, h/2f+66, 30, 0xD0FFFFFF, false, Paint2D.CENTER, w-80);
        }
    }

    static final class Settings extends Panel {
        private final World world;
        private int tab;
        Settings(World w) { super(860, 1000, 1.25f); world = w; }

        @Override void paint(Paint2D p) {
            Look k = world.look;
            int a = k.accentColor();
            p.text("Settings", 52, 88, 50, TEXT, true, Paint2D.LEFT, 300);
            String[] names = {"Look", "Layout", "Sound"};
            for (int i = 0; i < 3; i++) button(p, 60+i, 330 + i*160, 38, 152, 66, names[i], tab == i ? 0xFFFFFFFF : FILL);
            if (tab == 1) { paintLayout(p, k, a); return; }
            if (tab == 2) { paintSecond(p, k, a); return; }
            p.text("Colour", 56, 164, 30, TEXT, true, Paint2D.LEFT, 200);
            for (int i = 0; i < Look.ACCENTS.length; i++) {
                float x = 370 + i*82;
                area(10+i, x-38, 116, 76, 76, 38);
                p.circle(x, 154, 26, Look.ACCENTS[i]);
                if (i == k.accent) p.ring(x, 154, 34, 4, 0xFFFFFFFF);
            }
            row(p, 24, 214, "Brightness", light(k.screen), a);
            row(p, 25, 292, "Web page brightness", light(k.page), a);
            row(p, 20, 370, "Glass darkness", k.glass, a);
            row(p, 21, 448, "Window curve", k.curve, a);
            toggle(p, 34, 56, 514, 748, "Dark web pages", "Turns light pages dark. Some may look odd.", k.dark, a);
            toggle(p, 32, 56, 608, 748, "Dim surroundings for apps", "Darkens the background and dock while you use one", k.dimApps, a);
            toggle(p, 30, 56, 702, 748, "Widgets on the home screen", "Clock, music and notifications", k.widgets, a);
            toggle(p, 31, 56, 796, 748, "Pointer beam", "Off shows only the dot", k.beam, a);
            button(p, 43, 56, 904, 364, 72, "Change places", FILL2);
            button(p, 41, 440, 904, 364, 72, "Reset everything", FILL2);
        }
        private void row(Paint2D p, int id, float y, String label, float at, int a) { fit(p, label, 56, y+32, 30, TEXT, true, Paint2D.LEFT, 268); slider(p, id, 340, y, 464, at, a); }
        private static float light(float v) { return (v - Look.DIMMEST)/(1 - Look.DIMMEST); }

        private void paintLayout(Paint2D p, Look k, int a) {
            p.text("Home distance", 56, 200, 30, TEXT, true, Paint2D.LEFT, 260);
            p.text("Near", 330, 158, 24, SOFT, false, Paint2D.LEFT, 100); p.text("Far", 804, 158, 24, SOFT, false, Paint2D.RIGHT, 100);
            slider(p, 22, 330, 170, 474, (float) (Math.log(k.near/NEAREST)/Math.log(FURTHEST/NEAREST)), a);
            p.text("Page text size", 56, 312, 30, TEXT, true, Paint2D.LEFT, 260);
            p.text("Normal", 330, 270, 24, SOFT, false, Paint2D.LEFT, 120); p.text(Math.round(k.text*100) + "%", 804, 270, 24, SOFT, false, Paint2D.RIGHT, 120);
            slider(p, 23, 330, 282, 474, k.text - 1, a);
            toggle(p, 33, 56, 380, 748, "Computer version of websites", "The button in the address bar changes one site", k.desktop, a);
            button(p, 40, 56, 500, 364, 82, "Line up windows", FILL2);
            button(p, 42, 440, 500, 364, 82, "Centre everything", FILL2);
            p.round(40, 640, w-80, 270, 36, FILL);
            p.text("Learn the remote", 76, 708, 32, TEXT, true, Paint2D.LEFT, 700);
            p.text("Practise every button and shortcut in a quiet dark room.", 76, 752, 25, SOFT, false, Paint2D.LEFT, 710);
            button(p, 44, 72, 792, 340, 86, "Start training", 0xFFFFFFFF);
            button(p, 45, 432, 792, 340, 86, "All shortcuts", FILL2);
        }
        private static final float NEAREST = .65f, FURTHEST = 1.6f;

        private void paintSecond(Paint2D p, Look k, int a) {
            p.text("Volume", 56, 176, 30, TEXT, true, Paint2D.LEFT, 260);
            slider(p, 50, 330, 144, 474, world.host.volume(), a);
            p.text("Menu sounds", 56, 266, 30, TEXT, true, Paint2D.LEFT, 260);
            slider(p, 51, 330, 234, 474, k.sounds, a);
            toggle(p, 52, 56, 316, 748, "Spatial sound", "Videos sound like they come from their window", k.spatial, a);
            p.round(40, 440, w-80, 270, 36, FILL);
            Glyph.draw(p, Glyph.REMOTE, 92, 508, 30, TEXT);
            int b = world.host.controllerBattery();
            p.text(b >= 0 ? "Remote, " + b + "% battery" : "Remote", 146, 500, 31, b >= 0 ? World.charge(b) | 0xFF000000 : TEXT, true, Paint2D.LEFT, 640);
            p.text(b >= 0 ? "Hold Home to centre it" : world.host.controllerStatus(), 146, 538, 24, SOFT, false, Paint2D.LEFT, 640);
            button(p, 53, 72, 588, 340, 86, "Calibrate", 0xFFFFFFFF);
            button(p, 54, 432, 588, 340, 86, "Reset remote", FILL2);
            p.round(40, 734, w-80, 214, 36, FILL);
            Glyph.draw(p, Glyph.PAD, 92, 800, 30, TEXT);
            String n = world.host.padName();
            p.text(n == null ? "Xbox controller" : n, 146, 792, 31, TEXT, true, Paint2D.LEFT, 640);
            p.text(n == null ? "Pair it in your phone's Bluetooth settings" : "Left stick points, right scrolls, A clicks, B is back", 146, 830, 24, SOFT, false, Paint2D.LEFT, 640);
            p.text("Menu: home.  View: centre.  X: keyboard.  Y: volume.", 72, 882, 24, SOFT, false, Paint2D.LEFT, 740);
            p.text("Press both sticks to play a browser game with it.", 72, 918, 24, SOFT, false, Paint2D.LEFT, 740);
        }

        @Override void click(int id) {
            Look k = world.look;
            if (id >= 60 && id < 63) tab = id-60;
            else if (id == 33) k.desktop = !k.desktop;
            else if (id == 52) k.spatial = !k.spatial;
            else if (id == 53) { world.startCalibration(); return; }
            else if (id == 54) {
                world.pointer.grip = new float[]{0, 0, 0, 1};
                world.pointer.invertYaw = world.pointer.invertPitch = false;
                for (int i = 0; i < 4; i++) k.set("grip" + i, i == 3 ? 1 : 0);
                k.set("flipX", 0); k.set("flipY", 0);
                world.say("Point the remote ahead and hold its Home button");
            }
            else if (id >= 10 && id < 20) k.accent = id-10;
            else if (id == 30) k.widgets = !k.widgets;
            else if (id == 31) k.beam = !k.beam;
            else if (id == 34) { k.dark = !k.dark; world.pagesChanged(); }
            else if (id == 32) k.dimApps = !k.dimApps;
            else if (id == 40) world.tidy();
            else if (id == 42) world.centre();
            else if (id == 43) { world.openPlaces(); return; }
            else if (id == 44) { world.startTraining(); return; }
            else if (id == 45) { world.openGuide(); return; }
            else if (id == 41) {
                k.accent = 0; k.glass = .35f; k.curve = .6f; k.light = 1; k.near = 1; k.text = 1.25f; k.desktop = true; k.screen = 1; k.page = .85f; k.dark = false; world.pagesChanged(); world.keysHome(); k.motion = k.widgets = k.beam = k.dimApps = true;
                System.arraycopy(Look.DEFAULT_TIME, 0, k.time, 0, k.time.length);
                for (String s : new String[]{"web", "pc", "movie", "cinema", "places", "settings", "computers", "guide"}) for (String e : new String[]{".w", ".h", ".d", ".p"}) k.set(s + e, Float.NaN);
                world.say("Everything is back to how it started");
            }
            world.changedLook();
            dirty();
        }

        @Override void drag(int id, float at) { 
            if (id == 50) world.host.setVolume(at);
            else if (id == 22) k(at);
            else if (id == 23) { float t = 1 + Math.round(at*20)/20f; if (t != world.look.text) { world.look.text = t; world.textChanged(); } }
            else if (id == 24) world.look.screen = Look.DIMMEST + (1 - Look.DIMMEST)*at;
            else if (id == 25) world.look.page = Look.DIMMEST + (1 - Look.DIMMEST)*at;
            else if (id == 51) { boolean loud = Math.abs(at - heard) > .08f; world.look.sounds = at; if (loud) { heard = at; world.play(Host.TICK); } }
            else if (id == 20) world.look.glass = at; else world.look.curve = at;
            if (id != 50) world.changedLook();
            dirty();
        }
        private float heard;
        private void k(float at) { float v = (float) (NEAREST*Math.pow(FURTHEST/NEAREST, at)); world.look.near = Math.abs(v - 1) < .03f ? 1 : v; }
    }

    // ------------------------------------------------------------ cinema

    static final class Library extends Live {
        Library(World w) { super(w, 1280, 840, 2.0f); }
        @Override int state() {
            List<Video> v = world.host.videos();
            int n = v == null ? 0 : v.size()*1000 + 1;
            for (int i = page*6; v != null && i < Math.min(v.size(), page*6+6); i++) if (v.get(i).thumb != null) n++;
            return n;
        }
        @Override int pages() { List<Video> v = world.host.videos(); return v == null ? 1 : (v.size()+5)/6; }

        @Override void paint(Paint2D p) {
            p.text("Cinema", 56, 92, 50, TEXT, true, Paint2D.LEFT, 500);
            List<Video> v = world.host.videos();
            String notice = world.host.videoNotice();
            if (notice == null && v == null) notice = "Looking for your videos…";
            if (notice == null && v.isEmpty()) notice = "No videos on this phone yet";
            if (notice != null) { p.text(notice, w/2f, 430, 36, TEXT, true, Paint2D.CENTER, w-120); return; }
            for (int i = 0; i < 6 && page*6+i < v.size(); i++) {
                Video d = v.get(page*6+i);
                float cw = 378, x = 56 + (i % 3)*395, y = 132 + (i/3)*302;
                area(20+page*6+i, x-8, y-8, cw+16, 290, 34);
                p.round(x, y, cw, 212, 28, FILL);
                if (d.thumb != null) p.image(d.thumb, x, y, cw, 212, 28); else Glyph.draw(p, Glyph.PLAY, x+cw/2, y+106, 34, SOFT);
                p.round(x+cw-116, y+162, 102, 38, 19, 0xA0101218);
                p.text(Video.time(d.durationMs), x+cw-65, y+189, 24, TEXT, true, Paint2D.CENTER, 94);
                p.text(d.title, x+8, y+254, 27, TEXT, false, Paint2D.LEFT, cw-16);
            }
            pager(p, 782);
        }

        @Override void click(int id) {
            List<Video> v = world.host.videos();
            if (id >= 20 && id < 9000) { if (v != null && id-20 < v.size()) world.openVideo(v.get(id-20)); } else super.click(id);
        }
    }

    static final class MovieBar extends Panel {
        private final World world; private final Win win; private final Content.Movie m;
        MovieBar(World w, Win win, Content.Movie m) { super(1120, 178, 1.3f); world = w; this.win = win; this.m = m; radius = .06f; }

        @Override void paint(Paint2D p) {
            int dur = Math.max(1, m.duration()), pos = m.ready() ? m.position() : 0;
            icon(p, 1, Glyph.SKIP_BACK, 74, 66, 40, 0, TEXT);
            icon(p, 2, m.playing() ? Glyph.PAUSE : Glyph.PLAY, 172, 66, 48, FILL2, TEXT);
            icon(p, 3, Glyph.SKIP_ON, 270, 66, 40, 0, TEXT);
            p.text(m.title(), 336, 60, 29, TEXT, true, Paint2D.LEFT, 330);
            p.text(Video.time(pos) + " / " + Video.time(dur), 336, 96, 24, SOFT, false, Paint2D.LEFT, 330);
            button(p, 4, 690, 30, 200, 72, Video.MODES[win.mode], FILL);
            if (win.mode < Video.FULL_360) button(p, 5, 906, 30, 176, 72, win.theatre ? "Window" : "Theatre", win.theatre ? 0xFFFFFFFF : FILL2);
            else button(p, 6, 906, 30, 176, 72, "Close", FILL2);
            spots.add(new Spot(7, 28, 116, w-56, 52, 26, true));
            float bar = w-120, at = bar*M.clamp(pos/(float) dur, 0, 1);
            p.round(60, 136, bar, 12, 6, FILL2);
            p.round(60, 136, Math.max(12, at), 12, 6, world.look.accentColor());
            p.circle(60+at, 142, 14, 0xFFFFFFFF);
        }

        @Override void click(int id) {
            if (id == 1) world.skip(win, -10000);
            else if (id == 2) m.toggle();
            else if (id == 3) world.skip(win, 10000);
            else if (id == 4) { win.mode = (win.mode+1) % Video.MODES.length; if (win.mode >= Video.FULL_360 && win.theatre) world.leaveTheatre(win); }
            else if (id == 5) { if (win.theatre) world.leaveTheatre(win); else world.enterTheatre(win); }
            else if (id == 6) world.close(win);
            dirty();
        }
        private int last = -1;
        @Override void drag(int id, float at) {
            int to = (int) (m.duration()*at);
            if (m.ready() && Math.abs(to-last) > 400) { last = to; m.seek(to); dirty(); }
        }
    }

    // ------------------------------------------------------------ browser

    /** Pages closed or visited earlier, over the browser window they open in. */
    static final class Recents extends Live {
        private final Win win;
        private boolean all;
        private List<String[]> list;
        Recents(World w, Win win) { super(w, 1040, 760, 1.25f); this.win = win; shown = 0; radius = .05f; }
        private List<String[]> list() { return world.host.pages(all ? "history" : "closed"); }
        @Override int state() { List<String[]> l = list(); return l.size()*31 + (l.isEmpty() ? 0 : java.util.Arrays.hashCode(l.get(0))) + (all ? 7 : 0); }
        @Override int pages() { return Math.max(1, (list().size() + 4)/5); }
        @Override void paint(Paint2D p) {
            list = list();
            page = Math.min(page, pages()-1);
            button(p, 1, 40, 32, 290, 72, "Closed tabs", all ? FILL : 0xFFFFFFFF);
            button(p, 2, 346, 32, 220, 72, "History", all ? 0xFFFFFFFF : FILL);
            if (!list.isEmpty()) button(p, 3, 720, 32, 180, 72, "Clear", FILL2);
            icon(p, 4, Glyph.CLOSE, w-76, 68, 36, FILL2, TEXT);
            if (list.isEmpty()) p.text(all ? "Pages you visit show up here" : "Tabs you close show up here", w/2f, 390, 34, SOFT, false, Paint2D.CENTER, w-120);
            for (int i = 0; i < 5 && page*5+i < list.size(); i++) {
                String[] e = list.get(page*5+i);
                float y = 130 + i*108;
                area(100+i, 40, y, w-80, 98, 28);
                p.round(40, y, w-80, 98, 28, FILL);
                Glyph.draw(p, all ? Glyph.CLOCK : Glyph.GLOBE, 94, y+49, 22, SOFT);
                p.text(e[0].isEmpty() ? World.short_(e[1]) : e[0], 144, y+44, 30, TEXT, true, Paint2D.LEFT, w-220);
                p.text(World.short_(e[1]), 144, y+78, 23, SOFT, false, Paint2D.LEFT, w-220);
            }
            pager(p, 710);
        }
        @Override void click(int id) {
            if (id == 1 || id == 2) { all = id == 2; page = 0; }
            else if (id == 3) world.host.setPages(all ? "history" : "closed", new ArrayList<String[]>());
            else if (id == 4) { world.toggleRecents(win); return; }
            else if (id >= 100 && id < 200) {
                int i = page*5 + id - 100;
                if (i >= list.size()) return;
                String address = list.get(i)[1];
                if (!all) { List<String[]> l = new ArrayList<>(list); l.remove(i); world.host.setPages("closed", l); }
                world.toggleRecents(win);
                world.newTab(win, address);
                return;
            } else super.click(id);
            dirty();
        }
    }

    static final class WebBar extends Panel {
        private final World world; private final Win win; private final Content.Web web;
        private String seen = "";
        WebBar(World w, Win win, Content.Web c) { super(1200, 184, 1.39f); world = w; this.win = win; web = c; radius = .042f; }
        void check() {
            StringBuilder b = new StringBuilder().append(web.tab()).append(web.isDesktop());
            for (String[] t : web.tabs()) b.append(t[0]).append(t[1]).append('|');
            if (b.toString().equals(seen)) return;
            seen = b.toString();
            dirty();
            world.visited(web);
        }
        private boolean editing() { return world.edit != null && world.focus == win; }

        private void paintTabs(Paint2D p) {
            String[][] t = web.tabs();
            int n = Math.max(1, t.length), on = web.tab();
            float room = 1200 - 12 - 176, tw = Math.min(300, room/n);
            for (int i = 0; i < t.length; i++) {
                float x = 12 + i*tw;       // keeps the same gap to the bar's rounded corner all round
                area(100+i, x, 10, tw-8, 62, 26);
                p.round(x, 10, tw-8, 62, 26, i == on ? FILL2 : 0x12FFFFFF);
                boolean shut = n > 1 && (i == on || tw > 170);
                String s = t[i][0].isEmpty() ? World.short_(t[i][1]) : t[i][0];
                p.text(s.isEmpty() ? "New tab" : s, x+22, 50, 25, i == on ? TEXT : SOFT, i == on, Paint2D.LEFT, tw - 44 - (shut ? 40 : 0));
                if (shut) icon(p, 200+i, Glyph.CLOSE, x+tw-38, 41, 25, 0, SOFT);
            }
            icon(p, 8, Glyph.PLUS, 1068, 41, 32, 0, TEXT);
            icon(p, 9, Glyph.CLOCK, 1148, 41, 32, win.recents != null && win.recents.goal > .5f ? FILL2 : 0, TEXT);
        }

        @Override void paint(Paint2D p) {
            paintTabs(p);
            float y = 130;
            icon(p, 1, Glyph.BACK, 62, y, 36, 0, TEXT);
            icon(p, 2, Glyph.FORWARD, 140, y, 36, 0, TEXT);
            icon(p, 3, Glyph.RELOAD, 218, y, 36, 0, TEXT);
            area(4, 272, y-36, 640, 72, 36);
            p.round(272, y-36, 640, 72, 36, WELL);
            String u = web.url();
            if (editing()) p.text(world.edit.isEmpty() ? "Type an address or search" : tail(world.edit) + "|", 306, y+10, 29, world.edit.isEmpty() ? FAINT : TEXT, false, Paint2D.LEFT, 580);
            else {
                String site = u == null ? "" : u.replaceFirst("^https?://(www\\.)?", "").replaceFirst("/.*", "");
                p.text(site.isEmpty() ? "Type an address or search" : site, 592, y+10, 29, site.isEmpty() ? FAINT : TEXT, true, Paint2D.CENTER, 580);
            }
            icon(p, 7, web.isDesktop() ? Glyph.SCREEN : Glyph.PHONE, 972, y, 36, 0, TEXT);
            icon(p, 5, Glyph.KEYS, 1052, y, 36, 0, TEXT);
            icon(p, 6, Glyph.PIN, 1132, y, 36, pinned() ? world.look.accentColor() : 0, pinned() ? 0xFF101218 : TEXT);
        }
        private static String tail(String s) { return s.length() > 36 ? "…" + s.substring(s.length()-35) : s; }
        private boolean pinned() { for (String[] b : world.host.bookmarks()) if (b[1].equals(web.url())) return true; return false; }

        @Override void click(int id) {
            if (id == 1) web.back(); else if (id == 2) web.forward(); else if (id == 3) web.reload();
            else if (id == 4) { world.edit = ""; world.showKeys(true); world.edit = ""; }
            else if (id == 5) world.showKeys(true);
            else if (id == 7) world.switchLayout(web);
            else if (id == 8) world.newTab(win, "https://www.google.com");
            else if (id == 9) world.toggleRecents(win);
            else if (id >= 200) world.closeTab(win, id-200);
            else if (id >= 100) { world.stopEditing(); web.selectTab(id-100); }
            else if (id == 6 && web.url() != null) {
                List<String[]> l = new ArrayList<>(world.host.bookmarks());
                if (pinned()) { for (int i = l.size()-1; i >= 0; i--) if (l.get(i)[1].equals(web.url())) l.remove(i); world.say("Removed from your home screen"); }
                else if (l.size() >= 8) world.say("Your home screen has room for eight pages");
                else {
                    String t = web.title();
                    l.add(new String[]{t == null || t.isEmpty() ? web.url().replaceFirst("^https?://(www\\.)?", "") : t, web.url()});
                    world.say("Added to your home screen");
                }
                world.host.setBookmarks(l);
            }
            dirty();
        }
    }

    // ------------------------------------------------------------ computers

    static final class Computers extends Panel {
        private final World world;
        Computers(World w) { super(940, 640, 1.4f); world = w; }
        @Override void paint(Paint2D p) {
            p.text("Computer", 52, 88, 50, TEXT, true, Paint2D.LEFT, 600);
            List<Host.Computer> l = world.host.computers();
            if (l.isEmpty()) {
                Glyph.draw(p, Glyph.SCREEN, w/2f, 230, 58, SOFT);
                p.text("Bring your computer's screen in here", w/2f, 366, 36, TEXT, true, Paint2D.CENTER, w-100);
                p.text("1. Turn on screen sharing (VNC) on the computer.", w/2f, 428, 27, SOFT, false, Paint2D.CENTER, w-100);
                p.text("2. Add it under Computer in DreamDock on your phone.", w/2f, 470, 27, SOFT, false, Paint2D.CENTER, w-100);
                return;
            }
            for (int i = 0; i < Math.min(4, l.size()); i++) {
                float y = 128 + i*118;
                area(i, 44, y, w-88, 104, 32);
                p.round(44, y, w-88, 104, 32, FILL);
                Glyph.draw(p, Glyph.SCREEN, 106, y+54, 28, TEXT);
                p.text(l.get(i).name, 164, y+48, 32, TEXT, true, Paint2D.LEFT, w-260);
                p.text(l.get(i).address, 164, y+82, 24, SOFT, false, Paint2D.LEFT, w-260);
            }
        }
        @Override void click(int id) { List<Host.Computer> l = world.host.computers(); if (id < l.size()) world.openComputer(l.get(id)); }
    }
}
