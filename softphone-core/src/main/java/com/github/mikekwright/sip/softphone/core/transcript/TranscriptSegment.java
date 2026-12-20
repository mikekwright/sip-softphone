package com.github.mikekwright.sip.softphone.core.transcript;

import java.time.Duration;
import java.util.Objects;
import java.util.OptionalDouble;

/**
 * Recognised speech of the remote party.
 *
 * <p>A backend may emit any number of partial segments with the same {@code segmentId}, each
 * replacing the previous one, followed by exactly one final segment with that id.
 *
 * @param segmentId  identifies the utterance within the call, starting at 1
 * @param text       recognised text, never null, may be empty
 * @param isFinal    true when the backend will not revise this utterance again
 * @param start      offset of the utterance start from the start of call media
 * @param end        offset of the utterance end from the start of call media
 * @param confidence backend confidence in [0, 1], when the backend reports one
 */
public record TranscriptSegment(int segmentId, String text, boolean isFinal, Duration start, Duration end,
                                OptionalDouble confidence) {
    public TranscriptSegment {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        Objects.requireNonNull(confidence, "confidence");
        if (segmentId < 1) {
            throw new IllegalArgumentException("segmentId starts at 1");
        }
        if (end.compareTo(start) < 0) {
            throw new IllegalArgumentException("end before start");
        }
    }
}
