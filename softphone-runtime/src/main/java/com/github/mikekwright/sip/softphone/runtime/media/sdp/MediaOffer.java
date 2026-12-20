package com.github.mikekwright.sip.softphone.runtime.media.sdp;

import com.github.mikekwright.sip.softphone.runtime.media.AudioCodec;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Builds our SDP offers and answers and reads the remote side's (RFC 3264). One audio stream:
 * G.711 codecs in preference order plus telephone-event for DTMF.
 */
public final class MediaOffer {
    public static final int DEFAULT_DTMF_PAYLOAD_TYPE = 101;

    /** What we can do locally. */
    public record LocalMedia(String address, int rtpPort, List<AudioCodec> codecs, int dtmfPayloadType, int ptimeMillis) {
        public LocalMedia {
            Objects.requireNonNull(address, "address");
            codecs = List.copyOf(codecs);
            if (codecs.isEmpty()) {
                throw new IllegalArgumentException("at least one codec");
            }
        }
    }

    /** The result of negotiation: where to send, with what. */
    public record Negotiated(InetSocketAddress remote, AudioCodec codec, int payloadType, OptionalInt dtmfPayloadType,
                             Direction direction) {
        public String codecName() {
            return codec.displayName();
        }
    }

    /** An SDP answer and the media it agrees to. */
    public record Answer(SessionDescription sdp, Negotiated media) {
    }

    private MediaOffer() {
    }

    public static SessionDescription offer(LocalMedia local, String sessionId, String version) {
        List<String> formats = new ArrayList<>();
        List<Attribute> attributes = new ArrayList<>();
        for (AudioCodec c : local.codecs()) {
            formats.add(Integer.toString(c.staticPayloadType()));
            attributes.add(RtpMap.of(c.staticPayloadType(), c.encodingName(), c.clockRate()).toAttribute());
        }
        formats.add(Integer.toString(local.dtmfPayloadType()));
        attributes.add(RtpMap.of(local.dtmfPayloadType(), "telephone-event", 8000).toAttribute());
        attributes.add(Attribute.of("fmtp", local.dtmfPayloadType() + " 0-16"));
        attributes.add(Attribute.of("ptime", Integer.toString(local.ptimeMillis())));
        attributes.add(Attribute.flag(Direction.SENDRECV.attributeName()));
        return describe(local, sessionId, version, formats, attributes);
    }

    /** Reads the answer to our offer. */
    public static Negotiated fromAnswer(SessionDescription answer, LocalMedia local) {
        MediaDescription audio = answer.audio().orElseThrow(() -> new SdpParseException("answer has no audio stream"));
        if (audio.port() == 0) {
            throw new SdpParseException("remote rejected the audio stream");
        }
        return negotiate(answer, audio, local);
    }

    /** Builds our answer to a remote offer (inbound calls). */
    public static Answer answer(SessionDescription offer, LocalMedia local, String sessionId, String version) {
        MediaDescription audio = offer.audio().orElseThrow(() -> new SdpParseException("offer has no audio stream"));
        if (!audio.protocol().equals("RTP/AVP")) {
            throw new SdpParseException("unsupported media protocol: " + audio.protocol());
        }
        Negotiated n = negotiate(offer, audio, local);
        List<String> formats = new ArrayList<>();
        List<Attribute> attributes = new ArrayList<>();
        formats.add(Integer.toString(n.payloadType()));
        attributes.add(RtpMap.of(n.payloadType(), n.codec().encodingName(), n.codec().clockRate()).toAttribute());
        n.dtmfPayloadType().ifPresent(pt -> {
            formats.add(Integer.toString(pt));
            attributes.add(RtpMap.of(pt, "telephone-event", 8000).toAttribute());
            attributes.add(Attribute.of("fmtp", pt + " 0-16"));
        });
        attributes.add(Attribute.of("ptime", Integer.toString(local.ptimeMillis())));
        attributes.add(Attribute.flag(n.direction().attributeName()));
        return new Answer(describe(local, sessionId, version, formats, attributes), n);
    }

    private static Negotiated negotiate(SessionDescription sdp, MediaDescription audio, LocalMedia local) {
        Connection c = sdp.connectionFor(audio);
        AudioCodec chosen = null;
        int chosenPt = -1;
        OptionalInt dtmf = OptionalInt.empty();
        for (int pt : audio.payloadTypes()) {
            Optional<RtpMap> map = audio.rtpMap(pt);
            if (map.isEmpty()) {
                continue;
            }
            if (map.get().encoding().equalsIgnoreCase("telephone-event")) {
                if (dtmf.isEmpty() && map.get().clockRate() == 8000) {
                    dtmf = OptionalInt.of(pt);
                }
                continue;
            }
            Optional<AudioCodec> codec = AudioCodec.fromEncoding(map.get().encoding(), map.get().clockRate());
            if (chosen == null && codec.isPresent() && local.codecs().contains(codec.get())) {
                chosen = codec.get();
                chosenPt = pt;
            }
        }
        if (chosen == null) {
            throw new SdpParseException("no common audio codec in " + audio.formats());
        }
        return new Negotiated(new InetSocketAddress(c.address(), audio.port()), chosen, chosenPt, dtmf,
                audio.direction().answerTo());
    }

    private static SessionDescription describe(LocalMedia local, String sessionId, String version, List<String> formats,
                                               List<Attribute> attributes) {
        MediaDescription audio = new MediaDescription("audio", local.rtpPort(), "RTP/AVP", formats, Optional.empty(),
                attributes);
        return new SessionDescription(Origin.ip4("softphone", sessionId, version, local.address()), "softphone",
                Optional.empty(), Optional.of(Connection.of(local.address())), 0, 0, List.of(), List.of(audio));
    }
}
