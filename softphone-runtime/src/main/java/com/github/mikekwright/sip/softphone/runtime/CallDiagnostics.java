package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.call.CallDirection;
import com.github.mikekwright.sip.softphone.core.call.CallEnd;
import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.CallState;

import java.time.Instant;
import java.util.Optional;

/**
 * A point-in-time view of one call for troubleshooting (spec 015). Every field is safe to log:
 * nothing here carries credentials or audio.
 *
 * @param connectedAt     when the call reached CONNECTED, if it did
 * @param lastSequence    sequence number of the newest event in the call's log
 * @param subscribers     event subscribers still attached
 * @param droppedEvents   events dropped because a subscriber fell behind
 * @param media           RTP counters, zero until media starts
 */
public record CallDiagnostics(CallId callId, CallDirection direction, String remoteParty, CallState state,
                              Instant createdAt, Optional<Instant> connectedAt, Optional<CallEnd> end,
                              long lastSequence, int subscribers, long droppedEvents, Media media) {

    /** RTP counters; mirrors the runtime's media stats without exposing media types to front ends. */
    public record Media(long packetsSent, long packetsReceived, long packetsLost, long packetsDiscarded,
                        long dtmfSent, long dtmfReceived) {
        public static final Media NONE = new Media(0, 0, 0, 0, 0, 0);
    }
}
