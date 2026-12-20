package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.call.CallState;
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

/** WD-SIP-34 (spec 015): the diagnostics snapshot reflects calls, media counters and endings. */
class DiagnosticsTest {
    private SipTestPeer peer;
    private SoftphoneRuntime phone;

    @BeforeEach
    void setUp() {
        peer = SipTestPeer.start();
    }

    @AfterEach
    void tearDown() {
        if (phone != null) {
            phone.close();
        }
        peer.close();
    }

    @Test
    void snapshotShowsLiveCallMediaAndThenTheEndedCall() throws Exception {
        peer.behave(PeerBehavior.answer());
        phone = SoftphoneRuntime.start(OutboundCallTest.config(peer, Map.of()));
        RuntimeDiagnostics idle = phone.diagnostics();
        assertThat(idle.profile()).isEqualTo("dev");
        assertThat(idle.account()).isEqualTo("sip:alice@example.test");
        assertThat(idle.sipPort()).isEqualTo(phone.sipPort());
        assertThat(idle.activeCalls()).isEmpty();

        CallSession call = phone.startCall(CallRequest.to("echo"));
        call.connected().get(5, TimeUnit.SECONDS);
        SipTestPeer.PeerCall remote = peer.awaitCall(1, Duration.ofSeconds(2));
        peer.await(remote.answered(), Duration.ofSeconds(2));
        call.sendDtmf("42").get(5, TimeUnit.SECONDS);
        OutboundCallTest.waitFor(() -> phone.diagnostics().activeCalls().getFirst().media().packetsReceived() > 25);

        CallDiagnostics live = phone.diagnostics().activeCalls().getFirst();
        assertThat(live.callId()).isEqualTo(call.id());
        assertThat(live.state()).isEqualTo(CallState.CONNECTED);
        assertThat(live.connectedAt()).isPresent();
        assertThat(live.end()).isEmpty();
        assertThat(live.lastSequence()).isPositive();
        assertThat(live.droppedEvents()).isZero();
        assertThat(live.media().packetsSent()).isGreaterThan(25);
        assertThat(live.media().dtmfSent()).isEqualTo(2);
        assertThat(live.media().packetsLost()).isZero();

        call.hangup().get(5, TimeUnit.SECONDS);
        RuntimeDiagnostics after = phone.diagnostics();
        assertThat(after.activeCalls()).isEmpty();
        assertThat(after.recentlyEnded()).singleElement().satisfies(d -> {
            assertThat(d.state()).isEqualTo(CallState.ENDED);
            assertThat(d.end()).hasValueSatisfying(e -> assertThat(e.reason()).isEqualTo(EndReason.LOCAL_HANGUP));
        });
        assertThat(after.toString()).doesNotContain("password");
    }
}
