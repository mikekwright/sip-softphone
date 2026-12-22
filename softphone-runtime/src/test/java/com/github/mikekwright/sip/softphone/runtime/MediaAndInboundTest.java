package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.SoftphoneListener;
import com.github.mikekwright.sip.softphone.core.call.CallDirection;
import com.github.mikekwright.sip.softphone.core.call.CallEnd;
import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.call.CallState;
import com.github.mikekwright.sip.softphone.core.call.EndReason;
import com.github.mikekwright.sip.softphone.core.call.InjectionStatus;
import com.github.mikekwright.sip.softphone.core.call.TextInjectionRequest;
import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.core.event.DtmfReceived;
import com.github.mikekwright.sip.softphone.core.transcript.ListenOptions;
import com.github.mikekwright.sip.softphone.core.transcript.ListenOutcome;
import com.github.mikekwright.sip.softphone.core.transcript.ListenResult;
import com.github.mikekwright.sip.softphone.runtime.speech.ToneSynthesizer;
import com.github.mikekwright.sip.softphone.testkit.LoopbackSpeech;
import com.github.mikekwright.sip.softphone.testkit.PeerBehavior;
import com.github.mikekwright.sip.softphone.testkit.SipTestPeer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** WD-SIP-26 and WD-SIP-25: real RTP both ways, DTMF, and inbound calls. */
class MediaAndInboundTest {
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
    void injectedTextReachesThePeerAndEchoComesBackAsTranscript() throws Exception {
        LoopbackSpeech speech = new LoopbackSpeech();
        peer.behave(PeerBehavior.answer());
        phone = SoftphoneRuntime.builder(OutboundCallTest.config(peer, Map.of()))
                .transcriber(speech.transcriber()).synthesizer(speech.synthesizer()).start();
        CallSession call = phone.startCall(CallRequest.to("echo"));
        call.connected().get(5, TimeUnit.SECONDS);
        SipTestPeer.PeerCall remote = peer.awaitCall(1, Duration.ofSeconds(2));

        CompletableFuture<ListenResult> listen = call.listen(ListenOptions.defaults().withSilence(Duration.ofSeconds(1)));
        InjectionStatus played = call.sendText(TextInjectionRequest.of("testing one two three")).completion()
                .get(10, TimeUnit.SECONDS);
        assertThat(played).isEqualTo(InjectionStatus.COMPLETED);
        ListenResult heard = listen.get(10, TimeUnit.SECONDS);

        assertThat(remote.voicedFramesReceived()).isGreaterThan(40);
        assertThat(heard.outcome()).isEqualTo(ListenOutcome.SILENCE);
        assertThat(heard.transcript()).isEqualTo("testing one two three");
        assertThat(call.history(0)).extracting(CallEvent::type).contains("speech_started", "transcript_final");
        call.hangup().get(5, TimeUnit.SECONDS);
    }

    @Test
    void dtmfBothWays() throws Exception {
        peer.behave(PeerBehavior.answer().silent());
        phone = SoftphoneRuntime.start(OutboundCallTest.config(peer, Map.of()));
        CallSession call = phone.startCall(CallRequest.to("ivr"));
        call.connected().get(5, TimeUnit.SECONDS);
        SipTestPeer.PeerCall remote = peer.awaitCall(1, Duration.ofSeconds(2));
        peer.await(remote.answered(), Duration.ofSeconds(2));

        call.sendDtmf("19#").get(5, TimeUnit.SECONDS);
        OutboundCallTest.waitFor(() -> remote.dtmfReceived().equals("19#"));

        List<Character> digits = new CopyOnWriteArrayList<>();
        call.subscribe(e -> {
            if (e instanceof DtmfReceived d) {
                digits.add(d.digit());
            }
        });
        remote.sendDtmf("*5").get(5, TimeUnit.SECONDS);
        OutboundCallTest.waitFor(() -> digits.size() == 2);
        assertThat(digits).containsExactly('*', '5');
        call.hangup().get(5, TimeUnit.SECONDS);
    }

    @Test
    void inboundCallRingsAndIsAnswered() throws Exception {
        phone = SoftphoneRuntime.builder(OutboundCallTest.config(peer, Map.of()))
                .synthesizer(new ToneSynthesizer()).start();
        CompletableFuture<CallSession> incoming = new CompletableFuture<>();
        phone.subscribe(new SoftphoneListener() {
            @Override
            public void onIncomingCall(CallSession session) {
                incoming.complete(session);
            }
        });
        SipTestPeer.PeerCall remote = peer.call("sip:alice@127.0.0.1:" + phone.sipPort());
        CallSession call = incoming.get(5, TimeUnit.SECONDS);
        assertThat(call.direction()).isEqualTo(CallDirection.INBOUND);
        assertThat(call.state()).isEqualTo(CallState.RINGING);
        assertThat(call.remoteParty()).contains("peer@");

        call.answer().get(5, TimeUnit.SECONDS);
        peer.await(remote.answered(), Duration.ofSeconds(3));
        assertThat(call.state()).isEqualTo(CallState.CONNECTED);
        call.sendText(TextInjectionRequest.of("hello caller")).completion().get(10, TimeUnit.SECONDS);
        assertThat(remote.voicedFramesReceived()).isGreaterThan(10);

        remote.hangup();
        CallEnd end = call.ended().get(5, TimeUnit.SECONDS);
        assertThat(end.reason()).isEqualTo(EndReason.REMOTE_HANGUP);
    }

    @Test
    void inboundCallCanBeDeclinedAndCallerCanCancel() throws Exception {
        phone = SoftphoneRuntime.start(OutboundCallTest.config(peer, Map.of()));
        List<CallSession> incoming = new CopyOnWriteArrayList<>();
        phone.subscribe(new SoftphoneListener() {
            @Override
            public void onIncomingCall(CallSession session) {
                incoming.add(session);
            }
        });
        SipTestPeer.PeerCall first = peer.call("sip:alice@127.0.0.1:" + phone.sipPort());
        OutboundCallTest.waitFor(() -> incoming.size() == 1);
        assertThat(incoming.get(0).hangup().get(5, TimeUnit.SECONDS).reason()).isEqualTo(EndReason.LOCAL_HANGUP);
        assertThat(peer.await(first.ended(), Duration.ofSeconds(3))).isEqualTo("REJECTED");
        assertThat(peer.messageLog()).contains("RECV 603");

        SipTestPeer.PeerCall second = peer.call("sip:alice@127.0.0.1:" + phone.sipPort());
        OutboundCallTest.waitFor(() -> incoming.size() == 2);
        OutboundCallTest.waitFor(() -> peer.messageLog().contains("RECV 180"));
        second.hangup();
        assertThat(incoming.get(1).ended().get(5, TimeUnit.SECONDS).reason()).isEqualTo(EndReason.REMOTE_HANGUP);
    }
}
