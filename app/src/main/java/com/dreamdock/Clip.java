package com.dreamdock;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

/**
 * What was copied in VR. Android shows a pop-up on the phone's screen whenever its clipboard changes, and apps can't
 * turn that off, so copied text stays in here and reaches Android's clipboard when VR closes.
 */
final class Clip implements ClipboardManager.OnPrimaryClipChangedListener {
    private static volatile String text;

    private final ClipboardManager system;

    Clip(Context c) { system = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE); }

    /** Text copied in VR, or null when Android's clipboard has something newer. */
    static String own() { return text; }
    static void keep(String s) { text = s; }

    void watch(boolean on) { if (on) system.addPrimaryClipChangedListener(this); else system.removePrimaryClipChangedListener(this); }
    @Override public void onPrimaryClipChanged() { text = null; }

    /** Makes it available to other apps. */
    void share() {
        String s = text;
        if (s == null) return;
        text = null;
        try { system.setPrimaryClip(ClipData.newPlainText("DreamDock", s)); }
        catch (RuntimeException e) { android.util.Log.w("DreamDock", "clipboard", e); }
    }

    String newest(Context c) {
        String s = text;
        if (s != null) return s;
        try {
            ClipData d = system.getPrimaryClip();
            CharSequence t = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).coerceToText(c);
            return t == null ? "" : t.toString();
        } catch (RuntimeException e) { return ""; }
    }
}
