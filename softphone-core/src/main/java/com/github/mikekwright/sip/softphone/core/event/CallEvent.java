package com.github.mikekwright.sip.softphone.core.event;

import com.github.mikekwright.sip.softphone.core.call.CallId;

import java.time.Instant;

/**
 * An event of one call session. Implementations are immutable records. The set is open so new
 * event types can be added without breaking front ends: consumers must ignore unknown types.
 */
public interface CallEvent {
    CallId callId();

    /** Per-call sequence number, starting at 1. */
    long sequence();

    Instant timestamp();

    /** Stable, lower-case type name used by front ends, for example {@code state_changed}. */
    String type();
}
