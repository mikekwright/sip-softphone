package com.github.mikekwright.sip.softphone.core.event;

import com.github.mikekwright.sip.softphone.core.call.CallId;

import java.time.Instant;

/** RTP media is flowing with the negotiated codec, for example {@code PCMU/8000}. */
public record MediaStarted(CallId callId, long sequence, Instant timestamp, String codec) implements CallEvent {
    @Override
    public String type() {
        return "media_started";
    }
}
