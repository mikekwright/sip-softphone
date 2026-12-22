package com.github.mikekwright.sip.softphone.core.event;

import com.github.mikekwright.sip.softphone.core.call.CallEnd;
import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.CallState;
import com.github.mikekwright.sip.softphone.core.call.CallTrigger;

import java.time.Instant;
import java.util.Optional;

/** Emitted for every call state machine transition (spec 011). */
public record CallStateChanged(CallId callId, long sequence, Instant timestamp, CallState from, CallState to,
                               CallTrigger trigger, Optional<CallEnd> end) implements CallEvent {
    @Override
    public String type() {
        return "state_changed";
    }
}
