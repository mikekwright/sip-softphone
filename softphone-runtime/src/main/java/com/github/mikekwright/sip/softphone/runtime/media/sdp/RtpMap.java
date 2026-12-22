package com.github.mikekwright.sip.softphone.runtime.media.sdp;

import java.util.Objects;
import java.util.Optional;

/**
 * An {@code a=rtpmap:<pt> <encoding>/<clock>[/<params>]} value. {@code parameters} carries the
 * channel count for audio.
 */
public record RtpMap(int payloadType, String encoding, int clockRate, Optional<String> parameters) {
    public RtpMap {
        Objects.requireNonNull(encoding, "encoding");
        Objects.requireNonNull(parameters, "parameters");
        if (payloadType < 0 || payloadType > 127) {
            throw new IllegalArgumentException("payload type out of range: " + payloadType);
        }
    }

    public static RtpMap of(int payloadType, String encoding, int clockRate) {
        return new RtpMap(payloadType, encoding, clockRate, Optional.empty());
    }

    static RtpMap parse(String value) {
        String[] parts = value.trim().split("\\s+", 2);
        if (parts.length != 2) {
            throw new SdpParseException("bad rtpmap: " + value);
        }
        String[] enc = parts[1].split("/");
        if (enc.length < 2) {
            throw new SdpParseException("bad rtpmap encoding: " + value);
        }
        try {
            return new RtpMap(Integer.parseInt(parts[0]), enc[0], Integer.parseInt(enc[1]),
                    enc.length > 2 ? Optional.of(enc[2]) : Optional.empty());
        } catch (NumberFormatException e) {
            throw new SdpParseException("bad rtpmap number: " + value);
        }
    }

    public Attribute toAttribute() {
        return Attribute.of("rtpmap", payloadType + " " + encoding + "/" + clockRate + parameters.map(p -> "/" + p).orElse(""));
    }
}
