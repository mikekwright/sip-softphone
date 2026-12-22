package com.github.mikekwright.sip.softphone.core.call;

import java.time.Duration;
import java.util.Objects;

/**
 * A request to place an outbound call.
 *
 * @param destination a telephone number, a user part, or a full {@code sip:} URI
 * @param ringTimeout how long to wait for an answer before cancelling the call
 */
public record CallRequest(String destination, Duration ringTimeout) {
    public static final Duration DEFAULT_RING_TIMEOUT = Duration.ofSeconds(60);

    public CallRequest {
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(ringTimeout, "ringTimeout");
        destination = destination.strip();
        if (destination.isEmpty()) {
            throw new IllegalArgumentException("destination must not be blank");
        }
        if (ringTimeout.isNegative() || ringTimeout.isZero()) {
            throw new IllegalArgumentException("ringTimeout must be positive");
        }
    }

    public static CallRequest to(String destination) {
        return new CallRequest(destination, DEFAULT_RING_TIMEOUT);
    }
}
