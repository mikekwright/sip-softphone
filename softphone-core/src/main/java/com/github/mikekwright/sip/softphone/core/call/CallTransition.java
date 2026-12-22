package com.github.mikekwright.sip.softphone.core.call;

import java.util.Objects;
import java.util.Optional;

/** One state machine step. {@code end} is present exactly when {@code to} is terminal. */
public record CallTransition(CallState from, CallState to, CallTrigger trigger, Optional<CallEnd> end) {
    public CallTransition {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(trigger, "trigger");
        Objects.requireNonNull(end, "end");
    }
}
