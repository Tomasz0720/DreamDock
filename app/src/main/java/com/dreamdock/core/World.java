package com.dreamdock.core;

import android.opengl.GLES20;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Everything seen in VR: surroundings, home screen, dock, windows and the lantern game. GL thread only. */
public final class World {
    static final String VERSION = "2.8.1";
    private static final int MAX_WINDOWS = 5;
    private static final float GAME_SECONDS = 60;
    private static final float[] WHITE = {1, 1, 1, 1}, FULL = {0, 0, 1, 1};

    final Host host;
    public final Pointer pointer = new Pointer();
    public final Pad pad = new Pad();
    /** The window that gets the game controller, or null. */
    public volatile Content playing;
    private boolean padActive;
    private float cursorYaw, cursorPitch;        // degrees right and up
    private Panel captureBar;
    private float captureFor, shotIn = -1;
    private boolean shotVideo;                   // the countdown is for a video
    private int countShown;
    private Panel countCard;
    private static final float COUNT = 5, CLEAR = .5f;   // seconds counted, then time for the number to go away
    private int shotReady;
    private Panel editBar;                       // cut, copy and paste next to the held text
    private boolean editPlaced, listened;
    private String heardSoFar = "", openTabs = "";
    private boolean overview;                    // all open windows side by side, to pick or close
    private Panel overviewBar;
    private int openCount = -1;
    private float sinceHome = 9;
    private int lesson = -1;                     // training step, -1 when not training
    private float passed, slid;                  // time left to enjoy a finished step; finger travel
    private boolean gathered;
    private float[] practiceStart;
    private Panel lessonCard, labels;
    private float tilt, tiltNow;                 // how far the interface is lifted, degrees
    private int calib = -1;                      // calibration step, -1 when not calibrating
    private float[] calibStart;
    private Panel calibCard, volumeBar;
    private float volumeShown = -1, volumeFor, warned = 101, connectedFor;
    private static final float TILT = 4;         // the beam leaves the remote slightly upwards
    final Look look;
    private final Scenery scenery;
    private final Glass glass;
    private final boolean external;

    private Shader flat, glow, surround;
    private Mesh discMesh, laserMesh, remote, lantern, quad, full, half;

    private float[] head = M.identity();
    private float torsoYaw, time, tick;

    // pointing
    private float[] rayO = {0, 0, 0}, rayD = {0, 0, -1}, handPose = M.identity();
    private float reach = 2.5f, dwell;
    private Object dwellKey;
    private boolean overSomething;
    private Node over;                           // under the pointer
    private Node held;                           // what the click went down on
    private Panel.Spot heldSpot;
    private float grabYaw, grabPitch, grabW, grabH, grabX, grabY;
    private boolean autoUp, fingerWas;
    private int gripX, gripY, heldX, heldY;      // border being pointed at and border being dragged
    private float yaw0, pitch0;
    private float alone;                         // seconds without a controller

    // interface
    final List<Win> windows = new ArrayList<>();
    Win focus;
    private boolean home = true, keysUp;
    private Panel dock, today, dots, note;
    private Keyboard keys;
    private final List<Tile> tiles = new ArrayList<>();
    int homePage;
    private int homePages = 1, builtFrom = -1;
    private String noteText = "", flash;
    private float flashFor;
    private int todayVersion = -1;
    private String clock = "";
    String edit;                                 // address being typed, or null
    private float dimNow = 1;
    private boolean lookChanged;

    // game
    private static final class Lantern { float x, y, z, vy, phase, size; boolean gold; }
    private static final class Spark { float x, y, z, vx, vy, vz, life; }
    private final Random rnd = new Random();
    private final List<Lantern> lanterns = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private boolean game, round;
    private float gameLeft, spawn;
    private int score, best, shownSecond;
    private Panel hud, results;

    public World(Host host, boolean externalPictures) {
        this.host = host;
        external = externalPictures;
        look = new Look(host);
        scenery = new Scenery(look);
        glass = new Glass(scenery, look, external);
    }

    /** Creates all GL objects. Called again after the context was lost, which also ends whatever was running. */
    public void init() {
        flat = new Shader(Shader.VERT, Shader.PREC + Shader.VARY + "uniform vec4 uTint; void main(){ gl_FragColor=vCol*uTint; }");
        glow = new Shader(Shader.VERT, Shader.PREC + Shader.VARY +
            "uniform vec4 uTint; void main(){ float d=max(1.0-length(vUv*2.0-1.0),0.0); gl_FragColor=vec4(uTint.rgb*uTint.a*d*d,1.0); }");
        surround = new Shader(Shader.VERT, (external ? "#extension GL_OES_EGL_image_external : require\n" : "") + Shader.PREC + Shader.VARY +
            "uniform vec4 uTint; uniform vec4 uRect; uniform mat4 uTexM; uniform " + (external ? "samplerExternalOES" : "sampler2D") + " uTex;\n" +
            "void main(){ vec2 p=uRect.xy+vUv*uRect.zw; gl_FragColor=vec4(texture2D(uTex,(uTexM*vec4(p.x,1.0-p.y,0.0,1.0)).xy).rgb,1.0)*uTint; }");
        buildMeshes();
        scenery.init();
        glass.init();
        windows.clear(); tiles.clear();
        focus = null; over = held = null; hud = results = null; game = round = false; home = true; keysUp = false; edit = null; overview = false; lesson = -1; openCount = -1;
        dock = new Dock(); dock.place(0, -28, 1.8f);
        keys = new Keyboard(this); keys.place(0, -34, 1.35f); keys.shown = keys.goal = 0;
        today = new TodayPanel(); today.place(-52, 3, 2.1f);
        dots = new Dots(); dots.place(0, -15.5f, 2.05f);
        note = new Panel(900, 84, .78f) { @Override void paint(Paint2D p) { p.text(noteText, w/2f, 55, 31, TEXT, true, Paint2D.CENTER, w-70); } };
        note.radius = .036f; note.place(0, -20.5f, 1.8f); note.shown = note.goal = 0;
        volumeBar = new Panel(760, 192, .98f) {
            @Override void paint(Paint2D p) {
                row(p, 1, 56, Glyph.SOUND, host.volume());
                row(p, 2, 138, Glyph.SUN, (look.screen - Look.DIMMEST)/(1 - Look.DIMMEST));
            }
            private void row(Paint2D p, int id, float y, int glyph, float at) {
                Glyph.draw(p, glyph, 66, y, 26, TEXT);
                slider(p, id, 122, y-22, 500, at, look.accentColor());
                p.text(Math.round((id == 2 ? look.screen : at)*100) + "%", w-44, y+11, 31, TEXT, true, Paint2D.RIGHT, 100);
            }
            @Override void drag(int id, float at) {
                if (id == 1) host.setVolume(at); else { look.screen = Look.DIMMEST + (1 - Look.DIMMEST)*at; changedLook(); }
                dirty();
            }
        };
        volumeBar.radius = .067f; volumeBar.place(0, -18.7f, 1.77f); volumeBar.shown = volumeBar.goal = 0;
        editBar = new Panel(620, 92, .56f) {
            @Override void paint(Paint2D p) {
                String[] n = {"Cut", "Copy", "Paste", "All"};
                for (int i = 0; i < 4; i++) button(p, 1+i, 12 + i*150, 11, 146, 70, n[i], FILL2);
            }
            @Override void click(int id) { edit(id-1); }
        };
        editBar.radius = .041f; editBar.shown = editBar.goal = 0;
        // Tabs that were open when VR ended can be found again among the closed ones.
        remember("closed", host.pages("open"), 20);
        host.setPages("open", new ArrayList<String[]>());
        openTabs = "";
        calibCard = new Panel(1000, 200, 1.05f) {
            @Override void paint(Paint2D p) {
                p.text(ASK[Math.max(0, Math.min(2, calib))], w/2f, 84, 36, TEXT, true, Paint2D.CENTER, w-60);
                p.text("Then click the touchpad.  " + (Math.max(0, calib)+1) + " of 3.  App button cancels.", w/2f, 140, 27, SOFT, false, Paint2D.CENTER, w-60);
            }
        };
        calibCard.radius = .06f; calibCard.place(0, -10, 2); calibCard.shown = calibCard.goal = 0;
        calib = -1;
        if (look.get("flipX", -1) >= 0) { pointer.invertYaw = look.get("flipX", 0) > .5f; pointer.invertPitch = look.get("flipY", 0) > .5f; }
        if (Math.abs(look.get("grip3", 0)) + Math.abs(look.get("grip0", 0)) + Math.abs(look.get("grip1", 0)) + Math.abs(look.get("grip2", 0)) > .5f)
            pointer.grip = new float[]{look.get("grip0", 0), look.get("grip1", 0), look.get("grip2", 0), look.get("grip3", 1)};
        pointer.ahead = (float) Math.toRadians(host.leftHanded() ? -6.5f : 6.5f);
        captureBar = new Panel(1000, 116, 1.28f) {
            @Override void paint(Paint2D p) {
                boolean both = look.get("captureBoth", 0) > .5f;
                int s = host.recordingSeconds();
                button(p, 1, 20, 18, 180, 80, "Picture", FILL2);
                button(p, 2, 214, 18, 236, 80, s < 0 ? "Record" : "Stop " + Video.time(s*1000), s < 0 ? FILL2 : 0xFFE5484D);
                p.round(478, 18, 502, 80, 40, WELL);
                button(p, 3, 482, 22, 244, 72, "One view", both ? 0 : 0xFFFFFFFF);
                button(p, 4, 732, 22, 244, 72, "Both eyes", both ? 0xFFFFFFFF : 0);
            }
            @Override void click(int id) {
                boolean both = look.get("captureBoth", 0) > .5f;
                if (id == 1) countDown(false);
                else if (id == 2) { if (host.recordingSeconds() < 0) countDown(true); else { host.record(false, both); captureFor = 1.2f; } }
                else look.set("captureBoth", id == 4 ? 1 : 0);
                dirty();
            }
        };
        captureBar.radius = .074f; captureBar.place(0, -20.3f, 1.77f); captureBar.shown = captureBar.goal = 0;
        countCard = new Panel(200, 200, .2f) {
            @Override void paint(Paint2D p) { p.text(String.valueOf(countShown), 100, 143, 124, TEXT, true, Paint2D.CENTER, 180); }
        };
        countCard.radius = .1f; countCard.place(0, -14, 1.5f); countCard.shown = countCard.goal = 0;
        overviewBar = new Panel(760, 104, .86f) {
            @Override void paint(Paint2D p) {
                p.text("Open apps", 48, 66, 40, TEXT, true, LEFT(), 400);
                button(p, 1, 516, 16, 226, 72, "Close all", FILL2);
            }
            @Override void click(int id) { for (Win w : new ArrayList<>(windows)) if (!w.closing) close(w); }
        };
        overviewBar.radius = .058f; overviewBar.place(0, 20, 2.1f); overviewBar.shown = overviewBar.goal = 0;
        lessonCard = new LessonCard(); lessonCard.radius = .06f; lessonCard.place(13, 3, 2); lessonCard.shown = lessonCard.goal = 0;
        labels = new Labels(); labels.place(-19, 2, 1.7f); labels.shown = labels.goal = 0;
        shotIn = -1; shotReady = 0; captureFor = 0;
        builtFrom = -1;
        if (look.place == Look.PHOTO) { String id = photoId(); if (id != null) host.loadPhoto(id); else look.place = Look.LAKE; }
        scenery.changed();
        scenery.finishBlur();
    }

    private String photoId() {
        // Settings hold numbers only, so the picture's number is kept in two halves.
        long id = (long) look.get("photoHi", -1)*100000L + (long) look.get("photoLo", 0);
        return id < 0 ? null : String.valueOf(id);
    }

    void choosePhoto(String id) {
        long n = Long.parseLong(id);
        look.set("photoHi", n/100000L); look.set("photoLo", n%100000L);
        look.place = Look.PHOTO;
        host.loadPhoto(id);
        lookChanged = true;
    }

    // ------------------------------------------------------------ frame

    /** headPose is head-to-world with the eyes at the origin. */
    public void update(float dt, float[] headPose, ControllerPacket packet) {
        time += dt;
        head = headPose;
        float headYaw = (float) Math.atan2(head[8], head[10]);
        torsoYaw += M.wrap(headYaw - torsoYaw)*Math.min(1, dt*1.5f);
        choosePointer(packet, dt);
        connectedFor = pointer.connected && !pointer.pad ? connectedFor + dt : 0;
        if (pointer.volume != 0) { host.changeVolume(pointer.volume); showVolume(); }
        float v = host.volume();
        if (Math.abs(v - volumeShown) > .001f) { if (volumeShown >= 0) showVolume(); volumeShown = v; }
        if (captureFor > 0) captureFor = over == captureBar ? 2.5f : captureFor - dt;
        if (shotIn >= 0) {
            shotIn -= dt;
            int left = (int) Math.ceil(shotIn - CLEAR);
            if (left > 0 && left != countShown) { countShown = left; countCard.dirty(); play(Host.TICK); }
            if (shotIn < 0) {
                dock.dirty();
                boolean both = look.get("captureBoth", 0) > .5f;
                if (shotVideo) host.record(true, both); else shotReady = both ? 2 : 1;
                play(Host.POP);
            }
        }
        String said = host.heard();
        if (said != null) type(edit == null ? said + " " : said);
        if (host.listening() != listened || !host.hearing().equals(heardSoFar)) { listened = host.listening(); heardSoFar = host.hearing(); keys.dirty(); tick = 0; }
        if (volumeFor > 0) volumeFor = over == volumeBar || held == volumeBar ? 2 : volumeFor - dt;

        Paint2D p = host.takePhoto();
        if (p != null) scenery.setPhoto(p);
        sinceHome += dt;
        if (lesson >= 0) train(dt); else buttons();
        layout(dt);
        aim();
        press(dt);
        if (game) updateGame(dt);
        slowly(dt);

        if (lookChanged) { lookChanged = false; look.save(); scenery.changed(); }
        scenery.update(dt);
        for (Win w : windows) if (w.content != null) w.content.latch();
        for (Node n : layers()) if (n instanceof Panel && n.visible()) ((Panel) n).refresh(host);
    }

    private boolean wantsCentre;
    /** True once after the user asked to bring everything back in front. */
    public boolean takeCentre() {
        if (calib >= 0) return false;
        if (pointer.gather || pointer.pad && pointer.recentering) {
            float up = headUp();                 // a small nod is not meant to move everything
            tilt = Math.abs(up) < 10 ? 0 : M.clamp(up, -60, 70);
            if (!gathering) play(Host.OPEN);
            gathering = true;
            return true;
        }
        gathering = false;
        boolean w = wantsCentre || pointer.recentering;
        if (wantsCentre) tilt = 0;
        wantsCentre = false;
        return w;
    }
    private boolean gathering;

    /** The remote and the game controller can both be on; whichever was used last points. */
    private void choosePointer(ControllerPacket packet, float dt) {
        if (pad.gone) { pad.gone = pad.touched = false; padActive = false; playing = null; pad.clear(); }
        if (pad.touched && calib < 0) {
            pad.touched = false;
            if (!padActive) { padActive = true; cursorYaw = headRight(); cursorPitch = headUp(); }
        }
        if (padActive && packet != null && (packet.buttons != 0 || packet.touching)) padActive = false;
        if (!padActive) { pad.touched = false; pointer.update(packet, dt); return; }
        pointer.update(null, dt);
        pad.apply(pointer, dt);
        if (pad.both) {
            if (playing != null) { playing = null; say("The controller is back to pointing"); }
            else if (focus != null && focus.kind == Win.WEB && !home) { playing = focus.content; say("The controller now plays in this window. Press both sticks to stop."); }
            else say("Open a game in the browser first");
        }
        if (playing != null) { pointer.clear(); pad.moveX = pad.moveY = 0; return; }
        if (pad.volume) showVolume();
        if (pad.keyboard) { if (keysUp) showKeys(false); else if (focus != null && focus.content != null && !home) showKeys(true); }
        if (pad.step != 0) { if (home) turnHome(pad.step); else nextWindow(pad.step); }
        // The dot stays put in the room and never leaves the picture.
        float near = overSomething && !pointer.held ? .55f : 1;
        cursorYaw += pad.moveX*75*near*dt;
        cursorPitch = M.clamp(cursorPitch - pad.moveY*60*near*dt, -80, 80);
        float off = (float) Math.toDegrees(M.wrap((float) Math.toRadians(cursorYaw - headRight())));
        cursorYaw = headRight() + M.clamp(off, -33, 33);
        cursorPitch = M.clamp(cursorPitch, headUp() - 27, headUp() + 27);
    }

    private float headRight() { return (float) Math.toDegrees(Math.atan2(-head[8], head[10])); }
    private float headUp() { return (float) Math.toDegrees(Math.asin(M.clamp(-head[9], -1, 1))); }

    private void nextWindow(int by) {
        if (windows.size() < 2) return;
        Win w = by > 0 ? windows.get(0) : windows.get(windows.size()-2);
        if (!w.closing) { bring(w); play(Host.OPEN); }
    }

    void play(int which) { play(which, 0); }
    private void play(int which, float azimuth) { host.sound(which, look.sounds*(which == Host.HOVER ? .35f : 1), azimuth); }

    /** The view was turned to a new "ahead"; keeps the remote pointing at the same things. */
    public void turned(float by) { if (Math.abs(by) > 1e-5f) pointer.turn(by); }

    /** 1 for a flat picture, 2 for both eyes, 0 for none; once per request. */
    int takeShot() { int s = shotReady; shotReady = 0; return s; }
    void savePhoto(java.nio.ByteBuffer p, int w, int h) { host.savePhoto(p, w, h); }

    private void cancelShot() { shotIn = -1; dock.dirty(); say("Cancelled"); }
    void centre() { wantsCentre = true; }
    private void countDown(boolean video) { captureFor = 0; shotVideo = video; countShown = 0; shotIn = COUNT + CLEAR; dock.dirty(); }

    void showVolume() { volumeFor = 3.5f; volumeBar.dirty(); }

    // ------------------------------------------------------------ calibrating the remote

    private static final float[][] DOTS = {{0, 4}, {28, 4}, {0, 25}};
    private static final String[] ASK = {"Hold the remote the way you like and aim at the dot", "Now aim at the dot on the right", "And at the dot above"};

    void startCalibration() {
        if (!pointer.connected || pointer.pad) { say("Wake the remote first with its Home button"); return; }
        calib = 0;
        calibCard.dirty();
    }

    private void endCalibration(String why) { calib = -1; say(why); play(Host.OPEN); }

    private static float[] dot(int i) {
        double y = Math.toRadians(DOTS[i][0]), p = Math.toRadians(DOTS[i][1]);
        return new float[]{(float) (Math.sin(y)*Math.cos(p)*2), (float) Math.sin(p)*2, (float) (-Math.cos(y)*Math.cos(p)*2)};
    }

    /** Rotation the remote has when its beam meets a point. */
    private float[] aimedAt(float[] at) {
        float[] q = {0, 0, 0, 1};
        for (int i = 0; i < 6; i++) {
            float[] o = hand(q);
            float x = at[0]-o[0], y = at[1]-o[1], z = at[2]-o[2];
            q = M.qmul(M.yaw((float) Math.atan2(-x, -z)), M.q(1, 0, 0, (float) (Math.atan2(y, Math.hypot(x, z)) - Math.toRadians(TILT))));
        }
        return q;
    }

    private float[] hand(float[] q) {
        float side = host.leftHanded() ? -1 : 1;
        float[] elbow = M.rotate(M.yaw(calib >= 0 ? 0 : torsoYaw), .19f*side, -.44f, -.02f), arm = M.rotate(q, 0, 0, -.34f);
        return new float[]{elbow[0]+arm[0], elbow[1]+arm[1], elbow[2]+arm[2]};
    }

    private void calibrationClick() {
        float[] f = M.rotate(pointer.rotation, 0, 0, -1);
        if (calib == 0) {
            pointer.invertYaw = pointer.invertPitch = false;
            calibStart = aimedAt(dot(0));
            pointer.calibrate(calibStart);
        } else {
            float[] s = M.rotate(calibStart, 0, 0, -1);
            float right = (float) Math.toDegrees(M.wrap((float) (Math.atan2(f[0], -f[2]) - Math.atan2(s[0], -s[2]))));
            float up = (float) Math.toDegrees(Math.asin(M.clamp(f[1], -1, 1)) - Math.asin(M.clamp(s[1], -1, 1)));
            float moved = calib == 1 ? right : up;
            if (Math.abs(moved) < 7 || Math.abs(moved) < Math.abs(calib == 1 ? up : right)*.8f) { say(calib == 1 ? "Turn the remote to the right, then click" : "Tip the remote up, then click"); play(Host.CLOSE); return; }
            if (calib == 1) pointer.invertYaw = moved < 0; else pointer.invertPitch = moved < 0;
        }
        play(Host.TICK);
        if (++calib < 3) { calibCard.dirty(); return; }
        for (int i = 0; i < 4; i++) look.set("grip" + i, pointer.grip[i]);
        look.set("flipX", pointer.invertYaw ? 1 : 0); look.set("flipY", pointer.invertPitch ? 1 : 0);
        endCalibration("Done. Hold Home any time to centre the remote again.");
    }

    void changedLook() { lookChanged = true; }

    private void buttons() {
        if (calib >= 0) {
            if (!pointer.connected) endCalibration("The remote went to sleep. Try again.");
            else if (pointer.back || pointer.home) endCalibration("Calibration cancelled");
            return;
        }
        if (pointer.snap && shotIn < 0) countDown(false);
        if (pointer.film) {
            if (host.recordingSeconds() >= 0) host.record(false, false);
            else if (shotIn >= 0) cancelShot();
            else countDown(true);
        }
        if (pointer.home) {
            play(Host.TICK);
            if (game) { endGame(); sinceHome = 9; }
            else if (sinceHome < .5f) { sinceHome = 9; showOverview(); }     // the second of two quick presses
            else { sinceHome = 0; showHome(!home); }
        }
        if (pointer.back) {
            play(Host.TICK);
            Win w = theatre();
            if (game) endGame();
            else if (overview) leaveOverview();
            else if (w != null) leaveTheatre(w);
            else if (edit != null) stopEditing();
            else if (home && !windows.isEmpty()) showHome(false);
            else if (focus != null) {
                if (focus.kind == Win.COMPUTER) { if (over == focus.body) focus.content.rightClick(over.hitU, over.hitV); }
                else if (focus.content == null || !focus.content.back()) close(focus);
            }
        }
    }

    private void slowly(float dt) {
        if (flashFor > 0) flashFor -= dt;
        tick -= dt;
        if (tick > 0) return;
        tick = .5f;
        int left = host.controllerBattery();
        if (left > 20) warned = 101;
        if (left >= 0 && left <= 15 && warned > 15) { warned = left; say("The remote's battery is low: " + left + "%"); }
        String c = host.clock() + left + host.padBattery() + host.padName();
        Host.Today t = host.today();
        if (!c.equals(clock) || t.version != todayVersion) { clock = c; todayVersion = t.version; dock.dirty(); today.dirty(); }
        String told = host.news();
        if (told != null) say(told);
        if (host.recordingSeconds() >= 0 || wasRecording) { wasRecording = host.recordingSeconds() >= 0; dock.dirty(); if (captureFor > 0) captureBar.dirty(); }
        if (home) buildHome();
        for (Win w : windows) {
            if (w.panel instanceof Apps.Live) ((Apps.Live) w.panel).check();
            if (w.bar != null && w.kind == Win.MOVIE) w.bar.dirty();
            if (w.bar != null && w.kind == Win.WEB) ((Apps.WebBar) w.bar).check();
            if (w.content != null) w.handle.dirty();
        }
        alone = pointer.connected ? 0 : alone + .5f;
        String say = flashFor > 0 ? flash : listened ? (heardSoFar.isEmpty() ? "Listening…" : heardSoFar) : pointer.guessing && connectedFor > 0 && connectedFor < 9 && calib < 0 ? "Aim the remote ahead and hold its Home button" : pointer.connected || alone > 14 ? "" : !host.inHeadset() ? "Look at something and tap the screen" : host.controllerStatus();
        if (!say.isEmpty() && !say.equals(noteText)) { noteText = say; note.dirty(); }
        note.goal = say.isEmpty() || keysUp && flashFor <= 0 && !listened ? 0 : 1;
        saveTabs();
    }

    private boolean wasRecording;

    void say(String s) { flash = s; flashFor = 4; tick = 0; }

    // ------------------------------------------------------------ layout

    private Win theatre() { for (Win w : windows) if (w.theatre) return w; return null; }
    private boolean surrounding(Win w) { return w != null && w.kind == Win.MOVIE && w.mode >= Video.FULL_360 && ((Content.Movie) w.content).ready(); }
    private Win around() { if (!overview && lesson < 0) for (Win w : windows) if (surrounding(w) && !w.closing) return w; return null; }

    private void layout(float dt) {
        boolean game = this.game || calib >= 0 || lesson >= 0;     // these hide everything else
        int count = 0, slot = 0;
        for (Win w : windows) if (!w.closing) count++;
        if (count != openCount) { openCount = count; dock.dirty(); }
        if (overview && count == 0) overview = false;
        int cols = count <= 3 ? count : count == 4 ? 2 : 3, rows = count <= 3 ? 1 : 2;
        Win big = theatre(), around = around();
        boolean cinema = big != null || around != null;
        for (int i = windows.size()-1; i >= 0; i--) {
            Win w = windows.get(i);
            boolean only = (big == null || big == w) && (around == null || around == w);
            w.body.goal = w.closing || game || !only ? 0 : home ? .06f : 1;
            if (w.key.equals("practice")) w.body.goal = w.closing || lesson < 0 ? 0 : 1;
            if (overview && !w.closing) {
                int row = slot/cols, inRow = row == rows-1 ? count - row*cols : cols;
                float yaw = (slot % cols - (inRow-1)/2f)*25, low = rows == 1 ? -5 : row == 0 ? 7 : -14.5f;
                w.toSlot(yaw, low, 2.1f, .82f, rows == 1 ? .60f : .50f, dt);
                w.body.goal = 1;
                if (w.card == null) w.card = new Card(w);
                w.card.yaw = yaw; w.card.pitch = low - 2.1f; w.card.dist = 2.08f;
                slot++;
            }
            w.rise += ((overview && over != null && (over == w.body || over == w.card) ? 1 : 0) - w.rise)*Math.min(1, dt*12);
            if (w.card != null) { w.card.goal = overview && !w.closing ? 1 : 0; w.card.update(); w.card.animate(dt); }
            w.layout(look.curve, dt);
            boolean busy = w.kind == Win.MOVIE && ((Content.Movie) w.content).playing();
            boolean near = over == w.body || over == w.bar || over == w.handle;
            w.barShown = near || !busy ? 2.2f : w.barShown - dt;
            float bars = w.body.goal < .5f || overview ? 0 : busy && w.barShown <= 0 ? 0 : 1;
            if (w.handle != null) w.handle.goal = w == around ? 0 : bars;
            if (w.bar != null) w.bar.goal = bars;
            if (w.cover != null) {
                String m = w.content.message();
                if (w.recents != null) { w.recents.goal = w.recents.goal > .5f && w.body.goal > .5f && !overview ? 1 : 0; w.recents.animate(dt); }
                w.cover.goal = m == null || w.body.goal < .5f || overview ? 0 : 1;
                ((Cover) w.cover).set(m);
            }
            w.body.animate(dt);
            if (w.handle != null) w.handle.animate(dt);
            if (w.bar != null) w.bar.animate(dt);
            if (w.cover != null) w.cover.animate(dt);
            if (w.closing && w.body.shown < .03f) { destroy(w); windows.remove(i); }
        }
        dock.goal = game || cinema || keysUp ? 0 : 1;
        today.goal = home && look.widgets && !game ? 1 : 0;
        dots.goal = home && homePages > 1 && !game ? 1 : 0;
        keys.goal = keysUp && !home && !game ? 1 : 0;
        for (Tile t : tiles) { t.goal = home && !game && t.page == homePage ? 1 : 0; }
        calibCard.goal = calib >= 0 ? 1 : 0;
        countCard.goal = shotIn > CLEAR ? 1 : 0;
        if (shotIn >= 0) {                       // stays a little below where the viewer looks
            float[] d = M.rotate(M.qconj(Node.base), -head[8] - .25f*head[4], -head[9] - .25f*head[5], -head[10] - .25f*head[6]);
            countCard.yaw = (float) Math.toDegrees(Math.atan2(d[0], -d[2]));
            countCard.pitch = (float) Math.toDegrees(Math.asin(M.clamp(d[1]/(float) Math.sqrt(d[0]*d[0] + d[1]*d[1] + d[2]*d[2]), -1, 1)));
        }
        overviewBar.goal = overview ? 1 : 0;
        overviewBar.pitch = rows == 1 ? 15.5f : 24.5f;
        lessonCard.goal = lesson >= 0 ? 1 : 0;
        labels.goal = lesson >= 0 && lesson < LESSONS.length-1 ? 1 : 0;
        boolean picking = focus != null && focus.content != null && focus.kind == Win.WEB && focus.content.selecting() && held == null && !home && !game && !overview && !focus.closing;
        if (picking && !editPlaced) placeEditBar();
        editPlaced = picking || editPlaced && held == editBar;
        editBar.goal = editPlaced ? 1 : 0;
        captureBar.goal = captureFor > 0 && calib < 0 ? 1 : 0;
        volumeBar.goal = volumeFor > 0 && captureFor <= 0 && calib < 0 ? 1 : 0;
        if (volumeFor > 0 || captureFor > 0 || shotIn >= 0) note.goal = 0;
        tiltNow += (tilt - tiltNow)*Math.min(1, dt*10);
        Node.base = M.q(1, 0, 0, (float) Math.toRadians(tiltNow));
        float k = look.near;
        dock.slide(k, -33, -21); placeKeys(k); today.slide(k, -90, 90); dots.slide(k, -90, 90);
        note.slide(k, -26.5f, -13.5f); volumeBar.slide(k, -24.7f, -11.7f); captureBar.slide(k, -26.3f, -13.3f);
        for (Tile t : tiles) t.slide(k, -90, 90);
        Panel[] fixed = {dock, today, dots, keys, note, hud, results, calibCard, volumeBar, captureBar, countCard, overviewBar, lessonCard, labels, editBar};
        for (Panel p : fixed) if (p != null) { p.lift = -.10f*(1 - p.shown); p.update(); p.animate(dt); }
        for (Tile t : tiles) t.move(dt);
        boolean dim = look.dimApps && !home && !game && !overview && focus != null && !focus.closing && !focus.key.equals("places") && !focus.key.equals("settings");
        float bright = dim && over != dock && held != dock ? .30f : 1;
        dock.fade += (bright - dock.fade)*Math.min(1, dt*6);
        float want = around != null || lesson >= 0 ? 0 : overview ? .45f : big != null ? .13f : dim ? .38f : 1;
        dimNow += (want - dimNow)*Math.min(1, dt*3);
        glass.dim = dimNow*(.12f + .88f*look.light);
        for (Win w : windows) if (w.content != null) w.content.hear(M.wrap((float) Math.toRadians((w == around ? 0 : w.body.yaw) - headRight())), look.spatial);
    }

    /** Bottom to top. */
    private List<Node> layers() {
        List<Node> l = new ArrayList<>();
        if (home || !anyShown()) { addWindows(l); l.add(today); l.add(dots); l.addAll(tiles); }
        else { l.add(today); l.add(dots); l.addAll(tiles); addWindows(l); }
        l.add(editBar); l.add(note); l.add(dock); l.add(keys); l.add(volumeBar); l.add(captureBar); l.add(calibCard); l.add(countCard); l.add(overviewBar); l.add(labels); l.add(lessonCard);
        if (hud != null) l.add(hud);
        if (results != null) l.add(results);
        return l;
    }
    private boolean anyShown() { for (Win w : windows) if (w.body.goal > .5f) return true; return false; }
    private void addWindows(List<Node> l) {
        for (Win w : windows) {                  // the focused window is kept last
            l.add(w.body);
            if (w.cover != null) l.add(w.cover);
            if (w.recents != null) l.add(w.recents);
            if (w.card != null) l.add(w.card);
            if (w.bar != null) l.add(w.bar);
            if (w.handle != null) l.add(w.handle);
        }
    }

    // ------------------------------------------------------------ pointing

    private void aim() {
        if (pointer.pad) {
            rayO = new float[]{0, 0, 0};
            rayD = M.rotate(M.qmul(M.yaw((float) -Math.toRadians(cursorYaw)), M.q(1, 0, 0, (float) Math.toRadians(cursorPitch))), 0, 0, -1);
        } else if (pointer.connected) {
            rayO = hand(pointer.rotation);
            handPose = M.pose(pointer.rotation, rayO);
            rayD = M.rotate(M.qmul(pointer.rotation, M.q(1, 0, 0, (float) Math.toRadians(TILT))), 0, 0, -1);
        } else {
            rayO = new float[]{0, 0, 0};
            rayD = new float[]{-head[8], -head[9], -head[10]};
        }
        over = null;
        int gx = 0, gy = 0;
        float t = -1;
        List<Node> l = layers();
        for (int i = l.size()-1; i >= 0 && over == null; i--) {
            Node n = l.get(i);
            if (n.goal < .5f || n == note || n == hud || n == calibCard || n == countCard || n == labels || n instanceof Cover) continue;
            // A film playing all around has no surface to point at.
            if (around() != null && n == around().body) continue;
            t = n.hit(rayO, rayD);
            if (t > 0) { over = n; break; }
            Win w = n instanceof Panel && !(n instanceof Apps.Live) && !(n instanceof Apps.Settings) && !(n instanceof Apps.Computers) && !(n instanceof Apps.Practice) ? null : windowOf(n);
            if (w == null || n != w.body || w.theatre || overview) continue;
            float band = .06f*n.dist/2, corner = .16f*n.dist/2;
            if (Math.max(n.outX, n.outY) > band) continue;
            over = n; t = n.reach;
            if (n.outX > -corner) gx = n.hitU < .5f ? -1 : 1;
            if (n.outY > -corner) gy = n.hitV < .5f ? 1 : -1;
        }
        if (held == null) { gripX = gx; gripY = gy; } else { gripX = heldX; gripY = heldY; }
        boolean border = gripX != 0 || gripY != 0;
        Panel.Spot spot = over instanceof Panel && !border && !(overview && isBody(over)) ? ((Panel) over).spot() : null;
        for (Node n : l) if (n instanceof Panel) {
            Panel p = (Panel) n;
            Panel.Spot s = p == held && heldSpot != null ? heldSpot : p == over && held == null ? spot : null;
            if (s != null && (p.hot == null || p.hot.id != s.id) && pointer.connected && held == null) play(Host.HOVER);
            p.hot = s;
        }
        Lantern target = game && round && over == null ? lanternOnRay() : null;
        if (target != null) t = (float) Math.sqrt(target.x*target.x + target.y*target.y + target.z*target.z);
        overSomething = spot != null || overview && isBody(over) || target != null || border;
        reach = t > 0 ? t : 3.2f;
    }

    private boolean slidKeys;
    private Win slidOn;                          // its distance is being changed without holding the button

    private boolean isBody(Node n) { Win w = windowOf(n); return w != null && w.body == n; }

    private void press(float dt) {
        if (calib >= 0) { if (pointer.clicked) calibrationClick(); return; }
        boolean down = pointer.clicked, holding = pointer.held;
        Lantern target = game && round && over == null ? lanternOnRay() : null;
        if (!pointer.connected) {                      // look at something for a moment to choose it
            if (autoUp) { autoUp = false; release(); }
            Panel.Spot s = over instanceof Panel ? ((Panel) over).spot() : null;
            // Moving and resizing by looking would only happen by accident.
            if (over instanceof Handle && s != null && s.id != 1 && s.id != 5 && s.id != 6) s = null;
            Object key = !host.inHeadset() ? null : target != null ? target : s != null ? System.identityHashCode(over) + ":" + s.id : null;
            if (key == null || !key.equals(dwellKey)) dwell = 0;
            else if (dwell >= 0) { dwell += dt/(target != null ? .35f : 1.4f); if (dwell >= 1) { dwell = -1; down = true; autoUp = true; } }
            dwellKey = key;
            boolean finger = host.screenTouched();
            if (finger) { down = !fingerWas; autoUp = false; dwell = -1; }
            fingerWas = finger;
            holding = autoUp || finger;
        } else dwell = 0;

        if (down) {
            if (target != null) { pop(target); return; }
            pressDown();
        } else if (held != null && holding) drag(dt);
        else if (held != null) release();
        else if (over != null && !gripping()) hover();

        // The bar moves out from under the beam as its distance changes, so it stays the target until the finger lifts.
        if (slidOn != null && (!pointer.touching || down || slidOn.closing)) { if (!slidOn.closing) { clearDock(slidOn); remember(slidOn); } slidOn = null; }
        if (!pointer.touching || down) slidKeys = false;
        if (slidOn != null && held == null) { setDistance(slidOn, slidOn.body.dist*(1 - pointer.slideY*1.1f)); return; }
        if (slidKeys && held == null) { moveKeys(keys.yaw, keys.pitch, keys.dist*(1 - pointer.slideY*1.1f)); return; }
        if (pointer.connected && held == null && !pointer.held && !gripping()) {
            Win w = windowOf(over);
            if (overview) { if (w != null && pointer.swipeY < 0) close(w); return; }
            if (w != null && over == w.body && w.content != null && w.kind != Win.MOVIE) {
                if (Math.abs(pointer.slideX) + Math.abs(pointer.slideY) > .002f)
                    w.content.scroll(over.hitU, over.hitV, -pointer.slideX*.9f, -pointer.slideY*.9f);
            } else if (w != null && over == w.handle && w.handle.spot() != null && w.handle.spot().id == 4 && !w.theatre && Math.abs(pointer.slideY) > .002f) {
                w.settle();
                slidOn = w;
            } else if (over == keys && keys.spot() != null && keys.spot().id == Keyboard.MOVE && Math.abs(pointer.slideY) > .002f) {
                slidKeys = true;
            } else if (pointer.swipeX != 0) {
                if (home) turnHome(-(int) pointer.swipeX);
                else if (over instanceof Apps.Live) ((Apps.Live) over).swipe(-(int) pointer.swipeX);
                else if (w != null && w.panel instanceof Apps.Live) ((Apps.Live) w.panel).swipe(-(int) pointer.swipeX);
                else { Win m = w != null && w.kind == Win.MOVIE ? w : around(); if (m != null) skip(m, (int) (10000*pointer.swipeX)); }
            }
        }
    }

    Win windowOf(Node n) {
        if (n != null) for (Win w : windows) if (n == w.body || n == w.bar || n == w.handle || n == w.cover || n == w.card || n == w.recents) return w;
        return null;
    }

    private void focusOn(Win w) {
        if (w == null || focus == w) return;
        stopEditing();
        focus = w;
        windows.remove(w); windows.add(w);
    }

    private boolean gripping() { return gripX != 0 || gripY != 0; }

    private void pressDown() {
        Win a = around();
        if (over == null) {
            if (overview) leaveOverview();
            if (a != null) { ((Content.Movie) a.content).toggle(); a.barShown = 3; }
            return;
        }
        Win w = windowOf(over);
        if (overview && isBody(over)) { play(Host.TICK); bring(w); return; }
        if (w != null && !overview) w.settle();
        if (!overview) focusOn(w);
        held = over;
        heldSpot = null;
        heldX = gripX; heldY = gripY;
        if (gripping()) { play(Host.TICK); startResize(w); return; }
        if (over instanceof Panel) {
            Panel p = (Panel) over;
            heldSpot = p.spot();
            if (heldSpot == null) return;
            p.press = 1;
            play(Host.TICK);
            if (w != null && p == w.handle) { startMove(w); return; }
            if (p == keys && heldSpot.id == Keyboard.MOVE) { float[] g = onSphere(keys.dist); grabYaw = keys.yaw - g[0]; grabPitch = keys.pitch - g[1]; return; }
            if (heldSpot.drag) { drag(0); return; }
            p.click(heldSpot.id);
        } else if (w != null) {
            if (w.kind == Win.MOVIE) ((Content.Movie) w.content).toggle();
            else w.content.pointer(Content.DOWN, over.hitU, over.hitV);
        }
    }

    private void drag(float dt) {
        Win w = windowOf(held);
        if (heldX != 0 || heldY != 0) { resize(w); return; }
        if (held instanceof Panel && heldSpot != null) {
            Panel p = (Panel) held;
            if (w != null && p == w.handle) { if (heldSpot.id == 7) { pull(w); return; } move(w); return; }
            if (p == keys && heldSpot.id == Keyboard.MOVE) {
                float[] a = onSphere(keys.dist);
                moveKeys(a[0] + grabYaw, a[1] + grabPitch, pointer.touching ? keys.dist*(1 - pointer.slideY*.9f) : keys.dist);
                return;
            }
            p.hit(rayO, rayD);                     // sets hitU even when the pointer slides off the end
            if (heldSpot.drag) p.drag(heldSpot.id, M.clamp((p.hitU*p.w - heldSpot.x - 32)/(heldSpot.w - 64), 0, 1));
        } else if (w != null && w.content != null && w.kind != Win.MOVIE) {
            held.hit(rayO, rayD);
            w.content.pointer(Content.MOVE, M.clamp(held.hitU, 0, 1), M.clamp(held.hitV, 0, 1));
        }
    }

    private void release() {
        Win w = windowOf(held);
        if (heldX != 0 || heldY != 0) { applySize(w); remember(w); }
        else if (w != null && held == w.body && w.content != null && w.kind != Win.MOVIE) w.content.pointer(Content.UP, M.clamp(held.hitU, 0, 1), M.clamp(held.hitV, 0, 1));
        if (w != null && held == w.handle && heldSpot != null) {
            if (heldSpot.id == 7) clearDock(w);
            remember(w);
        }
        held = null; heldSpot = null;
        heldX = heldY = 0;
    }

    private void hover() {
        Win w = windowOf(over);
        if (w == null || over != w.body || w.content == null || overview) return;
        if (w.kind == Win.COMPUTER) w.content.pointer(Content.MOVE, over.hitU, over.hitV);
        if (w.kind != Win.MOVIE && w.content.takeKeyboardRequest()) { focusOn(w); showKeys(true); }
    }

    // ------------------------------------------------------------ moving windows

    private float[] onSphere(float dist) {
        float[] back = M.qconj(Node.base), rayO = M.rotate(back, this.rayO[0], this.rayO[1], this.rayO[2]), rayD = M.rotate(back, this.rayD[0], this.rayD[1], this.rayD[2]);
        float b = rayO[0]*rayD[0]+rayO[1]*rayD[1]+rayO[2]*rayD[2], c = rayO[0]*rayO[0]+rayO[1]*rayO[1]+rayO[2]*rayO[2]-dist*dist;
        float t = -b + (float) Math.sqrt(Math.max(0, b*b - c));
        float x = rayO[0]+rayD[0]*t, y = rayO[1]+rayD[1]*t, z = rayO[2]+rayD[2]*t;
        return new float[]{(float) Math.toDegrees(Math.atan2(x, -z)), (float) Math.toDegrees(Math.asin(M.clamp(y/dist, -1, 1)))};
    }

    private void startMove(Win w) {
        if (heldSpot.id == 1) { close(w); held = null; return; }
        if (heldSpot.id == 5) { showKeys(true); held = null; return; }
        if (heldSpot.id == 3) { reshape(w); held = null; return; }
        if (heldSpot.id == 6) { w.content.mute(!w.content.muted()); ((Handle) w.handle).repaint(); say(w.content.muted() ? "This window is muted" : "Sound is back on"); held = null; return; }
        float[] a = onSphere(w.body.dist);
        if (heldSpot.id == 7) { if (w.theatre) { held = null; return; } grabY = a[1]; grabW = w.body.dist; return; }
        grabYaw = w.body.yaw - a[0]; grabPitch = w.body.pitch - a[1];
        if (heldSpot.id == 2) { heldX = 1; heldY = -1; startResize(w); }
    }

    private void startResize(Win w) {
        float[] a = onSphere(w.body.dist);
        grabX = a[0]; grabY = a[1]; grabW = w.body.width; grabH = w.body.height;
        yaw0 = w.body.yaw; pitch0 = w.body.pitch;
    }

    /** The dragged edge follows the pointer and the opposite edge stays where it is. */
    private void resize(Win w) {
        float[] a = onSphere(w.body.dist);
        float k = (float) Math.toRadians(1)*w.body.dist;
        float dx = (float) Math.toDegrees(M.wrap((float) Math.toRadians(a[0] - grabX)))*k*heldX, dy = (a[1] - grabY)*k*heldY;
        Node b = w.body;
        if (w.freeShape()) { b.width = M.clamp(grabW + dx, .45f, 4.2f); b.height = M.clamp(grabH + dy, .4f, 2.6f); }
        else {
            float s = heldX != 0 && heldY != 0 ? Math.max(1 + dx/grabW, 1 + dy/grabH) : 1 + (heldX != 0 ? dx/grabW : dy/grabH);
            b.width = M.clamp(grabW*s, .5f, w.panel != null ? 2.8f : 5);
            b.height = grabH*b.width/grabW;
        }
        b.yaw = w.yawGoal = yaw0 + heldX*(b.width - grabW)/2/k;
        b.pitch = pitch0 + heldY*(b.height - grabH)/2/k;
    }

    private void move(Win w) {
        float[] a = onSphere(w.body.dist);
        w.body.yaw = w.yawGoal = a[0] + grabYaw;
        w.body.pitch = M.clamp(a[1] + grabPitch, -35, 60);
        if (pointer.touching && pointer.slideY != 0) {  // slide on the touchpad to push or pull
            setDistance(w, w.body.dist*(1 - pointer.slideY*.9f));
        }
    }

    private static final float NEAREST = .8f, FURTHEST = 6;
    /** The window keeps its real size, so it looks bigger up close and smaller far away. */
    private static void setDistance(Win w, float d) { w.body.dist = M.clamp(d, NEAREST, FURTHEST); }
    /** Pointing up pushes the window away, pointing down brings it closer. */
    private void pull(Win w) { setDistance(w, grabW*(float) Math.exp((onSphere(2)[1] - grabY)*.05f)); }

    // ------------------------------------------------------------ keyboard and text

    private void placeKeys(float k) {
        float d = look.get("keys.d", 0);
        if (d > 0) { keys.dist = d; keys.yaw = look.get("keys.y", 0); keys.pitch = look.get("keys.p", -34); }
        else keys.slide(k, -38, -28);
    }
    private void moveKeys(float yaw, float pitch, float dist) {
        look.set("keys.y", yaw); look.set("keys.p", M.clamp(pitch, -60, 50)); look.set("keys.d", M.clamp(dist, .7f, 3));
    }
    /** Back below the windows. */
    void keysHome() { look.set("keys.d", 0); }

    /** Just above the spot that was held. */
    private void placeEditBar() {
        float[] at = M.rotate(M.qconj(Node.base), rayO[0]+rayD[0]*reach, rayO[1]+rayD[1]*reach, rayO[2]+rayD[2]*reach);
        float d = Math.max(.7f, (float) Math.sqrt(at[0]*at[0]+at[1]*at[1]+at[2]*at[2]) - .06f);
        editBar.dist = d;
        editBar.width = .36f*d; editBar.height = editBar.width*editBar.h/editBar.w;
        editBar.yaw = (float) Math.toDegrees(Math.atan2(at[0], -at[2]));
        editBar.pitch = (float) Math.toDegrees(Math.atan2(at[1], Math.hypot(at[0], at[2]))) + 5.2f;
    }

    void edit(int what) {
        if (focus == null || focus.content == null) return;
        focus.content.edit(what);
        if (what == Content.COPY) say("Copied"); else if (what == Content.CUT) say("Cut");
    }

    void paste() {
        if (edit == null) { edit(Content.PASTE); return; }
        String c = host.clipboard().trim().replaceAll("\\s+", " ");
        if (c.isEmpty()) say("Nothing has been copied yet"); else type(c);
    }

    float brightness() { return look.screen; }


    private static final float WEB_PX = 640;       // pixels per metre at 2 m
    /** Largest page layout; the browser's display always has this size. */
    public static final int WEB_MAX_W = 1920, WEB_MAX_H = 1280;

    private void applySize(Win w) {
        if (!w.freeShape()) return;
        float k = WEB_PX*2/w.body.dist, pw = Math.max(400, w.body.width*k), ph = Math.max(320, w.body.height*k);
        float fit = Math.min(1, Math.min(WEB_MAX_W/pw, WEB_MAX_H/ph));
        w.content.resize(Math.round(pw*fit), Math.round(ph*fit));
    }

    private static final float[][] WEB_SIZES = {{1.95f, 1.2f}, {2.7f, 1.35f}, {1.15f, 1.7f}};
    private static final float[] APP_WIDTHS = {.66f, 1.6f, 2.5f};
    private static final int[][] APP_PIXELS = {{720, 1440}, {1280, 832}, {1760, 960}};
    private static final String[] WEB_NAMES = {"Standard", "Wide", "Tall"}, APP_NAMES = {"phone", "tablet", "large"};

    /** Steps through ready-made sizes. An app closes and opens again, because reshaping a live app display can crash the phone. */
    private void reshape(Win w) {
        w.preset = (w.preset + 1) % 3;
        if (w.kind == Win.WEB) {
            w.body.width = WEB_SIZES[w.preset][0]*w.body.dist/2.05f;
            w.body.height = WEB_SIZES[w.preset][1]*w.body.dist/2.05f;
            say(WEB_NAMES[w.preset] + " size");
            applySize(w);
        } else {
            w.content.close();
            w.content = host.openApp(w.key.substring(4), APP_PIXELS[w.preset][0], APP_PIXELS[w.preset][1]);
            w.body.width = APP_WIDTHS[w.preset]*w.body.dist/2;
            look.set(w.key + ".s", w.preset);
            say("Opening again in " + APP_NAMES[w.preset] + " size");
        }
        clearDock(w);
        remember(w);
    }

    /** Lifts a window whose handle would end up behind the dock. */
    private void clearDock(Win w) {
        float h = w.content != null && !w.freeShape() ? w.body.width/w.aspect() : w.body.height;
        float below = (float) Math.toDegrees(Math.atan((h/2 + .11f*w.body.dist/2.1f)/w.body.dist)) + (w.kind == Win.MOVIE ? 6 : 0);
        w.body.pitch = Math.max(w.body.pitch, below + dock.pitch + 5);
    }

    private void remember(Win w) {
        if (w.theatre || w.key.equals("practice")) return;
        look.set(w.key + ".w", w.body.width/w.body.dist); look.set(w.key + ".h", w.body.height/w.body.dist);
        look.set(w.key + ".d", w.body.dist); look.set(w.key + ".p", w.body.pitch);
    }

    // ------------------------------------------------------------ opening and closing

    void showHome(boolean on) {
        leaveOverview();
        home = on || windows.isEmpty();
        if (home) { stopEditing(); keysUp = false; builtFrom = -1; tick = 0; }
    }

    /** All open windows next to each other. */
    void showOverview() {
        boolean any = false;
        for (Win w : windows) any |= !w.closing;
        if (!any) { say("Nothing is open yet"); return; }
        Win t = theatre();
        if (t != null) leaveTheatre(t);
        stopEditing();
        keysUp = home = false; captureFor = 0;
        overview = true;
        play(Host.OPEN);
    }

    private void leaveOverview() {
        if (!overview) return;
        overview = false;
        for (Win w : windows) w.leaveSlot();
        if (focus != null && Math.abs(focus.yawGoal) > 20) bring(focus);
    }

    void showKeys(boolean on) { keysUp = on; if (on) home = false; if (!on) stopEditing(); }
    void stopEditing() { if (edit != null) { edit = null; if (focus != null && focus.bar != null) focus.bar.dirty(); } }

    Win find(String key) { for (Win w : windows) if (w.key.equals(key) && !w.closing) return w; return null; }

    /** Puts a new window in front; whatever was there makes room. */
    Win open(int kind, String key, Content c, Panel p, float width, float height, float dist) {
        leaveOverview();
        boolean practice = key.equals("practice");
        int n = 0;
        for (Win w : windows) if (!w.closing) n++;
        if (n >= MAX_WINDOWS && !practice) for (Win w : windows) if (!w.closing) { close(w); break; }
        Win w = new Win(kind, key, c, p);
        w.body.dist = M.clamp(look.get(key + ".d", dist), NEAREST, FURTHEST);
        w.body.width = M.clamp(look.get(key + ".w", width/dist), .2f, 3)*w.body.dist;
        w.body.height = p != null ? w.body.width*p.h/p.w : M.clamp(look.get(key + ".h", height/dist), .15f, 2)*w.body.dist;
        w.body.pitch = look.get(key + ".p", kind == Win.WEB ? -1 : 2);
        w.handle = new Handle(w);
        if (c != null) w.cover = new Cover();
        float half = halfAngle(w);
        if (!practice) for (Win o : windows) if (!o.closing && Math.abs(o.yawGoal) < half + halfAngle(o)) {
            float side = freeSide(w, o);
            o.yawGoal = side;
        }
        clearDock(w);
        windows.add(w);
        stopEditing();
        focus = w;
        home = false;
        play(Host.OPEN);
        return w;
    }

    private static float halfAngle(Win w) { return (float) Math.toDegrees(w.angle()) + 2; }

    private float freeSide(Win front, Win o) {
        float base = halfAngle(front) + halfAngle(o);
        for (int k = 0; k < 5; k++) for (int s = -1; s <= 1; s += 2) {
            float y = s*(base + k*28);
            boolean clear = true;
            for (Win q : windows) if (q != o && !q.closing && Math.abs(q.yawGoal - y) < halfAngle(q) + halfAngle(o) - 6 && Math.abs(q.yawGoal) > 5) clear = false;
            if (clear) return y;
        }
        return base + 90;
    }

    /** Lines up all windows side by side, the focused one in the middle. */
    void tidy() {
        leaveOverview();
        for (Win w : windows) w.settle();
        keysHome();
        float left = 0, right = 0;
        boolean first = true;
        for (int i = windows.size()-1; i >= 0; i--) {
            Win w = windows.get(i);
            float h = halfAngle(w);
            w.body.pitch = w.kind == Win.WEB ? -1 : 2;
            if (first) { w.yawGoal = 0; left = -h; right = h; first = false; }
            else if (-left <= right) { w.yawGoal = left - h; left -= 2*h; }
            else { w.yawGoal = right + h; right += 2*h; }
        }
        home = false;
        if (windows.isEmpty()) { home = true; say("Open something first, then this lines up your windows"); }
    }

    void close(Win w) {
        if (w.theatre) leaveTheatre(w);
        if (w.kind == Win.WEB && !w.closing) closed(((Content.Web) w.content).tabs());
        w.closing = true;
        if (playing == w.content) playing = null;
        play(Host.CLOSE);
        if (focus == w) {
            stopEditing();
            focus = null;
            for (Win o : windows) if (!o.closing) focus = o;
            if (focus != null && Math.abs(focus.yawGoal) > 20 && Math.abs(w.yawGoal) < 20) focus.yawGoal = 0;
            keysUp = false;
        }
        boolean any = false;
        for (Win o : windows) any |= !o.closing;
        if (!any) showHome(true);
    }

    private void destroy(Win w) {
        if (w.content != null) w.content.close();
        for (Panel p : new Panel[]{w.panel, w.handle, w.bar, w.cover, w.card, w.recents}) if (p != null) p.release();
    }

    /** The headset is coming off or the app is going away. */
    public void closeAll() { playing = null; for (Win w : windows) destroy(w); windows.clear(); focus = null; home = true; keysUp = overview = false; lesson = -1; }

    /** Ends network connections when the activity is destroyed; there is no GL context any more. */
    public void disconnect() { for (Win w : windows) if (w.content instanceof Vnc) ((Vnc) w.content).disconnect(); }

    void openPlaces() { Win w = find("places"); if (w != null) bring(w); else open(Win.PANEL, "places", null, new Apps.Places(this), 1.7f, 0, 2.1f); }
    void openSettings() { Win w = find("settings"); if (w != null) bring(w); else open(Win.PANEL, "settings", null, new Apps.Settings(this), 1.25f, 0, 2.0f); }
    void openGuide() { Win w = find("guide"); if (w != null) bring(w); else open(Win.PANEL, "guide", null, new Apps.Guide(this), 1.36f, 0, 2.1f); }
    void openCinema() { Win w = find("cinema"); if (w != null) bring(w); else open(Win.PANEL, "cinema", null, new Apps.Library(this), 2.0f, 0, 2.2f); }
    void openComputers() {
        List<Host.Computer> c = host.computers();
        if (c.size() == 1) { openComputer(c.get(0)); return; }
        Win w = find("computers"); if (w != null) bring(w); else open(Win.PANEL, "computers", null, new Apps.Computers(this), 1.4f, 0, 2.0f);
    }
    void bring(Win w) {
        if (overview) { overview = false; for (Win o : windows) o.leaveSlot(); }
        home = false; focusOn(w); for (Win o : windows) if (o != w && Math.abs(o.yawGoal) < halfAngle(w) + halfAngle(o)) o.yawGoal = freeSide(w, o); w.yawGoal = 0; }

    /** Name under which a site's own choice of layout is kept. */
    static String site(String address) { return "site." + (address == null ? "" : address.replaceFirst("(?i)^https?://(www\\.)?", "").replaceFirst("[/?#].*", "").toLowerCase(java.util.Locale.ROOT)); }

    void switchLayout(Content.Web c) {
        boolean on = !c.isDesktop();
        look.set(site(c.url()), on ? 1 : 0);
        c.desktop(on);
        say(on ? "Computer version of this site" : "Tablet version of this site");
    }

    void pagesChanged() { for (Win w : windows) if (w.kind == Win.WEB) ((Content.Web) w.content).dark(look.dark); }
    void textChanged() { for (Win w : windows) if (w.kind == Win.WEB) ((Content.Web) w.content).textSize(Math.round(look.text*100)); }

    // ------------------------------------------------------------ tabs and earlier pages

    /** An address the way people say it. */
    static String short_(String a) { return a == null ? "" : a.replaceFirst("(?i)^https?://(www\\.)?", "").replaceFirst("/$", ""); }

    void newTab(Win w, String address) {
        stopEditing();
        if (!((Content.Web) w.content).newTab(address)) say("Close a tab first. There's room for eight.");
        play(Host.OPEN);
    }

    void closeTab(Win w, int i) {
        Content.Web c = (Content.Web) w.content;
        String[][] t = c.tabs();
        if (i >= t.length || t.length < 2) return;
        stopEditing();
        closed(new String[][]{t[i]});
        c.closeTab(i);
        play(Host.CLOSE);
    }

    void toggleRecents(Win w) {
        if (w.recents == null) { w.recents = new Apps.Recents(this, w); w.recents.goal = 0; }
        w.recents.goal = w.recents.goal > .5f ? 0 : 1;
        w.recents.dirty();
        w.bar.dirty();
    }

    /** Puts pages at the top of a kept list, each address once. */
    private void remember(String list, List<String[]> pages, int most) {
        List<String[]> l = new ArrayList<>(host.pages(list));
        boolean changed = false;
        for (int k = pages.size()-1; k >= 0; k--) {
            String[] p = pages.get(k);
            if (p[1] == null || !p[1].startsWith("http")) continue;
            for (int i = l.size()-1; i >= 0; i--) if (l.get(i)[1].equals(p[1])) l.remove(i);
            l.add(0, new String[]{p[0] == null ? "" : p[0], p[1]});
            changed = true;
        }
        while (l.size() > most) l.remove(l.size()-1);
        if (changed) host.setPages(list, l);
    }

    private void closed(String[][] tabs) { remember("closed", java.util.Arrays.asList(tabs), 20); }
    void visited(Content.Web c) { if (c.title() != null && !c.title().isEmpty()) remember("history", java.util.Collections.singletonList(new String[]{c.title(), c.url()}), 60); }

    /** Written down as they change, because VR can end at any moment. */
    private void saveTabs() {
        List<String[]> l = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (Win w : windows) if (w.kind == Win.WEB && !w.closing) for (String[] t : ((Content.Web) w.content).tabs()) { l.add(t); b.append(t[0]).append(t[1]).append('|'); }
        if (b.toString().equals(openTabs)) return;
        openTabs = b.toString();
        host.setPages("open", l);
    }

    void openWeb(String address) {
        float d = 2.1f;
        Content.Web c = host.openWeb(address, look.get(site(address), look.desktop ? 1 : 0) > .5f, Math.round(look.text*100));
        c.dark(look.dark);
        Win w = open(Win.WEB, "web", c, null, 1.95f, 1.2f, d);
        w.bar = new Apps.WebBar(this, w, c);
        w.barAbove = 1;
        applySize(w);
    }

    void openApp(Host.App a) {
        Win already = find("app." + a.id);
        if (already != null) { bring(already); return; }
        String notice = host.appsNotice();
        if (notice != null) { say(notice); return; }
        boolean desktop = a.id.isEmpty();                    // no app: Android's own desktop
        int size = (int) M.clamp(look.get("app." + a.id + ".s", desktop ? 2 : 0), 0, 2);
        Content c = host.openApp(a.id, APP_PIXELS[size][0], APP_PIXELS[size][1]);
        Win w = open(Win.APP, "app." + a.id, c, null, APP_WIDTHS[size], 1, 2);
        w.preset = size;
        w.body.radius = .045f;
    }

    void openComputer(Host.Computer c) { open(Win.COMPUTER, "pc", host.openComputer(c), null, 2.5f, 1.4f, 2.1f); }

    void openVideo(Video v) {
        Win old = find("movie");
        if (old != null) { destroy(old); windows.remove(old); if (focus == old) focus = null; }
        Content.Movie m = host.openVideo(v);
        Win w = open(Win.MOVIE, "movie", m, null, 2.3f, 1.3f, 2.4f);
        w.mode = v.guessMode();
        w.bar = new Apps.MovieBar(this, w, m);
    }

    void skip(Win w, int ms) {
        Content.Movie m = (Content.Movie) w.content;
        if (m.ready()) m.seek((int) M.clamp(m.position() + ms, 0, m.duration()));
        w.barShown = 3;
    }

    private float beforeW, beforeD, beforeP, beforeY;
    void enterTheatre(Win w) {
        beforeW = w.body.width; beforeD = w.body.dist; beforeP = w.body.pitch; beforeY = w.yawGoal;
        w.theatre = true;
        w.body.dist = 4.6f; w.body.pitch = 6; w.yawGoal = 0;
        w.body.width = Math.min(5.6f, 3.1f*w.aspect());
    }
    void leaveTheatre(Win w) { w.theatre = false; w.body.width = beforeW; w.body.dist = beforeD; w.body.pitch = beforeP; w.yawGoal = beforeY; }

    // ------------------------------------------------------------ typing

    void type(String s) {
        if (edit != null) { edit += s; focus.bar.dirty(); }
        else if (focus != null && focus.content != null) focus.content.text(s);
    }

    void key(int k) {
        if (edit != null) {
            if (k == Content.BACKSPACE) { if (!edit.isEmpty()) edit = edit.substring(0, edit.offsetByCodePoints(edit.length(), -1)); focus.bar.dirty(); }
            else if (k == Content.ENTER) { String e = edit; edit = null; keysUp = false; if (!e.trim().isEmpty()) ((Content.Web) focus.content).open(address(e)); focus.bar.dirty(); }
            else if (k == Content.ESCAPE) { stopEditing(); }
        } else if (focus != null && focus.content != null) focus.content.key(k);
    }

    /** What people type into an address bar: an address, or words to search for. */
    static String address(String s) {
        s = s.trim();
        if (s.matches("(?i)https?://.*")) return s;
        if (!s.contains(" ") && s.matches("(?i)[^/]+\\.[a-z]{2,}(:\\d+)?(/.*)?")) return "https://" + s;
        if (!s.contains(" ") && s.matches("(?i)(localhost|\\d+\\.\\d+\\.\\d+\\.\\d+)(:\\d+)?(/.*)?")) return "http://" + s;
        StringBuilder q = new StringBuilder("https://www.google.com/search?q=");
        try { q.append(java.net.URLEncoder.encode(s, "UTF-8")); } catch (java.io.UnsupportedEncodingException e) { return s; }
        return q.toString();
    }

    // ------------------------------------------------------------ home screen

    private void turnHome(int by) {
        int n = (int) M.clamp(homePage + by, 0, homePages-1);
        if (n != homePage) { homePage = n; dots.dirty(); }
    }

    private static final int COLS = 5, ROWS = 3;

    private void buildHome() {
        List<Host.App> apps = host.apps();
        List<String[]> marks = host.bookmarks();
        final boolean real = host.appsNotice() == null;      // otherwise only apps that also have a website
        int from = (real ? 5 : 0) + (apps == null ? 0 : apps.size()*31 + 1) + marks.hashCode()*7;
        for (Host.App a : apps == null ? new ArrayList<Host.App>() : apps) if (a.icon != null) from += 1009;
        from = from*2 + 1;
        if (from == builtFrom) return;
        builtFrom = from;
        for (Tile t : tiles) t.release();
        tiles.clear();
        String[] n = {"Browser", "Cinema", "Computer", "Places", "Settings", "Lanterns", "Guide", "Leave VR"};
        int[] g = {Glyph.GLOBE, Glyph.FILM, Glyph.SCREEN, Glyph.PLACE, Glyph.TUNE, Glyph.LANTERN, Glyph.REMOTE, Glyph.EXIT};
        int[][] c = {{0xFF4FA8FF, 0xFF1C5FE0}, {0xFFFF8A6B, 0xFFE2415A}, {0xFF8E9BFF, 0xFF5146D8}, {0xFF6FE0B0, 0xFF169B8A}, {0xFFA9B2C4, 0xFF5D667A}, {0xFFFFC766, 0xFFF0823A}, {0xFFF58BC4, 0xFFC04A9A}, {0xFF59607A, 0xFF2C3146}};
        int i = 0;
        for (int k = 0; k < n.length; k++) { final int what = k; add(new Tile(n[k], g[k], c[k][0], c[k][1], null) { @Override void run() { builtIn(what); } }, i++); }
        int[][] tint = {{0xFFE96C8A, 0xFFB03A78}, {0xFF56C5D8, 0xFF2580A8}, {0xFFB58CF2, 0xFF7447C8}, {0xFF8CCB6A, 0xFF3F9152}};
        for (final String[] m : marks) {
            if (i >= COLS*ROWS) break;
            int[] q = tint[Math.abs(m[0].hashCode()) % tint.length];
            add(new Tile(m[0], -1, q[0], q[1], null) { @Override void run() { openWeb(m[1]); } }, i++);
        }
        if (apps != null) {
            i = COLS*ROWS;
            for (final Host.App a : apps) if (real || a.web != null) add(new Tile(a.name, -1, 0xFF59607A, 0xFF2C3146, a.icon) {
                @Override void run() { if (real) openApp(a); else { say("Opening the " + a.name + " website"); openWeb(a.web); } }
            }, i++);
        }
        homePages = Math.max(1, (i + COLS*ROWS - 1)/(COLS*ROWS));
        homePage = Math.min(homePage, homePages-1);
        dots.dirty();
    }

    private void add(Tile t, int i) {
        int slot = i % (COLS*ROWS);
        t.page = i/(COLS*ROWS);
        t.place((slot % COLS - (COLS-1)/2f)*9.6f, 14.5f - (slot/COLS)*10.4f, 2.05f);
        t.shown = 0;
        tiles.add(t);
    }

    private void builtIn(int k) {
        if (k == 0) openWeb("https://www.google.com"); else if (k == 1) openCinema(); else if (k == 2) openComputers(); else if (k == 3) openPlaces();
        else if (k == 4) openSettings(); else if (k == 5) startGame(); else if (k == 6) openGuide(); else host.exitVr();
    }

    /** Round icon that rises towards the viewer when pointed at. */
    private abstract class Tile extends Panel {
        final String name; final int glyph, top, bottom; final Object image;
        int page; float rise;
        Tile(String name, int glyph, int top, int bottom, Object image) {
            super(240, 264, .285f);
            this.name = name; this.glyph = glyph; this.top = top; this.bottom = bottom; this.image = image;
            glass = false; radius = 0;
        }
        abstract void run();
        @Override void click(int id) { run(); }
        void move(float dt) {
            rise += ((hot != null ? 1 : 0) - rise)*Math.min(1, dt*12);
            lift = .10f*rise - .12f*(1 - shown);
            update();
            animate(dt);
        }
        @Override void paint(Paint2D p) {
            float x = w/2f, y = 98, r = 84;
            spots.add(new Spot(1, x-r, y-r, r*2, r*2, r, false));
            for (int k = 5; k > 0; k--) p.circle(x, y+5, r + k*2.4f, 0x0B000000);
            if (image != null) p.image(image, x-r, y-r, r*2, r*2, r);
            else {
                p.grad(x-r, y-r, r*2, r*2, r, top, bottom);
                p.ring(x, y, r-1.5f, 3, 0x40FFFFFF);
                if (glyph >= 0) Glyph.draw(p, glyph, x, y, 41, 0xFFFFFFFF);
                else p.text(name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT), x, y+31, 88, 0xFFFFFFFF, true, Paint2D.CENTER, 160);
            }
            // a soft dark edge keeps labels readable over bright skies
            for (int k = 1; k <= 3; k++) p.text(name, x, 233+k, 28, 0x38000000, true, Paint2D.CENTER, w-8);
            p.text(name, x, 233, 28, TEXT, true, Paint2D.CENTER, w-8);
        }
    }

    private final class Dots extends Panel {
        Dots() { super(420, 60, .36f); radius = .026f; }
        @Override void paint(Paint2D p) {
            float step = Math.min(44, (w-60f)/homePages);
            for (int i = 0; i < homePages; i++) {
                float x = w/2f + (i - (homePages-1)/2f)*step;
                area(i, x-step/2, 0, step, h, 30);
                p.circle(x, h/2f, i == homePage ? 10 : 7, i == homePage ? TEXT : FAINT);
            }
        }
        @Override void click(int id) { homePage = id; dirty(); }
    }

    private final class Dock extends Panel {
        Dock() { super(900, 160, 1.096f); radius = .0974f; }
        @Override void paint(Paint2D p) {
            int remote = host.controllerBattery();
            boolean low = remote >= 0 && remote <= 20;           // otherwise the home screen has the batteries
            fit(p, host.clock(), 60, low ? 76 : 97, 48, TEXT, true, LEFT(), 270);
            if (low) { Glyph.draw(p, Glyph.REMOTE, 73, 116, 15, charge(remote)); p.text(remote + "%", 94, 126, 28, charge(remote), true, LEFT(), 100); }
            p.line(2, 0x30FFFFFF, 366, 44, 366, 116);
            int[] id = {0, 1, 4, 2}, g = {Glyph.GRID, Glyph.LAYOUT, Glyph.CAMERA, Glyph.TUNE};
            String[] l = {"Home", "Apps", "Capture", "Settings"};
            for (int i = 0; i < id.length; i++) {
                float x = 448 + i*122;
                area(id[i], x-60, 14, 120, 132, 46);
                boolean live = id[i] == 4 && host.recordingSeconds() >= 0;
                if (live) p.round(x-20, 43, 40, 40, 10, 0xFFFF5A5F); else Glyph.draw(p, g[i], x, 63, 30, id[i] == 1 && openCount < 1 ? FAINT : TEXT);
                p.text(live ? "Stop" : id[i] == 4 && shotIn >= 0 ? "Cancel" : l[i], x, 129, 25, SOFT, false, Paint2D.CENTER, 120);
                if (id[i] == 1 && openCount > 0) { p.circle(x+36, 36, 17, 0xFFFFFFFF); p.text(String.valueOf(openCount), x+36, 45, 25, 0xFF101218, true, Paint2D.CENTER, 30); }
            }
        }
        @Override void click(int id) {
            if (id == 0) showHome(!home);
            else if (id == 1) { if (overview) leaveOverview(); else showOverview(); }
            else if (id == 2) openSettings();
            else if (host.recordingSeconds() >= 0) host.record(false, false);
            else if (shotIn >= 0) cancelShot();
            else { captureFor = captureFor > 0 ? 0 : 5; captureBar.dirty(); }
        }
    }

    /** Name and close button under a window in the overview. */
    private final class Card extends Panel {
        final Win win;
        Card(Win w) { super(700, 88, .70f); win = w; radius = .044f; shown = goal = 0; }
        @Override void paint(Paint2D p) {
            int[] g = {Glyph.GLOBE, Glyph.PHONE, Glyph.SCREEN, Glyph.FILM, Glyph.TUNE};
            Object icon = null;
            String name = win.content == null ? win.key.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + win.key.substring(1) : win.content.title();
            if (win.kind == Win.APP && host.apps() != null) for (Host.App a : host.apps()) if (win.key.equals("app." + a.id)) { icon = a.icon; name = a.name; }
            area(2, 4, 4, w-96, h-8, 40);
            if (icon != null) p.image(icon, 22, 18, 52, 52, 26); else Glyph.draw(p, g[win.kind], 48, 44, 22, TEXT);
            p.text(name == null || name.isEmpty() ? "Web page" : name, 92, 55, 31, TEXT, true, LEFT(), w-196);
            icon(p, 1, Glyph.CLOSE, w-46, 44, 34, FILL2, TEXT);
        }
        @Override void click(int id) { if (id == 1) close(win); else bring(win); }
    }

    // ------------------------------------------------------------ training

    private static final int PAD = ControllerPacket.CLICK, APP = ControllerPacket.APP, HOME = ControllerPacket.HOME, DOWN = ControllerPacket.VOL_DOWN, UP = ControllerPacket.VOL_UP;
    private static final int HELLO = 0, SLIDE = 1, BACK = 2, HOMES = 3, HOLD = 4, GATHER = 5, VOLUME = 6, TWICE = 7, PICTURE = 8, MOVE = 9, SIZE = 10, SHUT = 11;
    private static final String[][] LESSONS = {
        {"Point and click", "Aim the remote at Start, then click its touchpad. That is how you choose anything.", ""},
        {"Scroll", "Slide your finger around the touchpad without clicking.", "It scrolls pages and turns the pages of the home screen."},
        {"Go back", "Press the App button, just below the touchpad.", "It goes back one step, or closes the window in front."},
        {"Home screen", "Press the Home button.", "It shows the home screen. Press it again to return to your windows."},
        {"Centre the remote", "Aim straight ahead and hold Home for a second.", "Do this whenever the beam doesn't match your hand."},
        {"Bring everything here", "Hold App and Home together, look around, then let go.", "All windows follow to where you look. Handy when lying down."},
        {"Volume", "Press a volume button on the side of the remote.", "The panel that appears also sets the brightness."},
        {"Open apps", "Press Home twice, quickly.", "It shows everything that's open. Pick one, or close it with its X or a swipe up."},
        {"Take a picture", "Hold App and press Volume down.", "Volume up starts or stops a video. Both count down from five first."},
        {"Move a window", "Point at the bar under the window, hold the touchpad down and drag.", "To change its distance, slide a finger up or down while pointing at the bar, without clicking."},
        {"Resize a window", "Point at an edge or corner until a bracket appears, then drag it.", ""},
        {"Close a window", "Click the X at the left of the bar under the window.", ""},
        {"You're ready", "Every shortcut is listed in Guide on the home screen.", ""}};
    private static final int[] SHOW = {PAD, PAD, APP, HOME, HOME, APP | HOME, DOWN | UP, HOME, APP | DOWN, PAD, PAD, PAD, 0};

    void startTraining() {
        leaveOverview(); stopEditing();
        Win t = theatre();
        if (t != null) leaveTheatre(t);
        for (Win w : windows) if (w.kind == Win.MOVIE && ((Content.Movie) w.content).playing()) ((Content.Movie) w.content).toggle();
        keysUp = false; captureFor = 0;
        step(HELLO);
        play(Host.OPEN);
    }

    private void endTraining() {
        lesson = -1;
        for (Win w : new ArrayList<>(windows)) if (w.key.equals("practice") && !w.closing) close(w);
        showHome(true);
    }

    private void step(int n) {
        lesson = n; passed = slid = 0; gathered = false; sinceHome = 9; practiceStart = null;
        boolean window = n >= MOVE && n <= SHUT;
        lessonCard.place(window ? 0 : 14, window ? 21 : 3, 2);
        labels.place(window ? -36 : -19, 2, 1.7f);
        lessonCard.dirty(); labels.dirty();
    }

    /** Watches for what the current step asks for. */
    private void train(float dt) {
        if (passed > 0) { if ((passed -= dt) <= 0) step(lesson+1); return; }
        boolean done = false;
        Win w = find("practice");
        if (lesson >= MOVE && lesson <= SHUT) {
            if (w == null && practiceStart == null) {
                w = open(Win.PANEL, "practice", null, new Apps.Practice(), 1.1f, 0, 2.1f);
                w.body.pitch = -4;
            }
            if (w != null && practiceStart == null) practiceStart = new float[]{w.body.yaw, w.body.pitch, w.body.width};
        }
        switch (lesson) {
            case SLIDE: slid += Math.abs(pointer.slideX) + Math.abs(pointer.slideY); done = slid > 1.2f; break;
            case BACK: done = pointer.back; break;
            case HOMES: done = pointer.home; break;
            case HOLD: done = pointer.recentering; break;
            case GATHER: gathered |= pointer.gather; done = gathered && !pointer.gather; break;
            case VOLUME: done = pointer.volume != 0; break;
            case TWICE: if (pointer.home) { done = sinceHome < .5f; sinceHome = 0; } break;
            case PICTURE: done = pointer.snap; break;
            case MOVE: done = w != null && held == null && Math.abs(w.body.yaw - practiceStart[0]) + Math.abs(w.body.pitch - practiceStart[1]) > 5; break;
            case SIZE: done = w != null && held == null && Math.abs(w.body.width/practiceStart[2] - 1) > .08f; break;
            case SHUT: done = w == null; break;
            default:
        }
        if (lesson < SHUT && lesson >= MOVE && w == null) practiceStart = null;      // closed too early: comes back
        if (done) { passed = 1.1f; play(Host.POP); lessonCard.dirty(); }
    }

    private final class LessonCard extends Panel {
        LessonCard() { super(960, 470, 1.16f); }
        @Override void paint(Paint2D p) {
            if (lesson < 0) return;
            String[] t = LESSONS[lesson];
            boolean end = lesson == LESSONS.length-1;
            if (passed > 0) {
                p.circle(w/2f, 190, 70, 0xFF3FBF7F);
                p.line(13, 0xFFFFFFFF, w/2f-30, 192, w/2f-8, 215, w/2f+33, 166);
                p.text("Got it", w/2f, 332, 46, TEXT, true, Paint2D.CENTER, w-80);
                return;
            }
            p.text(t[0], 56, 92, 50, TEXT, true, LEFT(), w-240);
            if (!end) p.text((lesson+1) + " of " + (LESSONS.length-1), w-56, 88, 28, SOFT, false, Paint2D.RIGHT, 160);
            float y = wrap(p, t[1], 56, 158, 34, TEXT, w-112);
            wrap(p, t[2], 56, y+12, 29, SOFT, w-112);
            if (lesson == HELLO) { button(p, 1, 56, 350, 260, 84, "Start", 0xFFFFFFFF); button(p, 2, 336, 350, 220, 84, "Not now", FILL2); }
            else if (end) { button(p, 2, 56, 350, 260, 84, "Finish", 0xFFFFFFFF); button(p, 3, 336, 350, 300, 84, "Start again", FILL2); }
            else { button(p, 1, 56, 350, 220, 84, "Skip", FILL2); button(p, 2, 296, 350, 300, 84, "End training", FILL); }
            if (!end) for (int i = 0; i < LESSONS.length-1; i++) p.circle(w-56-(LESSONS.length-2-i)*20, 392, i == lesson ? 6.5f : 4.5f, i <= lesson ? TEXT : 0x50FFFFFF);
        }
        @Override void click(int id) {
            if (id == 2) endTraining();
            else if (id == 3) step(HELLO);
            else if (lesson == HELLO) { passed = .9f; play(Host.POP); dirty(); }
            else {
                if (lesson == SHUT) for (Win w : new ArrayList<>(windows)) if (w.key.equals("practice")) close(w);
                step(lesson+1);
            }
        }
    }

    /** Names next to the big remote. */
    private final class Labels extends Panel {
        Labels() { super(1000, 600, 1.0f); glass = false; radius = 0; }
        @Override void paint(Paint2D p) {
            if (lesson < 0) return;
            int s = SHOW[lesson];
            name(p, "Touchpad", 150, (s & PAD) != 0, true, 82);
            name(p, "App", 319, (s & APP) != 0, true, 30);
            name(p, "Home", 397, (s & HOME) != 0, true, 30);
            name(p, "Volume", 290, (s & (UP | DOWN)) != 0, false, 98);
        }
        private void name(Paint2D p, String t, float y, boolean on, boolean left, float from) {
            int c = on ? TEXT : 0x60FFFFFF;
            float d = left ? -1 : 1;
            p.line(3, on ? 0xC0FFFFFF : 0x38FFFFFF, w/2f + d*from, y, w/2f + d*128, y);
            p.text(t, w/2f + d*142, y+12, 34, c, on, left ? Paint2D.RIGHT : LEFT(), 300);
        }
    }

    private static final float BIG = 5;

    /** The big remote. It lights up what to press, and shows what is being pressed. */
    private void drawTrainer(float[] vp) {
        float a = labels.shown;
        float[] q = M.qmul(M.q(0, 1, 0, .10f*(float) Math.sin(time*.8f)), M.q(1, 0, 0, 1.36f + .05f*(float) Math.sin(time*.6f)));
        float[] m = M.mul(M.mul(labels.model, M.pose(q, new float[]{0, 0, .06f})), M.scale(BIG*a, BIG*a, BIG*a));
        flat.use();
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(true);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        draw(flat, remote, vp, m, WHITE);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(false);
        int want = passed > 0 ? 0 : SHOW[lesson], now = pointer.buttons;
        float pulse = .45f + .35f*(float) Math.sin(time*5);
        lamp(vp, m, 0, -.031f, .0135f, PAD, want, now, pulse);
        lamp(vp, m, 0, .004f, .0045f, APP, want, now, pulse);
        lamp(vp, m, 0, .020f, .0045f, HOME, want, now, pulse);
        lamp(vp, m, .0180f, -.0095f, .0036f, UP, want, now, pulse);
        lamp(vp, m, .0180f, .0055f, .0036f, DOWN, want, now, pulse);
        if (pointer.touching) dot(vp, m, (pointer.touchX-.5f)*.022f, -.031f + (pointer.touchY-.5f)*.022f, .003f, 1);
        else if (lesson == SLIDE && passed <= 0) disc(vp, M.mul(m, M.pose(M.q(1, 0, 0, (float) -Math.PI/2), new float[]{0, .0097f, -.031f + .008f*(float) Math.sin(time*3)})), .003f, new float[]{1, 1, 1, .95f});
    }

    private void lamp(float[] vp, float[] m, float x, float z, float r, int button, int want, int now, float pulse) {
        dot(vp, m, x, z, r, (now & button) != 0 ? 1 : (want & button) != 0 ? pulse : 0);
    }

    static int charge(int percent) { return percent <= 15 ? 0xFFFF8078 : percent <= 30 ? 0xFFFFC76B : 0xD9FFFFFF; }
    static int LEFT() { return Paint2D.LEFT; }

    private final class TodayPanel extends Panel {
        TodayPanel() { super(680, 900, .98f); radius = .06f; }
        @Override void paint(Paint2D p) {
            Host.Today t = host.today();
            fit(p, host.clock(), 46, 124, 96, TEXT, true, LEFT(), w-92);
            fit(p, host.date(), 48, 180, 36, SOFT, false, LEFT(), w-96);
            float bx = 40;
            bx = level(p, bx, Glyph.PHONE, t.battery);
            bx = level(p, bx, Glyph.REMOTE, host.controllerBattery());
            if (host.padName() != null) level(p, bx, Glyph.PAD, host.padBattery());
            float y = 300;
            p.round(32, y, w-64, 190, 34, FILL);
            if (!t.allowed) {
                p.text("Music and notifications", 64, y+76, 32, TEXT, true, LEFT(), w-128);
                p.text("Turn these on in DreamDock on your phone.", 64, y+122, 25, SOFT, false, LEFT(), w-128);
                return;
            }
            if (t.art != null) p.image(t.art, 52, y+20, 150, 150, 22); else { p.round(52, y+20, 150, 150, 22, FILL2); Glyph.draw(p, Glyph.PLAY, 127, y+95, 34, SOFT); }
            p.text(t.track == null ? "Nothing playing" : t.track, 226, y+58, 30, TEXT, true, LEFT(), w-290);
            if (t.track != null) {
                p.text(t.artist == null ? "" : t.artist, 226, y+92, 24, SOFT, false, LEFT(), w-290);
                icon(p, 1, Glyph.PREV, 254, y+140, 30, 0, TEXT);
                icon(p, 2, t.playing ? Glyph.PAUSE : Glyph.PLAY, 336, y+140, 34, FILL2, TEXT);
                icon(p, 3, Glyph.NEXT, 418, y+140, 30, 0, TEXT);
            }
            y = 514;
            if (t.notes.length == 0) { Glyph.draw(p, Glyph.BELL, w/2f, y+110, 32, FAINT); p.text("No notifications", w/2f, y+190, 28, SOFT, false, Paint2D.CENTER, w-90); }
            for (int i = 0; i < Math.min(3, t.notes.length); i++, y += 106) {
                p.round(32, y, w-64, 94, 28, FILL);
                p.text(t.notes[i][0], 58, y+38, 23, SOFT, true, LEFT(), w-120);
                p.text(t.notes[i][1], 58, y+72, 27, TEXT, false, LEFT(), w-120);
            }
        }
        private float level(Paint2D p, float x, int glyph, int percent) {
            if (percent < 0) return x;
            p.round(x, 206, 190, 70, 35, FILL);
            Glyph.draw(p, glyph, x+40, 241, 19, TEXT);
            p.text(percent + "%", x+72, 253, 32, charge(percent) | 0xFF000000, true, LEFT(), 110);
            return x + 202;
        }
        @Override void click(int id) { host.media(id-2); }
    }

    /** Bar under each window: close, move, resize. */
    private final class Handle extends Panel {
        final Win win; private String shown = "";
        Handle(Win w) { super(760, 64, .98f); win = w; glass = false; radius = 0; }
        @Override void dirty() { String t = win == null || win.content == null ? "" : win.content.title(); if (!t.equals(shown)) { shown = t; super.dirty(); } }
        void repaint() { super.dirty(); }
        private void knob(Paint2D p, int id, float x, int glyph) { area(id, x-28, 4, 56, 56, 28); p.circle(x, 32, 24, 0x70101218); p.circle(x, 32, 22, FILL2); Glyph.draw(p, glyph, x, 32, 15, TEXT); }
        @Override void paint(Paint2D p) {
            knob(p, 1, 34, Glyph.CLOSE);
            float x = w - 34;                    // from the right
            knob(p, 2, x, Glyph.RESIZE); x -= 70;
            if (win.hasSizes()) { knob(p, 3, x, Glyph.SHAPE); x -= 70; }
            knob(p, 7, x, Glyph.DEPTH); x -= 70;
            if (win.kind == Win.APP || win.kind == Win.COMPUTER) { knob(p, 5, x, Glyph.KEYS); x -= 70; }      // web pages have this next to the address
            if (win.content != null && win.content.canMute()) { knob(p, 6, x, win.content.muted() ? Glyph.MUTED : Glyph.SOUND); x -= 70; }
            float to = x + 28;
            area(4, 76, 4, to-76, 56, 28);
            p.round(92, 25, to-108, 14, 7, 0x60101218); p.round(94, 26, to-112, 12, 6, 0xD8FFFFFF);
        }
    }

    private static final class Cover extends Panel {
        private String text = "";
        Cover() { super(900, 150, .95f); radius = .05f; shown = goal = 0; }
        void set(String s) { if (s != null && !s.equals(text)) { text = s; dirty(); } }
        @Override void paint(Paint2D p) {
            // two lines at most
            String a = text, b = "";
            if (a.length() > 48) { int cut = a.lastIndexOf(' ', Math.min(52, a.length()/2 + 8)); if (cut > 0) { b = a.substring(cut+1); a = a.substring(0, cut); } }
            p.text(a, w/2f, b.isEmpty() ? 88 : 66, 34, TEXT, true, Paint2D.CENTER, w-70);
            if (!b.isEmpty()) p.text(b, w/2f, 112, 34, TEXT, true, Paint2D.CENTER, w-70);
        }
    }

    // ------------------------------------------------------------ game

    private void startGame() {
        lanterns.clear(); sparks.clear();
        score = 0; gameLeft = GAME_SECONDS; spawn = 0; game = round = true; shownSecond = -1;
        if (results != null) { results.release(); results = null; }
        if (hud == null) {
            hud = new Panel(560, 110, 1.0f) {
                @Override void paint(Paint2D p) {
                    p.text(score + (score == 1 ? " point" : " points"), 50, 72, 44, TEXT, true, LEFT(), 300);
                    p.text(Video.time((int) Math.ceil(Math.max(0, gameLeft))*1000), w-50, 72, 44, SOFT, true, Paint2D.RIGHT, 160);
                }
            };
            hud.radius = .098f; hud.place(0, 27, 2.8f); hud.shown = 0;
        }
        hud.dirty();
    }

    private void endGame() {
        game = round = false;
        lanterns.clear(); sparks.clear();
        if (hud != null) { hud.release(); hud = null; }
        if (results != null) { results.release(); results = null; }
        showHome(true);
    }

    private void updateGame(float dt) {
        for (int i = sparks.size()-1; i >= 0; i--) {
            Spark s = sparks.get(i);
            s.life -= dt*1.4f; s.vy -= dt*1.2f;
            s.x += s.vx*dt; s.y += s.vy*dt; s.z += s.vz*dt;
            if (s.life <= 0) sparks.remove(i);
        }
        if (!round) return;
        gameLeft -= dt; spawn -= dt;
        if (spawn <= 0 && lanterns.size() < 12) {
            float hard = 1 - gameLeft/GAME_SECONDS;
            spawn = 1.0f - .55f*hard;
            Lantern l = new Lantern();
            l.gold = rnd.nextInt(6) == 0;
            double a = Math.toRadians((rnd.nextFloat()-.5f)*90);
            float r = 5 + rnd.nextFloat()*6;
            l.x = (float) Math.sin(a)*r; l.z = (float) -Math.cos(a)*r; l.y = Scenery.FLOOR - .4f;
            l.vy = (.55f + rnd.nextFloat()*.5f)*(1 + .6f*hard)*(l.gold ? 1.5f : 1);
            l.size = l.gold ? .28f : .42f; l.phase = rnd.nextFloat()*6;
            lanterns.add(l);
        }
        for (int i = lanterns.size()-1; i >= 0; i--) {
            Lantern l = lanterns.get(i);
            l.y += l.vy*dt;
            l.x += Math.sin(time*.9 + l.phase)*.15f*dt;
            if (l.y > 8) lanterns.remove(i);
        }
        int s = (int) Math.ceil(gameLeft);
        if (s != shownSecond) { shownSecond = s; hud.dirty(); }
        if (gameLeft > 0) return;
        round = false;
        best = Math.max(best, score);
        lanterns.clear();
        play(Host.FINISH);
        results = new Panel(820, 470, 1.35f) {
            @Override void paint(Paint2D p) {
                p.text(score + (score == 1 ? " point" : " points"), w/2f, 150, 92, TEXT, true, Paint2D.CENTER, w-80);
                p.text(score >= best && score > 0 ? "Your best this session" : "Best this session: " + best, w/2f, 214, 32, SOFT, false, Paint2D.CENTER, w-80);
                button(p, 1, 60, 312, 340, 98, "Play again", 0xFFFFFFFF);
                button(p, 2, 420, 312, 340, 98, "Home", FILL2);
            }
            @Override void click(int id) { if (id == 1) startGame(); else endGame(); }
        };
        results.radius = .07f; results.place(0, 3, 2.1f); results.shown = 0;
    }

    private Lantern lanternOnRay() {
        Lantern found = null;
        float near = Float.MAX_VALUE;
        for (Lantern l : lanterns) {
            float px = l.x-rayO[0], py = l.y-rayO[1], pz = l.z-rayO[2], t = px*rayD[0]+py*rayD[1]+pz*rayD[2];
            float d2 = px*px+py*py+pz*pz-t*t, r = l.size*.95f;
            if (t > 0 && t < near && d2 < r*r) { near = t; found = l; }
        }
        return found;
    }

    private void pop(Lantern l) {
        lanterns.remove(l);
        score += l.gold ? 3 : 1;
        hud.dirty();
        play(Host.POP, (float) (Math.atan2(l.x, -l.z) - Math.toRadians(headRight())));
        for (int i = 0; i < 14; i++) {
            Spark s = new Spark();
            s.x = l.x; s.y = l.y; s.z = l.z; s.life = .6f + rnd.nextFloat()*.4f;
            s.vx = (rnd.nextFloat()-.5f)*3; s.vy = (rnd.nextFloat()-.2f)*2.4f; s.vz = (rnd.nextFloat()-.5f)*3;
            sparks.add(s);
        }
    }

    // ------------------------------------------------------------ drawing

    /** Draws one eye. view is world-to-eye. */
    public void draw(int eye, float[] proj, float[] view) {
        float[] vp = M.mul(proj, view);
        Scenery.begin();
        Win around = around();
        if (around != null) drawSurround(eye, vp, around);
        else {
            scenery.draw(vp, dimNow);
            if (game) drawGame(vp);
        }
        glass.begin();
        for (Node n : layers()) {
            if (!n.visible()) continue;
            if (n instanceof Panel) { glass.panel((Panel) n, vp, n == over); continue; }
            Win w = windowOf(n);
            if (w == null || w == around) continue;
            glass.shadow(n, vp);
            if (w.content.texture() == 0) continue;
            float[] part = w.content.used();
            float[] rect = w.mode == Video.FLAT_3D ? new float[]{eye*.5f, 0, .5f, 1} : new float[]{0, 0, part[0], part[1]};
            glass.picture(n, w.content, rect, vp, !w.theatre, w.kind == Win.WEB ? look.page : 1);
        }
        if (lesson >= 0 && labels.visible()) drawTrainer(vp);
        if (gripping()) { Win w = windowOf(held != null ? held : over); if (w != null) glass.grip(w.body, gripX, gripY, vp); }
        drawPointer(vp, view);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    private void drawSurround(int eye, float[] vp, Win w) {
        float[] rect = w.mode == Video.HALF_180_3D ? new float[]{eye*.5f, 0, .5f, 1} : w.mode == Video.FULL_360_3D ? new float[]{0, eye*.5f, 1, .5f} : FULL;
        surround.use();
        GLES20.glUniform1i(surround.at("uTex"), 0);
        GLES20.glUniform4fv(surround.at("uRect"), 1, rect, 0);
        GLES20.glUniformMatrix4fv(surround.at("uTexM"), 1, false, w.content.matrix(), 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        int target = external ? 0x8D65 : GLES20.GL_TEXTURE_2D;
        GLES20.glBindTexture(target, w.content.texture());
        draw(surround, w.mode == Video.HALF_180_3D ? half : full, vp, M.identity(), WHITE);
        GLES20.glBindTexture(target, 0);
    }

    private void drawGame(float[] vp) {
        flat.use();
        for (Lantern l : lanterns) {
            float[] tint = l.gold ? new float[]{1, 1.25f, .9f, 1} : WHITE;
            draw(flat, lantern, vp, M.mul(M.pose(M.yaw(l.phase + time*.2f), new float[]{l.x, l.y, l.z}), M.scale(l.size, l.size, l.size)), tint);
        }
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE);
        GLES20.glDepthMask(false);
        glow.use();
        for (Lantern l : lanterns) glowAt(vp, l.x, l.y, l.z, l.size*5, .45f, l.gold);
        for (Spark s : sparks) glowAt(vp, s.x, s.y, s.z, .32f, s.life*1.5f, true);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    private void glowAt(float[] vp, float x, float y, float z, float size, float a, boolean gold) {
        float yaw = (float) Math.atan2(-x, -z), pitch = (float) Math.atan2(y, Math.hypot(x, z));
        float[] m = M.mul(M.pose(M.qmul(M.yaw(yaw), M.q(1, 0, 0, pitch)), new float[]{x, y, z}), M.scale(size, size, 1));
        draw(glow, quad, vp, m, gold ? new float[]{1, .85f, .45f, a} : new float[]{1, .55f, .22f, a});
    }

    private void drawPointer(float[] vp, float[] view) {
        Win a = around(), big = theatre();
        // Nothing should float over a film while it plays.
        if (a != null && a.barShown <= 0 || big != null && big.barShown <= 0) return;
        flat.use();
        if (playing != null) return;
        if (calib >= 0) {
            float[] at = dot(calib), f = view.clone();
            f[12] = f[13] = f[14] = 0;
            float[] m = M.mul(M.translate(at[0], at[1], at[2]), M.rigidInverse(f));
            int c = look.accentColor();
            float grow = .055f + .008f*(float) Math.sin(time*3);
            disc(vp, m, grow, new float[]{1, 1, 1, .28f});
            disc(vp, m, .028f, new float[]{(c >> 16 & 255)/255f, (c >> 8 & 255)/255f, (c & 255)/255f, 1});
        }
        if (pointer.connected && !pointer.pad) {
            float[] d = rayD, o = rayO;
            if (look.beam) {
                float sx = d[1]*-o[2]-d[2]*-o[1], sy = d[2]*-o[0]-d[0]*-o[2], sz = d[0]*-o[1]-d[1]*-o[0];
                float n = (float) Math.sqrt(sx*sx+sy*sy+sz*sz) + 1e-6f, len = Math.min(.9f, reach*.7f);
                float[] m = {sx/n*.0036f, sy/n*.0036f, sz/n*.0036f, 0, d[0]*len, d[1]*len, d[2]*len, 0, 0, 0, 1, 0, o[0]+d[0]*.06f, o[1]+d[1]*.06f, o[2]+d[2]*.06f, 1};
                draw(flat, laserMesh, vp, m, WHITE);
            }
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glDepthMask(true);
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
            draw(flat, remote, vp, handPose, WHITE);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glDepthMask(false);
            dot(vp, handPose, 0, -.031f, .0135f, (pointer.buttons & ControllerPacket.CLICK) != 0 ? .8f : 0);
            dot(vp, handPose, 0, .004f, .0045f, (pointer.buttons & ControllerPacket.APP) != 0 ? .9f : 0);
            dot(vp, handPose, 0, .020f, .0045f, (pointer.buttons & ControllerPacket.HOME) != 0 ? .9f : 0);
            if (pointer.touching) dot(vp, handPose, (pointer.touchX-.5f)*.022f, -.031f + (pointer.touchY-.5f)*.022f, .003f, 1);
        }
        float t = reach, s = t*(pointer.held ? .0055f : overSomething ? .0095f : .0075f);
        float[] face = view.clone();
        face[12] = face[13] = face[14] = 0;
        float[] at = M.mul(M.translate(rayO[0]+rayD[0]*t, rayO[1]+rayD[1]*t, rayO[2]+rayD[2]*t), M.rigidInverse(face));
        disc(vp, at, s*1.45f, new float[]{0, 0, 0, .28f});
        disc(vp, at, s, new float[]{1, 1, 1, .95f});
        if (dwell > 0) disc(vp, at, s*3.4f*dwell, new float[]{1, 1, 1, .4f});
    }

    private void disc(float[] vp, float[] at, float r, float[] c) {
        draw(flat, discMesh, vp, M.mul(at, M.scale(r, r, r)), new float[]{c[0]*c[3], c[1]*c[3], c[2]*c[3], c[3]});
    }

    /** Highlight on the top face of the controller model. */
    private void dot(float[] vp, float[] on, float x, float z, float r, float a) {
        if (a <= 0) return;
        int c = look.accentColor();
        disc(vp, M.mul(on, M.pose(M.q(1, 0, 0, (float) -Math.PI/2), new float[]{x, .0095f, z})), r, new float[]{(c >> 16 & 255)/255f, (c >> 8 & 255)/255f, (c & 255)/255f, a});
    }

    private static void draw(Shader s, Mesh mesh, float[] vp, float[] model, float[] tint) {
        GLES20.glUniformMatrix4fv(s.at("uMvp"), 1, false, M.mul(vp, model), 0);
        GLES20.glUniformMatrix4fv(s.at("uModel"), 1, false, model, 0);
        GLES20.glUniform4fv(s.at("uTint"), 1, tint, 0);
        mesh.draw();
    }

    // ------------------------------------------------------------ geometry

    private void buildMeshes() {
        quad = Mesh.unitQuad();
        full = Mesh.sphere(50, -180, 180, 72, 36);
        half = Mesh.sphere(50, -90, 90, 40, 36);
        lantern = new Mesh();
        float[] ys = {-.62f, -.35f, .1f, .55f, .7f}, rs = {.30f, .46f, .54f, .42f, .22f};
        float[][] cs = {{1,.80f,.45f,1},{1,.68f,.32f,1},{.97f,.50f,.21f,1},{.80f,.33f,.17f,1},{.55f,.21f,.14f,1}};
        for (int i = 0; i < 10; i++) {
            double a = i*Math.PI/5, b = (i+1)*Math.PI/5;
            float f = i % 2 == 0 ? 1 : .91f;
            for (int j = 0; j < 4; j++) lantern.quad(at(a, rs[j], ys[j]), at(b, rs[j], ys[j]), at(b, rs[j+1], ys[j+1]), at(a, rs[j+1], ys[j+1]), mul(cs[j], f), mul(cs[j+1], f));
            float[] lid = {.45f, .17f, .13f, 1}, fire = {1, .93f, .7f, 1};
            lantern.tri(at(a, rs[4], ys[4]), at(b, rs[4], ys[4]), new float[]{0, .74f, 0}, lid, lid, lid);
            lantern.tri(at(a, rs[0], ys[0]), at(b, rs[0], ys[0]), new float[]{0, -.6f, 0}, cs[0], cs[0], fire);
        }
        lantern.build();
        discMesh = new Mesh();
        for (int i = 0; i < 28; i++) {
            double a = i*Math.PI/14, b = (i+1)*Math.PI/14;
            discMesh.tri(new float[]{0,0,0}, new float[]{(float) Math.cos(a), (float) Math.sin(a), 0}, new float[]{(float) Math.cos(b), (float) Math.sin(b), 0}, WHITE, WHITE, WHITE);
        }
        discMesh.build();
        laserMesh = new Mesh();
        laserMesh.quad(new float[]{-.5f,0,0}, new float[]{.5f,0,0}, new float[]{.5f,1,0}, new float[]{-.5f,1,0}, new float[]{.75f,.75f,.75f,.75f}, new float[]{0,0,0,0}).build();
        remote = new Mesh();
        int n = 40;
        float w = .0175f, l = .035f, h = .0085f;
        float[] body = {.86f,.87f,.90f,1}, edge = {.50f,.51f,.56f,1}, under = {.30f,.31f,.36f,1};
        for (int i = 0; i < n; i++) {
            float[] a = pill(i, n, w, l), b = pill(i+1, n, w, l);
            float[] a1 = {a[0]*.86f, h, a[1]*.94f}, b1 = {b[0]*.86f, h, b[1]*.94f}, a0 = {a[0], 0, a[1]}, b0 = {b[0], 0, b[1]};
            remote.tri(new float[]{0, h, 0}, a1, b1, body, body, body);
            remote.quad(a0, b0, b1, a1, edge, body);
            remote.tri(new float[]{0, -h, 0}, a0, b0, under, edge, edge);
        }
        inlay(-.031f, .0135f, new float[]{.70f,.71f,.75f,1}, h);
        inlay(.004f, .0045f, new float[]{.45f,.46f,.51f,1}, h);
        inlay(.020f, .0045f, new float[]{.45f,.46f,.51f,1}, h);
        for (int i = 0; i < 2; i++) {            // volume buttons on the right side
            float z0 = i == 0 ? -.0165f : -.0015f, z1 = z0 + .014f, x0 = w*.95f, x1 = w + .0022f, y = .0035f;
            float[] top = {.62f,.63f,.68f,1}, side = {.42f,.43f,.48f,1};
            remote.quad(new float[]{x0, y, z1}, new float[]{x1, y, z1}, new float[]{x1, y, z0}, new float[]{x0, y, z0}, top, top);
            remote.quad(new float[]{x1, -y, z1}, new float[]{x1, -y, z0}, new float[]{x1, y, z0}, new float[]{x1, y, z1}, side, side);
        }
        remote.build();
    }

    private void inlay(float z, float r, float[] c, float h) {
        for (int i = 0; i < 24; i++) {
            double a = i*Math.PI/12, b = (i+1)*Math.PI/12;
            remote.tri(new float[]{0, h+.0006f, z}, new float[]{(float) Math.cos(a)*r, h+.0006f, z+(float) Math.sin(a)*r}, new float[]{(float) Math.cos(b)*r, h+.0006f, z+(float) Math.sin(b)*r}, c, c, c);
        }
    }
    private static float[] pill(int i, int n, float w, float l) { double a = (i % n)*2*Math.PI/n; float s = (float) Math.sin(a); return new float[]{(float) Math.cos(a)*w, s*w + (s >= 0 ? l : -l)}; }
    private static float[] mul(float[] c, float f) { return new float[]{c[0]*f, c[1]*f, c[2]*f, 1}; }
    private static float[] at(double a, float r, float y) { return new float[]{(float) Math.cos(a)*r, y, (float) Math.sin(a)*r}; }
}
