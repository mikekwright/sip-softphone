package com.github.mikekwright.sip.softphone.runtime.speech;

import com.github.mikekwright.sip.softphone.runtime.media.Pcm;

import java.util.concurrent.CompletableFuture;

/**
 * Renders text as a short tone per word. No external service: the default when no speech service
 * is configured, so text injection still has observable, correctly timed behaviour.
 */
public final class ToneSynthesizer implements SpeechSynthesizer {
    private static final double[] PITCHES = {440, 494, 523, 587, 659};

    @Override
    public CompletableFuture<short[]> synthesize(String text) {
        return CompletableFuture.completedFuture(render(text));
    }

    /** Each word becomes 220 ms of tone and 80 ms of silence, so the result reads as one utterance. */
    public static short[] render(String text) {
        String[] words = text.trim().split("\\s+");
        short[][] parts = new short[words.length * 2 + 1][];
        for (int i = 0; i < words.length; i++) {
            double f = PITCHES[Math.abs(words[i].hashCode()) % PITCHES.length];
            parts[2 * i] = Pcm.tone(f, 220, 0.3);
            parts[2 * i + 1] = Pcm.silence(80);
        }
        parts[parts.length - 1] = Pcm.silence(100);
        return Pcm.concat(parts);
    }
}
