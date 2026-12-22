package com.github.mikekwright.sip.softphone.runtime.media.sdp;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** One {@code m=} section with its own connection and attributes. */
public record MediaDescription(String media, int port, String protocol, List<String> formats,
                               Optional<Connection> connection, List<Attribute> attributes) {
    public MediaDescription {
        Objects.requireNonNull(media, "media");
        Objects.requireNonNull(protocol, "protocol");
        Objects.requireNonNull(connection, "connection");
        formats = List.copyOf(formats);
        attributes = List.copyOf(attributes);
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("port out of range: " + port);
        }
        if (formats.isEmpty()) {
            throw new IllegalArgumentException("a media description needs at least one format");
        }
    }

    /** Payload types of an RTP media section, in preference order. */
    public List<Integer> payloadTypes() {
        List<Integer> types = new ArrayList<>();
        for (String f : formats) {
            try {
                types.add(Integer.parseInt(f));
            } catch (NumberFormatException e) {
                throw new SdpParseException("non-numeric RTP format: " + f);
            }
        }
        return types;
    }

    public List<RtpMap> rtpMaps() {
        return attributes.stream().filter(a -> a.name().equals("rtpmap") && a.value().isPresent())
                .map(a -> RtpMap.parse(a.value().get())).toList();
    }

    /** The rtpmap for a payload type, falling back to the RFC 3551 static assignments. */
    public Optional<RtpMap> rtpMap(int payloadType) {
        Optional<RtpMap> explicit = rtpMaps().stream().filter(m -> m.payloadType() == payloadType).findFirst();
        if (explicit.isPresent()) {
            return explicit;
        }
        return switch (payloadType) {
            case 0 -> Optional.of(RtpMap.of(0, "PCMU", 8000));
            case 8 -> Optional.of(RtpMap.of(8, "PCMA", 8000));
            default -> Optional.empty();
        };
    }

    public Optional<String> attribute(String name) {
        return attributes.stream().filter(a -> a.name().equals(name)).findFirst().flatMap(Attribute::value);
    }

    public Direction direction() {
        for (Attribute a : attributes) {
            Optional<Direction> d = Direction.fromAttribute(a.name());
            if (d.isPresent()) {
                return d.get();
            }
        }
        return Direction.SENDRECV;
    }

    String encode() {
        StringBuilder b = new StringBuilder();
        b.append("m=").append(media).append(' ').append(port).append(' ').append(protocol);
        for (String f : formats) {
            b.append(' ').append(f);
        }
        b.append(SessionDescription.CRLF);
        connection.ifPresent(c -> b.append(c.encode()).append(SessionDescription.CRLF));
        for (Attribute a : attributes) {
            b.append(a.encode()).append(SessionDescription.CRLF);
        }
        return b.toString();
    }
}
