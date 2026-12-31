package com.dreamdock;

import android.media.audiofx.DynamicsProcessing;

/** Dulls high notes for each ear separately, the way a head does. Android 9 or newer. */
final class EarShade {
    private final DynamicsProcessing effect;

    EarShade(int session) {
        DynamicsProcessing.Config c = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION, 2, true, 2, false, 0, false, 0, false).build();
        effect = new DynamicsProcessing(0, session, c);
        set(0, 0);
        effect.setEnabled(true);
    }

    void set(float left, float right) {
        for (int ch = 0; ch < 2; ch++) {
            effect.setPreEqBandByChannelIndex(ch, 0, new DynamicsProcessing.EqBand(true, 1600, 0));
            effect.setPreEqBandByChannelIndex(ch, 1, new DynamicsProcessing.EqBand(true, 20000, -(ch == 0 ? left : right)));
        }
    }

    void release() { effect.release(); }
}
