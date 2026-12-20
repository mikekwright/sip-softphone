package com.github.mikekwright.sip.softphone.runtime.sip.jain;

import java.util.Objects;
import java.util.Optional;

/**
 * A party in a SIP request: {@code "Display" <sip:user@host:port>}. Replaces the legacy
 * {@code SipContact}, whose {@code contact} field was really the user part and whose
 * {@code sipAddress} was the host.
 *
 * @param user        user part, may be empty for a host-only URI
 * @param host        host or host:port
 * @param displayName optional display name
 */
public record SipAddress(String user, String host, Optional<String> displayName) {
    public SipAddress {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(displayName, "displayName");
        if (host.isBlank()) {
            throw new IllegalArgumentException("host must not be blank");
        }
    }

    public static SipAddress of(String user, String host) {
        return new SipAddress(user, host, Optional.empty());
    }

    String hostOnly() {
        int colon = host.lastIndexOf(':');
        return colon > 0 && !host.contains("]") ? host.substring(0, colon) : host;
    }

    int portOrMinusOne() {
        int colon = host.lastIndexOf(':');
        if (colon > 0 && !host.contains("]")) {
            try {
                return Integer.parseInt(host.substring(colon + 1));
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return -1;
    }
}
