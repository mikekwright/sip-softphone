package com.github.mikekwright.sip.softphone.runtime.media.sdp;

import java.util.Locale;
import java.util.Optional;

/** Media direction attributes (RFC 8866 section 6.7). */
public enum Direction {
    SENDRECV, SENDONLY, RECVONLY, INACTIVE;

    public String attributeName() {
        return name().toLowerCase(Locale.ROOT);
    }

    static Optional<Direction> fromAttribute(String name) {
        for (Direction d : values()) {
            if (d.attributeName().equals(name)) {
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }

    /** The direction to answer with for an offer in this direction (RFC 3264 section 6.1). */
    public Direction answerTo() {
        return switch (this) {
            case SENDONLY -> RECVONLY;
            case RECVONLY -> SENDONLY;
            default -> this;
        };
    }
}
