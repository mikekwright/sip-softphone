package com.github.mikekwright.sip.softphone.runtime.media;

/**
 * Energy-based voice activity detection on 20 ms frames of 8 kHz PCM (spec 010).
 *
 * <p>Speech starts after {@code attackFrames} consecutive frames above the threshold and stops
 * after {@code releaseFrames} consecutive frames below it, so short clicks and short pauses
 * between words do not flip the state. Not thread safe.
 */
public final class VoiceActivityDetector {
    /** Result of feeding one frame. */
    public enum Change { NONE, STARTED, STOPPED }

    private final double thresholdDbfs;
    private final int attackFrames;
    private final int releaseFrames;
    private boolean speaking;
    private int above;
    private int below;

    public VoiceActivityDetector(double thresholdDbfs, int attackFrames, int releaseFrames) {
        this.thresholdDbfs = thresholdDbfs;
        this.attackFrames = attackFrames;
        this.releaseFrames = releaseFrames;
    }

    /** Defaults: -40 dBFS, 3 frames (60 ms) to start, 15 frames (300 ms) to stop. */
    public static VoiceActivityDetector defaults() {
        return new VoiceActivityDetector(-40.0, 3, 15);
    }

    public boolean isSpeaking() {
        return speaking;
    }

    public Change accept(short[] frame) {
        boolean voiced = levelDbfs(frame) > thresholdDbfs;
        if (voiced) {
            above++;
            below = 0;
            if (!speaking && above >= attackFrames) {
                speaking = true;
                return Change.STARTED;
            }
        } else {
            below++;
            above = 0;
            if (speaking && below >= releaseFrames) {
                speaking = false;
                return Change.STOPPED;
            }
        }
        return Change.NONE;
    }

    /** RMS level in dBFS; -120 for digital silence. */
    public static double levelDbfs(short[] frame) {
        if (frame.length == 0) {
            return -120.0;
        }
        double sum = 0;
        for (short s : frame) {
            sum += (double) s * s;
        }
        double rms = Math.sqrt(sum / frame.length);
        return rms < 1e-9 ? -120.0 : 20 * Math.log10(rms / 32768.0);
    }
}
