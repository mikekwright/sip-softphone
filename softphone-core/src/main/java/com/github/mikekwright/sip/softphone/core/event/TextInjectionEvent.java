package com.github.mikekwright.sip.softphone.core.event;

import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.InjectionId;
import com.github.mikekwright.sip.softphone.core.call.InjectionStatus;

import java.time.Instant;
import java.util.Optional;

/** Progress of one text injection (spec 007). */
public record TextInjectionEvent(CallId callId, long sequence, Instant timestamp, InjectionId injectionId,
                                 InjectionStatus status, String text, Optional<String> detail) implements CallEvent {
    @Override
    public String type() {
        return "text_" + status.name().toLowerCase(java.util.Locale.ROOT);
    }
}
