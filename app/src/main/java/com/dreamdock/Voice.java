package com.dreamdock;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;

/** Voice typing with the phone's own speech recognition. Listens only after the microphone key was pressed. */
final class Voice implements RecognitionListener {
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;         // main thread
    private boolean local;
    private volatile boolean on;
    private volatile String partial = "", text, news;

    Voice(Context c) { context = c; }

    static boolean allowed(Context c) { return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }

    boolean listening() { return on; }
    String partial() { return partial; }
    String text() { String t = text; if (t != null) text = null; return t; }
    String news() { String n = news; if (n != null) news = null; return n; }

    void listen(final boolean start) {
        if (start && !allowed(context)) { news = "Allow voice typing in DreamDock on your phone first"; return; }
        on = start; partial = "";
        main.post(new Runnable() { @Override public void run() {
            if (!start) { if (recognizer != null) recognizer.stopListening(); return; }
            begin(Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context));
        } });
    }

    private void begin(boolean onDevice) {
        release();
        local = onDevice;
        if (!onDevice && !SpeechRecognizer.isRecognitionAvailable(context)) { on = false; news = "This phone has no speech recognition"; return; }
        try {
            recognizer = onDevice && Build.VERSION.SDK_INT >= 31 ? SpeechRecognizer.createOnDeviceSpeechRecognizer(context) : SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(this);
            recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true));
        } catch (RuntimeException e) {
            android.util.Log.w("DreamDock", "voice", e);
            on = false; news = "Voice typing couldn't start";
        }
    }

    private void release() { if (recognizer != null) recognizer.destroy(); recognizer = null; }
    void stop() { on = false; main.post(new Runnable() { @Override public void run() { release(); } }); }

    private static String best(Bundle b) {
        ArrayList<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return l == null || l.isEmpty() ? "" : l.get(0);
    }

    @Override public void onResults(Bundle b) { String s = best(b); on = false; partial = ""; if (s.isEmpty()) news = "I didn't catch that"; else text = s; }
    @Override public void onPartialResults(Bundle b) { String s = best(b); if (on && !s.isEmpty()) partial = s; }
    @Override public void onError(int e) {
        // The phone's own model may not know the language yet; the ordinary one does.
        if (local && e != SpeechRecognizer.ERROR_NO_MATCH && e != SpeechRecognizer.ERROR_SPEECH_TIMEOUT && on) { begin(false); return; }
        boolean was = on;
        on = false; partial = "";
        if (was) news = e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "Voice typing needs the internet right now" : e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "I didn't catch that" : "Voice typing stopped. Try again.";
    }
    @Override public void onReadyForSpeech(Bundle b) { }
    @Override public void onBeginningOfSpeech() { }
    @Override public void onRmsChanged(float v) { }
    @Override public void onBufferReceived(byte[] b) { }
    @Override public void onEndOfSpeech() { }
    @Override public void onEvent(int t, Bundle b) { }
}
