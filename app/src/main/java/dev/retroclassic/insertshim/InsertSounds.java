package dev.retroclassic.insertshim;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import java.util.Random;

/** Synthesised "tick" (cart lands) and "clunk" (cart seats). No audio files needed. */
final class InsertSounds {
    private static final int RATE = 22050;

    private AudioTrack tick;
    private AudioTrack clunk;

    InsertSounds() {
        tick = build(synthTick());
        clunk = build(synthClunk());
    }

    void playTick() { play(tick); }

    void playClunk() { play(clunk); }

    void release() {
        if (tick != null) tick.release();
        if (clunk != null) clunk.release();
        tick = null;
        clunk = null;
    }

    private static void play(AudioTrack t) {
        if (t == null) return;
        try {
            t.stop();
            t.reloadStaticData();
            t.play();
        } catch (IllegalStateException ignored) {
            // sound is decoration only
        }
    }

    private static AudioTrack build(short[] pcm) {
        try {
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.length * 2)
                    .build();
            t.write(pcm, 0, pcm.length);
            return t;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static short[] synthTick() {
        int n = RATE * 30 / 1000;
        short[] out = new short[n];
        Random rnd = new Random(7);
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double env = Math.exp(-t / 0.006);
            double v = 0.55 * Math.sin(2 * Math.PI * 1900 * t) + 0.35 * (rnd.nextDouble() * 2 - 1);
            out[i] = (short) (v * env * 0.45 * Short.MAX_VALUE);
        }
        return out;
    }

    private static short[] synthClunk() {
        int n = RATE * 220 / 1000;
        short[] out = new short[n];
        Random rnd = new Random(11);
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double freq = 60 + 90 * Math.exp(-t / 0.03);            // pitch drops 150 -> 60 Hz
            phase += 2 * Math.PI * freq / RATE;
            double thump = Math.sin(phase) * Math.exp(-t / 0.05);
            double click = (rnd.nextDouble() * 2 - 1) * Math.exp(-t / 0.003);
            double latch = 0;                                        // second click: the latch
            double tl = t - 0.075;
            if (tl > 0) latch = (rnd.nextDouble() * 2 - 1) * 0.35 * Math.exp(-tl / 0.004);
            double v = 0.9 * thump + 0.5 * click + latch;
            v = Math.max(-1, Math.min(1, v));
            out[i] = (short) (v * 0.8 * Short.MAX_VALUE);
        }
        return out;
    }
}
