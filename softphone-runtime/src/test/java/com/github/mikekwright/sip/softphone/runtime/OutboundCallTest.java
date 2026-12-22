package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.call.CallEnd;
import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.call.CallState;
import com.github.mikekwright.sip.softphone.core.call.EndReason;
import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.core.event.CallStateChanged;
import com.github.mikekwright.sip.softphone.runtime.config.ConfigLoader;
import com.github.mikekwright.sip.softphone.runtime.config.SoftphoneConfig;
import com.github.mikekwright.sip.softphone.testkit.PeerBehavior;
import com.github.mikekwright.sip.softphone.testkit.SipTestPeer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** WD-SIP-22: place and end an outbound call end to end against a local peer. */
class OutboundCallTest {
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

    static SoftphoneConfig config(SipTestPeer peer, Map<String, String> extra) {
        Map<String, String> m = new HashMap<>(Map.of(
                "profile", "dev",
                "sip.user", "alice",
                "sip.domain", "example.test",
                "sip.local.address", "127.0.0.1",
                "sip.local.port", "0",
                "sip.register", "false",
                "sip.outbound-proxy", peer.hostPort(),
                "diagnostics.sip-trace", "false"));
        m.putAll(extra);
        return ConfigLoader.resolve(Map.of(), Map.of(), m);
    }

    @Test
    void callRingsConnectsAndHangsUp() throws Exception {
        peer.behave(PeerBehavior.answer().ringingFor(Duration.ofMillis(200)));
        phone = SoftphoneRuntime.start(config(peer, Map.of()));
        CallSession call = phone.startCall(CallRequest.to("1001"));

        call.connected().get(5, TimeUnit.SECONDS);
        assertThat(call.state()).isEqualTo(CallState.CONNECTED);
        SipTestPeer.PeerCall remote = peer.awaitCall(1, Duration.ofSeconds(2));
        peer.await(remote.answered(), Duration.ofSeconds(2));

        CallEnd end = call.hangup().get(5, TimeUnit.SECONDS);
        assertThat(end.reason()).isEqualTo(EndReason.LOCAL_HANGUP);
        assertThat(peer.await(remote.ended(), Duration.ofSeconds(2))).isEqualTo("BYE");

        List<CallState> states = call.history(0).stream().filter(CallStateChanged.class::isInstance)
                .map(e -> ((CallStateChanged) e).to()).toList();
        assertThat(states).containsExactly(CallState.DIALING, CallState.RINGING, CallState.CONNECTED,
                CallState.ENDING, CallState.ENDED);
        assertThat(call.history(0)).extracting(CallEvent::type).contains("media_started");
        assertThat(peer.messageLog()).containsSubsequence("RECV INVITE", "SEND 180", "SEND 200", "RECV ACK",
                "RECV BYE", "SEND 200");
        assertThat(phone.activeCalls()).isEmpty();
        assertThat(phone.findCall(call.id())).isPresent();
    }

    @Test
    void remoteHangup() throws Exception {
        peer.behave(PeerBehavior.answer().hangingUpAfter(Duration.ofMillis(300)));
        phone = SoftphoneRuntime.start(config(peer, Map.of()));
        CallSession call = phone.startCall(CallRequest.to("1001"));
        CallEnd end = call.ended().get(5, TimeUnit.SECONDS);
        assertThat(end.reason()).isEqualTo(EndReason.REMOTE_HANGUP);
    }

    @Test
    void cancelBeforeAnswer() throws Exception {
        peer.behave(PeerBehavior.neverAnswer());
        phone = SoftphoneRuntime.start(config(peer, Map.of()));
        CallSession call = phone.startCall(CallRequest.to("1001"));
        waitFor(() -> call.state() == CallState.RINGING);
        CallEnd end = call.hangup().get(5, TimeUnit.SECONDS);
        assertThat(end.reason()).isEqualTo(EndReason.CANCELLED);
        assertThat(peer.messageLog()).containsSubsequence("RECV INVITE", "SEND 180", "RECV CANCEL", "SEND 200",
                "SEND 487");
    }

    @Test
    void busyIsReported() throws Exception {
        peer.behave(PeerBehavior.reject(486));
        phone = SoftphoneRuntime.start(config(peer, Map.of()));
        CallEnd end = phone.startCall(CallRequest.to("1001")).ended().get(5, TimeUnit.SECONDS);
        assertThat(end.reason()).isEqualTo(EndReason.BUSY);
        assertThat(end.sipStatus()).hasValue(486);
    }

    @Test
    void ringTimeoutCancels() throws Exception {
        peer.behave(PeerBehavior.neverAnswer());
        phone = SoftphoneRuntime.start(config(peer, Map.of()));
        CallSession call = phone.startCall(new CallRequest("1001", Duration.ofMillis(500)));
        CallEnd end = call.ended().get(5, TimeUnit.SECONDS);
        assertThat(end.reason()).isEqualTo(EndReason.NO_ANSWER);
        assertThat(peer.messageLog()).contains("RECV CANCEL");
    }

    static void waitFor(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not met in 5 s");
            }
            Thread.sleep(10);
        }
    }
}
