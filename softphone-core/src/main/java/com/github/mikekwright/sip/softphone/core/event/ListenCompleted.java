package com.github.mikekwright.sip.softphone.core.event;

import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.transcript.ListenResult;

import java.time.Instant;

/** A listen operation (spec 010) finished. */
public record ListenCompleted(CallId callId, long sequence, Instant timestamp, ListenResult result) implements CallEvent {
    @Override
    public String type() {
        return "listen_completed";
    }
}
