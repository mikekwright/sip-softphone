package com.github.mikekwright.sip.softphone.core.transcript;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Result of listen-until-silence.
 *
 * @param outcome    why the listen finished
 * @param transcript final segments joined with single spaces; empty if nothing was recognised
 * @param segments   the final segments received during the listen, in order
 * @param elapsed    time from the start of the listen to completion
 * @param heardSpeech true when voice activity or transcript text was detected
 */
public record ListenResult(ListenOutcome outcome, String transcript, List<TranscriptSegment> segments,
                           Duration elapsed, boolean heardSpeech) {
    public ListenResult {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(transcript, "transcript");
        Objects.requireNonNull(elapsed, "elapsed");
        segments = List.copyOf(segments);
    }
}
