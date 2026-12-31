package com.dreamdock.core;

import java.util.List;

/** What the VR world needs from the phone. All calls come from the GL thread. */
public interface Host extends Look.Store {
    int POP = 0, TICK = 1, FINISH = 2, HOVER = 3, OPEN = 4, CLOSE = 5;

    final class App {
        public final String id, name;
        public volatile Object icon;
        /** The same service as a website, or null. */
        public String web;
        public App(String id, String name) { this.id = id; this.name = name; }
    }
    final class Computer {
        public final String name, address, password;
        public Computer(String name, String address, String password) { this.name = name; this.address = address; this.password = password; }
    }
    final class Photo {
        public final String id;
        public volatile Object thumb;
        public Photo(String id) { this.id = id; }
    }
    final class Today {
        public String track, artist;
        public boolean playing;
        public Object art;
        /** Newest first: app name and one line of text. */
        public String[][] notes = {};
        public int battery;
        /** False when the user has not given access to notifications. */
        public boolean allowed;
        public int version;
    }

    Paint2D newPaint(int w, int h);
    void exitVr();
    void changeVolume(int direction);
    /** volume 0..1, azimuth in radians to the right of where the viewer looks. */
    void sound(int which, float volume, float azimuth);
    /** Media volume, 0..1. */
    float volume();
    void setVolume(float v);
    /** Name of a connected game controller, or null. */
    String padName();
    /** Its battery in percent, or -1. */
    int padBattery();
    String clock();
    String date();
    boolean leftHanded();
    /** A finger is on the phone's screen; works as the click when there is no controller. */
    boolean screenTouched();
    /** The phone is in the headset, so nobody can touch its screen. */
    boolean inHeadset();

    /** Short text such as "Press the controller's Home button". */
    String controllerStatus();
    int controllerBattery();
    Today today();
    /** -1 previous, 0 play or pause, 1 next. */
    void media(int command);

    /** Null while still loading. */
    List<Video> videos();
    /** Reason there is nothing to list, or null. */
    String videoNotice();
    List<App> apps();
    /** What the user still has to do before phone apps can run in windows, or null. */
    String appsNotice();
    List<Computer> computers();
    /** Wide 360° pictures. */
    List<Photo> photos();
    void loadPhoto(String id);
    /** The picture asked for last, once, when it is ready. */
    Paint2D takePhoto();
    /** Saved web pages as {name, address}. */
    List<String[]> bookmarks();
    void setBookmarks(List<String[]> list);

    /** Lists of pages kept between sessions, as {title, address}: "history", "closed" and "open". */
    List<String[]> pages(String list);
    void setPages(String list, List<String[]> l);

    /** Voice typing. heard() returns finished text once, hearing() what was understood so far. */
    void listen(boolean on);
    boolean listening();
    String hearing();
    String heard();
    /** Text on the phone's clipboard, or "". */
    String clipboard();

    Content.Web openWeb(String address, boolean desktop, int textPercent);

    /** Red, green, blue, unused; first row at the bottom. */
    void savePhoto(java.nio.ByteBuffer pixels, int w, int h);
    void record(boolean on, boolean both);
    /** -1 while not recording. */
    int recordingSeconds();
    /** Something to tell the user, once, or null. */
    String news();
    Content openApp(String id, int w, int h);
    /** Null name means a new desktop. */
    Content openComputer(Computer c);
    Content.Movie openVideo(Video v);
}
