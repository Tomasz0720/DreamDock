package com.dreamdock;

import android.content.Context;
import android.content.SharedPreferences;
import com.dreamdock.core.Host;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;

final class Prefs {
    static final String MODEL_2017 = "model2017", LEFT = "leftHanded", LEAVE = "leaveOnRemove",
            INVERT_X = "invertX", INVERT_Y = "invertY", LENS_GAP = "lensGap", TAG = "learnedTag";
    static final float DEFAULT_GAP = 63.9f;

    private final SharedPreferences p;
    Prefs(Context c) { p = c.getSharedPreferences("dreamdock", Context.MODE_PRIVATE); }

    boolean is(String key) { return p.getBoolean(key, key.equals(MODEL_2017) || key.equals(LEAVE)); }
    void set(String key, boolean v) { p.edit().putBoolean(key, v).apply(); }
    float lensGap() { return p.getFloat(LENS_GAP, DEFAULT_GAP); }
    void lensGap(float mm) { p.edit().putFloat(LENS_GAP, mm).apply(); }
    float look(String key, float otherwise) { return p.getFloat("look." + key, otherwise); }
    void setLook(String key, float v) { p.edit().putFloat("look." + key, v).apply(); }

    List<Host.Computer> computers() {
        List<Host.Computer> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("computers", "[]"));
            for (int i = 0; i < a.length(); i++) { JSONArray c = a.getJSONArray(i); l.add(new Host.Computer(c.getString(0), c.getString(1), c.getString(2))); }
        } catch (JSONException ignored) { }
        return l;
    }
    void computers(List<Host.Computer> l) {
        JSONArray a = new JSONArray();
        for (Host.Computer c : l) a.put(new JSONArray().put(c.name).put(c.address).put(c.password));
        p.edit().putString("computers", a.toString()).apply();
    }

    List<String[]> bookmarks() { return pairs("bookmarks", "[[\"YouTube\",\"https://www.youtube.com\"],[\"Wikipedia\",\"https://en.wikipedia.org\"]]"); }
    void bookmarks(List<String[]> l) { pairs("bookmarks", l); }

    /** A list of {name, address}. */
    List<String[]> pairs(String key, String otherwise) {
        List<String[]> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(key, otherwise));
            for (int i = 0; i < a.length(); i++) l.add(new String[]{a.getJSONArray(i).getString(0), a.getJSONArray(i).getString(1)});
        } catch (JSONException ignored) { }
        return l;
    }
    void pairs(String key, List<String[]> l) {
        JSONArray a = new JSONArray();
        for (String[] b : l) a.put(new JSONArray().put(b[0]).put(b[1]));
        p.edit().putString(key, a.toString()).apply();
    }

    /** Notes on how the last VR session was drawn. */
    String report() { return p.getString("report", "VR has not been started yet"); }
    void report(String s) { p.edit().putString("report", s).apply(); }

    String tag() { return p.getString(TAG, ""); }
    void tag(String id) { p.edit().putString(TAG, id).apply(); }
}
