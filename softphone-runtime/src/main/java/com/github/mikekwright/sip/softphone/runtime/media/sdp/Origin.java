package com.github.mikekwright.sip.softphone.runtime.media.sdp;

import java.util.Objects;

/**
 * The {@code o=} line. Session id and version are unsigned decimal numbers that may exceed
 * 32 bits (they are often NTP timestamps), so they are kept as strings of digits.
 */
public record Origin(String username, String sessionId, String sessionVersion, String netType, String addrType,
                     String address) {
    public Origin {
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(sessionVersion, "sessionVersion");
        Objects.requireNonNull(netType, "netType");
        Objects.requireNonNull(addrType, "addrType");
        Objects.requireNonNull(address, "address");
        if (username.isEmpty() || username.contains(" ")) {
            throw new IllegalArgumentException("origin username must be a single token, use '-' when unknown");
        }
        if (!sessionId.matches("\\d+") || !sessionVersion.matches("\\d+")) {
            throw new IllegalArgumentException("session id and version must be numeric");
        }
    }

    public static Origin ip4(String username, String sessionId, String sessionVersion, String address) {
        return new Origin(username, sessionId, sessionVersion, "IN", addressType(address), address);
    }

    static String addressType(String address) {
        return address.contains(":") ? "IP6" : "IP4";
    }

    String encode() {
        return "o=" + String.join(" ", username, sessionId, sessionVersion, netType, addrType, address);
    }
}
