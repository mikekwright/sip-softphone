package com.github.mikekwright.sip.softphone.core.call;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Identity of one call session. It is the correlation id on every event and log line (spec 015)
 * and the handle MCP clients use to re-attach to a call (spec 009). It is not the SIP Call-ID.
 */
public record CallId(String value) implements Comparable<CallId> {
    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final SecureRandom RANDOM = new SecureRandom();

    public CallId {
        Objects.requireNonNull(value, "value");
        if (!FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("call id must match " + FORMAT.pattern() + ": " + value);
        }
    }

    /** A new random id such as {@code call-3f9a1c2b7d}. */
    public static CallId random() {
        byte[] bytes = new byte[5];
        RANDOM.nextBytes(bytes);
        return new CallId("call-" + HexFormat.of().formatHex(bytes));
    }

    public static CallId of(String value) {
        return new CallId(value);
    }

    @Override
    public int compareTo(CallId other) {
        return value.compareTo(other.value);
    }

    @Override
    public String toString() {
        return value;
    }
}
