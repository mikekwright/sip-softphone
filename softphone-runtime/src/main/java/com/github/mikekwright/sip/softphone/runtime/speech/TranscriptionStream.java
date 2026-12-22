package com.github.mikekwright.sip.softphone.runtime.speech;

import java.util.concurrent.CompletableFuture;

/**
 * Audio of one call going into a transcriber. Called on the session's event loop, so
 * implementations must not block: hand slow work to another thread.
 */
public interface TranscriptionStream extends AutoCloseable {

    /**
     * One 20 ms frame of remote audio. {@code speaking} is the session's voice activity state for
     * this frame; backends that segment by utterance use its falling edge as the utterance end.
     */
    void accept(short[] frame, boolean speaking);

    /** Completes when every utterance received so far has produced its final segment. */
    default CompletableFuture<Void> flush() {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    default void close() {
    }
}
