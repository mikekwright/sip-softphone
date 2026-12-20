package com.github.mikekwright.sip.softphone.core.event;

import com.github.mikekwright.sip.softphone.core.call.CallId;

import java.time.Duration;
import java.time.Instant;

/** A DTMF digit (0-9, *, #, A-D) received as an RFC 4733 telephone event. */
public record DtmfReceived(CallId callId, long sequence, Instant timestamp, char digit, Duration duration)
        implements CallEvent {
    @Override
    public String type() {
        return "dtmf_received";
    }
}
