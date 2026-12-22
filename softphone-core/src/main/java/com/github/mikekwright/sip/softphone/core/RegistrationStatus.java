package com.github.mikekwright.sip.softphone.core;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Registration state of the account.
 *
 * @param state     the current state
 * @param registrar the registrar URI, or empty when registration is disabled
 * @param expiresAt when the current binding expires, when registered
 * @param detail    the last failure or status text, for display
 */
public record RegistrationStatus(State state, Optional<String> registrar, Optional<Instant> expiresAt,
                                 Optional<String> detail) {

    public enum State {
        /** Registration is not configured. */
        DISABLED,
        UNREGISTERED,
        REGISTERING,
        REGISTERED,
        FAILED
    }

    public RegistrationStatus {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(registrar, "registrar");
        Objects.requireNonNull(expiresAt, "expiresAt");
        Objects.requireNonNull(detail, "detail");
    }

    public static RegistrationStatus disabled() {
        return new RegistrationStatus(State.DISABLED, Optional.empty(), Optional.empty(), Optional.empty());
    }
}
