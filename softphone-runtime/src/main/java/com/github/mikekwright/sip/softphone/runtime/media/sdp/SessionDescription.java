package com.github.mikekwright.sip.softphone.runtime.media.sdp;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * An SDP session description (RFC 8866). Immutable. {@link #encode()} writes the fields in the
 * order the RFC requires: v, o, s, i, c, t, a, then each media section.
 */
public record SessionDescription(Origin origin, String sessionName, Optional<String> information,
                                 Optional<Connection> connection, long startTime, long stopTime,
                                 List<Attribute> attributes, List<MediaDescription> media) {
    static final String CRLF = "\r\n";

    public SessionDescription {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(sessionName, "sessionName");
        Objects.requireNonNull(information, "information");
        Objects.requireNonNull(connection, "connection");
        attributes = List.copyOf(attributes);
        media = List.copyOf(media);
        if (sessionName.isEmpty()) {
            // RFC 8866 5.3: use a single space when there is no meaningful name.
            sessionName = " ";
        }
        if (connection.isEmpty() && media.stream().anyMatch(m -> m.connection().isEmpty())) {
            throw new IllegalArgumentException("every media section needs a c= line when there is no session-level one");
        }
    }

    public String encode() {
        StringBuilder b = new StringBuilder();
        b.append("v=0").append(CRLF);
        b.append(origin.encode()).append(CRLF);
        b.append("s=").append(sessionName).append(CRLF);
        information.ifPresent(i -> b.append("i=").append(i).append(CRLF));
        connection.ifPresent(c -> b.append(c.encode()).append(CRLF));
        b.append("t=").append(startTime).append(' ').append(stopTime).append(CRLF);
        for (Attribute a : attributes) {
            b.append(a.encode()).append(CRLF);
        }
        for (MediaDescription m : media) {
            b.append(m.encode());
        }
        return b.toString();
    }

    @Override
    public String toString() {
        return encode();
    }

    /** The first audio section, if any. */
    public Optional<MediaDescription> audio() {
        return media.stream().filter(m -> m.media().equals("audio")).findFirst();
    }

    /** The connection that applies to a media section: its own, else the session-level one. */
    public Connection connectionFor(MediaDescription m) {
        return m.connection().or(() -> connection).orElseThrow(() -> new SdpParseException("no connection address"));
    }

    /** Parses SDP text. Accepts LF or CRLF line endings; ignores lines we do not model (b, r, z, k, e, p, u). */
    public static SessionDescription parse(String text) {
        Objects.requireNonNull(text, "text");
        Origin origin = null;
        String name = null;
        String info = null;
        Connection sessionConnection = null;
        long start = 0;
        long stop = 0;
        boolean sawTiming = false;
        boolean sawVersion = false;
        List<Attribute> sessionAttributes = new ArrayList<>();
        List<MediaDescription> media = new ArrayList<>();
        MediaBuilder current = null;

        for (String raw : text.split("\r?\n")) {
            if (raw.isEmpty()) {
                continue;
            }
            if (raw.length() < 2 || raw.charAt(1) != '=') {
                throw new SdpParseException("malformed line: " + raw);
            }
            char type = raw.charAt(0);
            String value = raw.substring(2);
            if (!sawVersion) {
                if (type != 'v' || !value.equals("0")) {
                    throw new SdpParseException("SDP must start with v=0");
                }
                sawVersion = true;
                continue;
            }
            switch (type) {
                case 'o' -> origin = parseOrigin(value);
                case 's' -> name = value;
                case 'i' -> {
                    if (current == null) {
                        info = value;
                    }
                }
                case 'c' -> {
                    Connection c = parseConnection(value);
                    if (current == null) {
                        sessionConnection = c;
                    } else {
                        current.connection = c;
                    }
                }
                case 't' -> {
                    String[] p = value.trim().split("\\s+");
                    if (p.length != 2) {
                        throw new SdpParseException("bad t= line: " + raw);
                    }
                    try {
                        start = Long.parseLong(p[0]);
                        stop = Long.parseLong(p[1]);
                    } catch (NumberFormatException e) {
                        throw new SdpParseException("bad t= line: " + raw);
                    }
                    sawTiming = true;
                }
                case 'a' -> {
                    Attribute a = Attribute.parse(value);
                    if (current == null) {
                        sessionAttributes.add(a);
                    } else {
                        current.attributes.add(a);
                    }
                }
                case 'm' -> {
                    if (current != null) {
                        media.add(current.build());
                    }
                    current = MediaBuilder.parse(value);
                }
                default -> {
                    // b=, r=, z=, k=, e=, p=, u= are legal but not used by this softphone.
                }
            }
        }
        if (current != null) {
            media.add(current.build());
        }
        if (!sawVersion) {
            throw new SdpParseException("empty SDP");
        }
        if (origin == null) {
            throw new SdpParseException("missing o= line");
        }
        if (name == null) {
            throw new SdpParseException("missing s= line");
        }
        if (!sawTiming) {
            throw new SdpParseException("missing t= line");
        }
        try {
            return new SessionDescription(origin, name, Optional.ofNullable(info), Optional.ofNullable(sessionConnection),
                    start, stop, sessionAttributes, media);
        } catch (IllegalArgumentException e) {
            throw new SdpParseException(e.getMessage());
        }
    }

    private static Origin parseOrigin(String value) {
        String[] p = value.trim().split("\\s+");
        if (p.length != 6) {
            throw new SdpParseException("bad o= line: " + value);
        }
        try {
            return new Origin(p[0], p[1], p[2], p[3], p[4], p[5]);
        } catch (IllegalArgumentException e) {
            throw new SdpParseException("bad o= line: " + value);
        }
    }

    private static Connection parseConnection(String value) {
        String[] p = value.trim().split("\\s+");
        if (p.length != 3) {
            throw new SdpParseException("bad c= line: " + value);
        }
        String address = p[2];
        int slash = address.indexOf('/');
        if (slash >= 0) {
            address = address.substring(0, slash);
        }
        return new Connection(p[0], p[1], address);
    }

    private static final class MediaBuilder {
        final String media;
        final int port;
        final String protocol;
        final List<String> formats;
        Connection connection;
        final List<Attribute> attributes = new ArrayList<>();

        private MediaBuilder(String media, int port, String protocol, List<String> formats) {
            this.media = media;
            this.port = port;
            this.protocol = protocol;
            this.formats = formats;
        }

        static MediaBuilder parse(String value) {
            String[] p = value.trim().split("\\s+");
            if (p.length < 4) {
                throw new SdpParseException("bad m= line: " + value);
            }
            String portText = p[1];
            int slash = portText.indexOf('/');
            if (slash >= 0) {
                portText = portText.substring(0, slash);
            }
            int port;
            try {
                port = Integer.parseInt(portText);
            } catch (NumberFormatException e) {
                throw new SdpParseException("bad m= port: " + value);
            }
            List<String> formats = new ArrayList<>(List.of(p).subList(3, p.length));
            return new MediaBuilder(p[0], port, p[2], formats);
        }

        MediaDescription build() {
            try {
                return new MediaDescription(media, port, protocol, formats, Optional.ofNullable(connection), attributes);
            } catch (IllegalArgumentException e) {
                throw new SdpParseException(e.getMessage());
            }
        }
    }
}
