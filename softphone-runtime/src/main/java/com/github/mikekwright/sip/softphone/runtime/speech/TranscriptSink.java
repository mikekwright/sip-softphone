package com.github.mikekwright.sip.softphone.runtime.speech;

import java.time.Duration;
import java.util.OptionalDouble;

/**
 * Where a transcription stream reports text. May be called from any thread. Partial results for
 * the current utterance may repeat; each utterance ends with exactly one final result.
 */
public interface TranscriptSink {
    void onText(String text, boolean isFinal, Duration start, Duration end, OptionalDouble confidence);

    /** The backend failed for one utterance; the stream stays usable. */
    default void onError(String detail) {
    }
}
