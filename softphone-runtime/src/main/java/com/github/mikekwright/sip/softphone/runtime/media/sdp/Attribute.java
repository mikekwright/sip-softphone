package com.github.mikekwright.sip.softphone.runtime.media.sdp;

import java.util.Objects;
import java.util.Optional;

/** An {@code a=} line: a property ({@code a=sendrecv}) or a value ({@code a=rtpmap:0 PCMU/8000}). */
public record Attribute(String name, Optional<String> value) {
    public Attribute {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        if (name.isEmpty()) {
            throw new IllegalArgumentException("attribute name must not be empty");
        }
    }

    public static Attribute flag(String name) {
        return new Attribute(name, Optional.empty());
    }

    public static Attribute of(String name, String value) {
        return new Attribute(name, Optional.of(value));
    }

    static Attribute parse(String text) {
        int colon = text.indexOf(':');
        return colon < 0 ? flag(text) : of(text.substring(0, colon), text.substring(colon + 1));
    }

    String encode() {
        return "a=" + name + value.map(v -> ":" + v).orElse("");
    }
}
