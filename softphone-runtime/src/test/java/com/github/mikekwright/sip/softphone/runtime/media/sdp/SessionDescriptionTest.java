package com.github.mikekwright.sip.softphone.runtime.media.sdp;

import com.github.mikekwright.sip.softphone.runtime.media.AudioCodec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** WD-SIP-21: the SDP model writes every mandatory line and round-trips an audio offer. */
class SessionDescriptionTest {
    private static final MediaOffer.LocalMedia LOCAL = new MediaOffer.LocalMedia("192.0.2.10", 16384,
            List.of(AudioCodec.PCMU, AudioCodec.PCMA), 101, 20);

    @Test
    void offerHasEveryRequiredLineInOrder() {
        String sdp = MediaOffer.offer(LOCAL, "3913420000", "1").encode();
        assertThat(sdp).isEqualTo("""
                v=0\r
                o=softphone 3913420000 1 IN IP4 192.0.2.10\r
                s=softphone\r
                c=IN IP4 192.0.2.10\r
                t=0 0\r
                m=audio 16384 RTP/AVP 0 8 101\r
                a=rtpmap:0 PCMU/8000\r
                a=rtpmap:8 PCMA/8000\r
                a=rtpmap:101 telephone-event/8000\r
                a=fmtp:101 0-16\r
                a=ptime:20\r
                a=sendrecv\r
                """);
    }

    @Test
    void roundTrip() {
        SessionDescription offer = MediaOffer.offer(LOCAL, "3913420000", "1");
        SessionDescription parsed = SessionDescription.parse(offer.encode());
        assertThat(parsed).isEqualTo(offer);
        MediaDescription audio = parsed.audio().orElseThrow();
        assertThat(audio.payloadTypes()).containsExactly(0, 8, 101);
        assertThat(audio.rtpMap(101)).hasValueSatisfying(m -> assertThat(m.encoding()).isEqualTo("telephone-event"));
        assertThat(audio.direction()).isEqualTo(Direction.SENDRECV);
        assertThat(parsed.connectionFor(audio).address()).isEqualTo("192.0.2.10");
    }

    @Test
    void sessionIdsLargerThan32BitsAreKept() {
        String text = "v=0\no=- 3913420000123 3913420000124 IN IP4 10.0.0.1\ns=-\nt=0 0\n"
                + "m=audio 4000 RTP/AVP 0\nc=IN IP4 10.0.0.2\n";
        SessionDescription d = SessionDescription.parse(text);
        assertThat(d.origin().sessionVersion()).isEqualTo("3913420000124");
        assertThat(d.connectionFor(d.audio().orElseThrow()).address()).isEqualTo("10.0.0.2");
    }

    @Test
    void negotiatesTheFirstCommonCodecAndDtmf() {
        String answer = "v=0\r\no=pbx 1 1 IN IP4 203.0.113.5\r\ns=-\r\nc=IN IP4 203.0.113.5\r\nt=0 0\r\n"
                + "m=audio 30000 RTP/AVP 8 96\r\na=rtpmap:8 PCMA/8000\r\na=rtpmap:96 telephone-event/8000\r\n"
                + "a=sendrecv\r\n";
        MediaOffer.Negotiated n = MediaOffer.fromAnswer(SessionDescription.parse(answer), LOCAL);
        assertThat(n.codec()).isEqualTo(AudioCodec.PCMA);
        assertThat(n.payloadType()).isEqualTo(8);
        assertThat(n.dtmfPayloadType()).hasValue(96);
        assertThat(n.remote().getPort()).isEqualTo(30000);
        assertThat(n.remote().getHostString()).isEqualTo("203.0.113.5");
    }

    @Test
    void answersAnInboundOffer() {
        String offer = "v=0\r\no=caller 5 5 IN IP4 198.51.100.7\r\ns=call\r\nc=IN IP4 198.51.100.7\r\nt=0 0\r\n"
                + "m=audio 7078 RTP/AVP 9 0 101\r\na=rtpmap:9 G722/8000\r\na=rtpmap:101 telephone-event/8000\r\n"
                + "a=sendonly\r\n";
        MediaOffer.Answer a = MediaOffer.answer(SessionDescription.parse(offer), LOCAL, "7", "1");
        assertThat(a.media().codec()).isEqualTo(AudioCodec.PCMU);
        assertThat(a.media().direction()).isEqualTo(Direction.RECVONLY);
        MediaDescription m = a.sdp().audio().orElseThrow();
        assertThat(m.formats()).containsExactly("0", "101");
        assertThat(m.direction()).isEqualTo(Direction.RECVONLY);
    }

    @Test
    void rejectsUnusableDescriptions() {
        assertThatThrownBy(() -> SessionDescription.parse("o=x 1 1 IN IP4 1.1.1.1\n")).isInstanceOf(SdpParseException.class);
        assertThatThrownBy(() -> SessionDescription.parse("v=0\no=x 1 1 IN IP4 1.1.1.1\ns=-\n"))
                .hasMessageContaining("t=");
        assertThatThrownBy(() -> SessionDescription.parse("v=0\no=x 1 1 IN IP4 1.1.1.1\ns=-\nt=0 0\nm=audio 1 RTP/AVP 0\n"))
                .hasMessageContaining("c=");
        String g722Only = "v=0\no=x 1 1 IN IP4 1.1.1.1\ns=-\nc=IN IP4 1.1.1.1\nt=0 0\nm=audio 1 RTP/AVP 9\n";
        assertThatThrownBy(() -> MediaOffer.fromAnswer(SessionDescription.parse(g722Only), LOCAL))
                .hasMessageContaining("no common audio codec");
        String rejected = "v=0\no=x 1 1 IN IP4 1.1.1.1\ns=-\nc=IN IP4 1.1.1.1\nt=0 0\nm=audio 0 RTP/AVP 0\n";
        assertThatThrownBy(() -> MediaOffer.fromAnswer(SessionDescription.parse(rejected), LOCAL))
                .hasMessageContaining("rejected");
    }

    @Test
    void rtpMapWithChannelCount() {
        RtpMap m = RtpMap.parse("111 opus/48000/2");
        assertThat(m.parameters()).contains("2");
        assertThat(m.toAttribute().encode()).isEqualTo("a=rtpmap:111 opus/48000/2");
    }
}
