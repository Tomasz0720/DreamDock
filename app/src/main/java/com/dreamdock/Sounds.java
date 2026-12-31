package com.dreamdock;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import com.dreamdock.core.Host;
import com.dreamdock.core.Spatial;

/** Soft synthesised pulses. Every sound swells in and fades out, so nothing clicks. */
final class Sounds {
    private static final int RATE = 48000, VOICES = 3;
    private final AudioTrack[][] tracks = new AudioTrack[6][];
    private final int[] next = new int[6];

    Sounds() {
        tracks[Host.TICK] = make(.20f, .014f, 22, .42f, 294);
        tracks[Host.HOVER] = make(.12f, .020f, 34, .22f, 392);
        tracks[Host.OPEN] = make(.42f, .022f, 12, .38f, 294, 440);
        tracks[Host.CLOSE] = make(.40f, .022f, 13, .34f, 440, 294);
        tracks[Host.POP] = make(.34f, .008f, 13, .46f, 523, 784);
        tracks[Host.FINISH] = make(1.7f, .030f, 3, .40f, 294, 370, 440, 587);
    }

    /** Notes start one after another, each a sine with a touch of its octave. */
    private static AudioTrack[] make(float seconds, float swell, float decay, float volume, float... hz) {
        short[] s = new short[(int) (seconds*RATE)];
        for (int i = 0; i < s.length; i++) {
            float v = 0;
            for (int k = 0; k < hz.length; k++) {
                float t = i/(float) RATE - k*.085f;
                if (t <= 0) continue;
                double in = t < swell ? .5 - .5*Math.cos(Math.PI*t/swell) : 1, out = Math.exp(-decay*Math.max(0, t - swell));
                v += in*out*(Math.sin(2*Math.PI*hz[k]*t) + .16*Math.sin(4*Math.PI*hz[k]*t)*out);
            }
            float left = (s.length - i)/(RATE*.03f);
            s[i] = (short) (v/(1 + .35f*(hz.length - 1))*volume*Math.min(1, left)*30000);
        }
        AudioTrack[] a = new AudioTrack[VOICES];
        for (int n = 0; n < VOICES; n++) try {
            a[n] = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(s.length*2).build();
            a[n].write(s, 0, s.length);
        } catch (RuntimeException e) { a[n] = null; }
        return a;
    }

    @SuppressWarnings("deprecation")
    void play(int which, float volume, float azimuth) {
        if (volume <= .01f) return;
        // Taking turns lets one pulse fade while the next begins.
        AudioTrack a = tracks[which][next[which] = (next[which] + 1) % VOICES];
        if (a == null) return;
        float[] e = Spatial.ears(azimuth);
        try {
            a.stop();
            a.reloadStaticData();
            a.setStereoVolume(volume*e[0], volume*e[1]);
            a.play();
        } catch (IllegalStateException ignored) { }
    }

    void release() { for (AudioTrack[] l : tracks) for (AudioTrack a : l) if (a != null) a.release(); }
}
