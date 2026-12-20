package com.github.mikekwright.sip.softphone.core.call;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * How a call ended.
 *
 * @param reason     the reason category
 * @param sipStatus  the SIP status code that ended the call, when there was one
 * @param detail     human-readable detail such as the reason phrase
 */
public record CallEnd(EndReason reason, OptionalInt sipStatus, Optional<String> detail) {
    public CallEnd {
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(sipStatus, "sipStatus");
        Objects.requireNonNull(detail, "detail");
    }

    public static CallEnd of(EndReason reason) {
        return new CallEnd(reason, OptionalInt.empty(), Optional.empty());
    }

    public static CallEnd of(EndReason reason, String detail) {
        return new CallEnd(reason, OptionalInt.empty(), Optional.ofNullable(detail));
    }

    public static CallEnd sip(EndReason reason, int status, String phrase) {
        return new CallEnd(reason, OptionalInt.of(status), Optional.ofNullable(phrase));
    }

    /** Maps a final INVITE failure response to a reason. */
    public static CallEnd fromFinalResponse(int status, String phrase) {
        EndReason reason = switch (status) {
            case 486, 600 -> EndReason.BUSY;
            case 401, 403, 407 -> EndReason.AUTH_FAILED;
            case 408, 480 -> EndReason.NO_ANSWER;
            case 487 -> EndReason.CANCELLED;
            default -> EndReason.REJECTED;
        };
        return sip(reason, status, phrase);
    }
}
