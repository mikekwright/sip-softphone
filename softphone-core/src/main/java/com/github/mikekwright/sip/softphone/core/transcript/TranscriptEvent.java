package com.github.mikekwright.sip.softphone.core.transcript;

import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.event.CallEvent;

import java.time.Instant;

/** A partial or final transcript segment of the remote party's speech (spec 006). */
public record TranscriptEvent(CallId callId, long sequence, Instant timestamp, TranscriptSegment segment)
        implements CallEvent {
    @Override
    public String type() {
        return segment.isFinal() ? "transcript_final" : "transcript_partial";
    }
}
