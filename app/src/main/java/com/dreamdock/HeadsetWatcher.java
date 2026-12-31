package com.dreamdock;

import android.app.Activity;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.Ndef;
import android.nfc.tech.NfcA;
import android.nfc.tech.NfcB;
import android.nfc.tech.NfcF;
import android.nfc.tech.NfcV;
import android.nfc.tech.TagTechnology;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.nio.charset.StandardCharsets;

/** Notices the NFC tag in the headset's front flap, both arriving and leaving, while an activity is in front. */
final class HeadsetWatcher implements NfcAdapter.ReaderCallback {
    interface Listener {
        void onHeadsetIn();
        void onHeadsetOut();
        void onOtherTag(String id);
    }

    private final Activity activity;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final NfcAdapter nfc;
    private volatile int session;

    HeadsetWatcher(Activity a, Listener l) { activity = a; listener = l; nfc = NfcAdapter.getDefaultAdapter(a); }

    boolean available() { return nfc != null; }
    boolean enabled() { return nfc != null && nfc.isEnabled(); }

    void resume(boolean quiet) {
        session++;
        if (!enabled()) return;
        Bundle b = new Bundle();
        b.putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 500);
        int flags = NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V;
        if (quiet) flags |= NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS;
        nfc.enableReaderMode(activity, this, flags, b);
    }

    void pause() {
        session++;
        if (nfc != null) nfc.disableReaderMode(activity);
    }

    @Override public void onTagDiscovered(Tag tag) {          // binder thread
        final int mine = session;
        final String id = hex(tag.getId());
        boolean headset = id.equals(new Prefs(activity).tag()) || isHeadset(tag);
        if (!headset) {
            tell(mine, new Runnable() { @Override public void run() { listener.onOtherTag(id); } });
            return;
        }
        tell(mine, new Runnable() { @Override public void run() { listener.onHeadsetIn(); } });
        final TagTechnology t = tech(tag);
        if (t != null) new Thread("headset") { @Override public void run() { waitUntilGone(t, mine); } }.start();
    }

    private void waitUntilGone(TagTechnology t, int mine) {
        try {
            t.connect();
        } catch (Exception e) {
            return;        // cannot tell when it leaves, so never claim that it did
        }
        while (mine == session && present(t)) {
            try { Thread.sleep(400); } catch (InterruptedException e) { return; }
        }
        try { t.close(); } catch (Exception ignored) { }
        tell(mine, new Runnable() { @Override public void run() { listener.onHeadsetOut(); } });
    }

    private static boolean present(TagTechnology t) {
        try { return t.isConnected(); } catch (RuntimeException e) { return false; }
    }

    private void tell(final int mine, final Runnable r) {
        main.post(new Runnable() { @Override public void run() { if (mine == session) r.run(); } });
    }

    private static TagTechnology tech(Tag tag) {
        TagTechnology t = NfcA.get(tag);
        if (t == null) t = NfcB.get(tag);
        if (t == null) t = NfcV.get(tag);
        if (t == null) t = NfcF.get(tag);
        return t;
    }

    /** Daydream View tags hold google.vr/rsvd, google.vr/ver and google.vr/data records plus an app record for Google's VR app. */
    static boolean isHeadset(Tag tag) {
        Ndef ndef = Ndef.get(tag);
        NdefMessage m = ndef == null ? null : ndef.getCachedNdefMessage();
        if (m == null) return false;
        for (NdefRecord r : m.getRecords()) {
            String type = new String(r.getType(), StandardCharsets.US_ASCII);
            if (r.getTnf() == NdefRecord.TNF_MIME_MEDIA && type.startsWith("google.vr/")) return true;
            if (r.getTnf() == NdefRecord.TNF_EXTERNAL_TYPE && type.equals("android.com:pkg")
                    && new String(r.getPayload(), StandardCharsets.US_ASCII).startsWith("com.google.vr")) return true;
        }
        return false;
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }
}
