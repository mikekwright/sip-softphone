package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.RegistrationStatus;
import com.github.mikekwright.sip.softphone.core.call.CallEnd;
import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.call.EndReason;
import com.github.mikekwright.sip.softphone.testkit.PeerBehavior;
import com.github.mikekwright.sip.softphone.testkit.SipTestPeer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** WD-SIP-23: REGISTER and INVITE through a registrar that challenges with digest. */
class RegistrationAndAuthTest {
    private SipTestPeer peer;
    private SoftphoneRuntime phone;

    @BeforeEach
    void setUp() {
        peer = SipTestPeer.start().requireDigest("example.test", "alice", "s3cret");
    }

    @AfterEach
    void tearDown() {
        if (phone != null) {
            phone.close();
        }
        peer.close();
    }

    private SoftphoneRuntime start(String password) {
        return SoftphoneRuntime.start(OutboundCallTest.config(peer, Map.of(
                "sip.register", "true",
                "sip.registrar", peer.hostPort(),
                "sip.password", password)));
    }

    @Test
    void registersAnswersTheChallengeAndUnregistersOnClose() throws Exception {
        phone = start("s3cret");
        RegistrationStatus status = phone.register().get(5, TimeUnit.SECONDS);
        assertThat(status.state()).isEqualTo(RegistrationStatus.State.REGISTERED);
        assertThat(status.expiresAt()).isPresent();
        assertThat(peer.bindings()).containsKey("sip:alice@example.test");
        assertThat(peer.messageLog()).containsSubsequence("RECV REGISTER", "SEND 401", "RECV REGISTER", "AUTH OK",
                "SEND 200");

        phone.close();
        phone = null;
        assertThat(peer.bindings()).doesNotContainKey("sip:alice@example.test");
    }

    @Test
    void wrongPasswordFailsRegistration() throws Exception {
        phone = start("wrong");
        RegistrationStatus status = phone.register().get(5, TimeUnit.SECONDS);
        assertThat(status.state()).isEqualTo(RegistrationStatus.State.FAILED);
        assertThat(status.detail()).hasValueSatisfying(d -> assertThat(d).contains("401"));
        assertThat(peer.bindings()).isEmpty();
    }

    @Test
    void authenticatedCall() throws Exception {
        peer.behave(PeerBehavior.answer());
        phone = start("s3cret");
        CallSession call = phone.startCall(CallRequest.to("1001"));
        call.connected().get(5, TimeUnit.SECONDS);
        assertThat(peer.messageLog()).containsSubsequence("RECV INVITE", "SEND 407", "RECV INVITE", "AUTH OK",
                "SEND 180", "SEND 200");
        CallEnd end = call.hangup().get(5, TimeUnit.SECONDS);
        assertThat(end.reason()).isEqualTo(EndReason.LOCAL_HANGUP);
        peer.await(peer.awaitCall(1, Duration.ofSeconds(1)).ended(), Duration.ofSeconds(2));
    }

    @Test
    void callWithWrongPasswordEndsAsAuthFailed() throws Exception {
        phone = start("wrong");
        CallEnd end = phone.startCall(CallRequest.to("1001")).ended().get(10, TimeUnit.SECONDS);
        assertThat(end.reason()).isEqualTo(EndReason.AUTH_FAILED);
        assertThat(end.sipStatus()).hasValue(407);
    }
}
