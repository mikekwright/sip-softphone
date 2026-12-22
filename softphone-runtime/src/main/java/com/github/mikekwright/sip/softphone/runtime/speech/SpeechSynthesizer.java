package com.github.mikekwright.sip.softphone.runtime.speech;

import java.util.concurrent.CompletableFuture;

/** Text-to-speech backend (spec 007). Thread safe. */
public interface SpeechSynthesizer extends AutoCloseable {

    /** Renders text as 8 kHz mono 16-bit PCM. */
    CompletableFuture<short[]> synthesize(String text);

    @Override
    default void close() {
    }
}
