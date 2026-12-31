package com.dreamdock;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import com.dreamdock.core.Content;
import com.dreamdock.core.Spatial;
import com.dreamdock.core.Video;

/** A video from the phone. */
final class MovieContent extends SurfaceContent implements Content.Movie {
    private final Context context;
    private final Video video;
    private MediaPlayer player;                  // main thread
    private boolean prepared;
    private volatile boolean playing;
    private volatile int position, duration;
    private volatile String problem;

    MovieContent(Context c, Video v) {
        super(v.width > 0 ? v.width : 1920, v.height > 0 ? v.height : 1080);
        context = c; video = v; duration = v.durationMs;
    }

    @Override void begin() {
        final MediaPlayer p = new MediaPlayer();
        player = p;
        try {
            AudioAttributes.Builder a = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE);
            // The sound is placed here already; earbuds must not place it a second time.
            if (Build.VERSION.SDK_INT >= 32) a.setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER);
            p.setAudioAttributes(a.build());
            p.setDataSource(context, VideoLibrary.uri(video));
            p.setSurface(surface);
            p.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                @Override public void onVideoSizeChanged(MediaPlayer m, int w, int h) { if (w > 0 && h > 0) { width = w; height = h; } }
            });
            p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer m) {
                    if (m != player) return;
                    prepared = true;
                    duration = m.getDuration();
                    if (Build.VERSION.SDK_INT >= 28) try { shade = new EarShade(m.getAudioSessionId()); } catch (RuntimeException ignored) { }
                    lastL = -1;
                    m.start();
                    playing = true;
                    tick.run();
                }
            });
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer m) { playing = false; position = duration; }
            });
            p.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer m, int what, int extra) { if (m == player) fail(); return true; }
            });
            p.prepareAsync();
        } catch (Exception e) { fail(); }
    }

    private EarShade shade;                      // main thread
    private float lastL = -1, lastR = -1, cutL, cutR;        // GL thread
    private long lastHear;
    private volatile boolean muted;

    @Override public boolean canMute() { return true; }
    @Override public boolean muted() { return muted; }
    @Override public void mute(boolean on) { muted = on; lastL = -1; }

    @Override public void hear(float azimuth, boolean spatial) {
        final float[] e = Spatial.ears(spatial ? azimuth : 0);
        if (muted) e[0] = e[1] = 0;
        long now = android.os.SystemClock.uptimeMillis();
        if (lastL >= 0 && now - lastHear < 60 || Math.abs(e[0] - lastL) + Math.abs(e[1] - lastR) < .02f && Math.abs(e[2] - cutL) + Math.abs(e[3] - cutR) < 1) return;
        lastHear = now;
        lastL = e[0]; lastR = e[1];
        // The treble filter clicks when it jumps, so it moves in small steps and only when that can be heard.
        final boolean filter = Math.abs(e[2] - cutL) + Math.abs(e[3] - cutR) >= 1;
        if (filter) { cutL += Math.max(-1, Math.min(1, e[2] - cutL)); cutR += Math.max(-1, Math.min(1, e[3] - cutR)); }
        final float a = cutL, b = cutR;
        main.post(new Runnable() { @Override public void run() {
            if (player == null) return;
            player.setVolume(e[0], e[1]);
            if (shade != null && filter) try { shade.set(a, b); } catch (RuntimeException ignored) { }
        } });
    }

    private void fail() { problem = "This phone can't play that video"; end(); }

    @Override void end() {
        playing = false; prepared = false;
        main.removeCallbacks(tick);
        if (shade != null) try { shade.release(); } catch (RuntimeException ignored) { }
        shade = null;
        if (player != null) player.release();
        player = null;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            main.removeCallbacks(this);
            if (player == null) return;
            if (playing) position = player.getCurrentPosition();
            main.postDelayed(this, 250);
        }
    };

    void pause() { if (player != null && playing) { player.pause(); playing = false; } }

    @Override public void resize(int w, int h) { }
    @Override public String title() { return video.title; }
    @Override public String message() { return problem != null ? problem : drawn ? null : "Opening…"; }
    @Override public void pointer(int a, float u, float v) { }
    @Override public boolean ready() { return drawn && problem == null; }
    @Override public boolean playing() { return playing; }
    @Override public int position() { return position; }
    @Override public int duration() { return duration; }

    @Override public void toggle() {
        main.post(new Runnable() { @Override public void run() {
            if (player == null || !prepared) return;
            if (playing) { player.pause(); playing = false; } else { player.start(); playing = true; }
        } });
    }

    @Override public void seek(final int ms) {
        position = ms;
        main.post(new Runnable() { @Override public void run() { if (player != null && prepared) player.seekTo(ms, MediaPlayer.SEEK_CLOSEST); } });
    }
}
