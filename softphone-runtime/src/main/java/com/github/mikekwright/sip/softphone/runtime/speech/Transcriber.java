package com.github.mikekwright.sip.softphone.runtime.speech;

import com.github.mikekwright.sip.softphone.core.call.CallId;

/** Speech-to-text backend (spec 006). Opens one stream per connected call. Thread safe. */
public interface Transcriber extends AutoCloseable {

    TranscriptionStream open(CallId callId, TranscriptSink sink);

    /** A transcriber that never produces text. */
    static Transcriber none() {
        return (callId, sink) -> new TranscriptionStream() {
            @Override
            public void accept(short[] frame, boolean speaking) {
            }
        };
    }

    @Override
    default void close() {
    }
}
