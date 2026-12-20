package com.github.mikekwright.sip.softphone.runtime.media.sdp;

import java.util.Objects;

/** The {@code c=} line, unicast only. */
public record Connection(String netType, String addrType, String address) {
    public Connection {
        Objects.requireNonNull(netType, "netType");
        Objects.requireNonNull(addrType, "addrType");
        Objects.requireNonNull(address, "address");
    }

    public static Connection of(String address) {
        return new Connection("IN", Origin.addressType(address), address);
    }

    String encode() {
        return "c=" + netType + " " + addrType + " " + address;
    }
}
