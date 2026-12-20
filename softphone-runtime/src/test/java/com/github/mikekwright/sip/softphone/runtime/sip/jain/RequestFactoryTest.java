package com.github.mikekwright.sip.softphone.runtime.sip.jain;

import org.junit.jupiter.api.Test;

import javax.sip.header.CSeqHeader;
import javax.sip.header.ContentTypeHeader;
import javax.sip.header.FromHeader;
import javax.sip.header.ToHeader;
import javax.sip.header.ViaHeader;
import javax.sip.message.Request;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** WD-SIP-20: the initial INVITE carries a From tag, no To tag, a fresh branch and the SDP offer. */
class RequestFactoryTest {
    private final JainFactories factories = new JainFactories();
    private final RequestFactory requests = new RequestFactory(factories.messageFactory(), factories.headerFactory(),
            factories.addressFactory());

    private Request invite(String destination) {
        return requests.createInvite(requests.targetUri(destination, "example.test"),
                new SipAddress("alice", "example.test", Optional.of("Alice")), SipAddress.of("alice", "192.0.2.1:5070"),
                "abc123@192.0.2.1", new RequestFactory.Via("192.0.2.1", 5070, "udp"), "v=0\r\n", "test-agent");
    }

    @Test
    void initialInviteHeaders() {
        Request r = invite("1001");
        assertThat(r.getMethod()).isEqualTo(Request.INVITE);
        assertThat(r.getRequestURI().toString()).isEqualTo("sip:1001@example.test");
        FromHeader from = (FromHeader) r.getHeader(FromHeader.NAME);
        assertThat(from.getTag()).isNotBlank();
        assertThat(from.getAddress().getDisplayName()).isEqualTo("Alice");
        assertThat(from.getAddress().getURI().toString()).isEqualTo("sip:alice@example.test");
        ToHeader to = (ToHeader) r.getHeader(ToHeader.NAME);
        assertThat(to.getTag()).isNull();
        assertThat(to.getAddress().getURI().toString()).isEqualTo("sip:1001@example.test");
        ViaHeader via = (ViaHeader) r.getHeader(ViaHeader.NAME);
        assertThat(via.getBranch()).startsWith(RequestFactory.BRANCH_MAGIC_COOKIE).hasSizeGreaterThan(15);
        assertThat(via.getPort()).isEqualTo(5070);
        assertThat(((CSeqHeader) r.getHeader(CSeqHeader.NAME)).getSeqNumber()).isEqualTo(1L);
        ContentTypeHeader type = (ContentTypeHeader) r.getHeader(ContentTypeHeader.NAME);
        assertThat(type.getContentType() + "/" + type.getContentSubType()).isEqualTo("application/sdp");
        assertThat(new String(r.getRawContent(), StandardCharsets.UTF_8)).isEqualTo("v=0\r\n");
        assertThat(r.getHeader("Contact").toString()).contains("sip:alice@192.0.2.1:5070");
    }

    @Test
    void tagsAndBranchesAreFreshEachTime() {
        Request a = invite("1001");
        Request b = invite("1001");
        assertThat(((FromHeader) a.getHeader(FromHeader.NAME)).getTag())
                .isNotEqualTo(((FromHeader) b.getHeader(FromHeader.NAME)).getTag());
        assertThat(((ViaHeader) a.getHeader(ViaHeader.NAME)).getBranch())
                .isNotEqualTo(((ViaHeader) b.getHeader(ViaHeader.NAME)).getBranch());
    }

    @Test
    void destinations() {
        assertThat(requests.targetUri("sip:bob@pbx.test:5080", "example.test").toString()).isEqualTo("sip:bob@pbx.test:5080");
        assertThat(requests.targetUri("bob@other.test", "example.test").toString()).isEqualTo("sip:bob@other.test");
        assertThatThrownBy(() -> requests.targetUri("sip:", "example.test")).isInstanceOf(SipStackException.class);
    }

    @Test
    void traceRedactsCredentials() {
        String msg = "INVITE sip:1@x SIP/2.0\r\nProxy-Authorization: Digest username=\"a\", response=\"abc\"\r\n"
                + "authorization: Digest response=\"def\"\r\nVia: SIP/2.0/UDP h\r\n";
        String redacted = Slf4jServerLogger.redact(msg);
        assertThat(redacted).doesNotContain("abc").doesNotContain("def").contains("Via: SIP/2.0/UDP h")
                .contains("Proxy-Authorization: <redacted>");
    }
}
