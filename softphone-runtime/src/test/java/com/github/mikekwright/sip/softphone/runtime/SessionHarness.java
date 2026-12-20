package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.RegistrationStatus;
import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.runtime.config.ConfigLoader;
import com.github.mikekwright.sip.softphone.runtime.config.SoftphoneConfig;
import com.github.mikekwright.sip.softphone.runtime.media.AudioCodec;
import com.github.mikekwright.sip.softphone.runtime.media.MediaChannel;
import com.github.mikekwright.sip.softphone.runtime.media.Pcm;
import com.github.mikekwright.sip.softphone.runtime.media.sdp.MediaOffer;
import com.github.mikekwright.sip.softphone.runtime.media.sdp.SessionDescription;
import com.github.mikekwright.sip.softphone.runtime.sip.SipAdapter;
import com.github.mikekwright.sip.softphone.runtime.sip.SipAdapterListener;
import com.github.mikekwright.sip.softphone.runtime.sip.SipCallListener;
import com.github.mikekwright.sip.softphone.runtime.speech.SpeechSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.ToneSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.Transcriber;
import com.github.mikekwright.sip.softphone.testkit.VirtualTimeExecutor;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Drives one call session on virtual time with fake signalling and media, so listen, playback and
 * timer behaviour can be tested without sockets or sleeps.
 */
final class SessionHarness implements AutoCloseable {
    final VirtualTimeExecutor clock = new VirtualTimeExecutor();
    final FakeSip sip = new FakeSip();
    final FakeMedia media = new FakeMedia();
    final SoftphoneRuntime runtime;
    CallSession call;

    SessionHarness(Transcriber transcriber, SpeechSynthesizer synthesizer, Map<String, String> config) {
        java.util.HashMap<String, String> m = new java.util.HashMap<>(Map.of("profile", "dev", "sip.user", "alice",
                "sip.domain", "example.test", "sip.register", "false", "sip.local.address", "127.0.0.1"));
        m.putAll(config);
        SoftphoneConfig c = ConfigLoader.resolve(Map.of(), Map.of(), m);
        runtime = SoftphoneRuntime.builder(c).sipAdapter(sip).mediaFactory((e, cfg) -> media)
                .executorFactory(g -> clock).transcriber(transcriber).synthesizer(synthesizer).eventLoops(1).start();
    }

    SessionHarness(Transcriber transcriber) {
        this(transcriber, new ToneSynthesizer(), Map.of());
    }

    /** Places a call and answers it from the fake remote side. */
    CallSession connectedCall() {
        call = runtime.startCall(CallRequest.to("1001"));
        clock.runPending();
        SessionDescription offer = SessionDescription.parse(sip.lastOffer);
        MediaOffer.LocalMedia remote = new MediaOffer.LocalMedia("127.0.0.1", 50000, List.of(AudioCodec.PCMU), 101, 20);
        String answer = MediaOffer.answer(offer, remote, "9", "1").sdp().encode();
        sip.listener.onAnswered(answer);
        clock.runPending();
        return call;
    }

    static short[] speech() {
        return Pcm.tone(440, 20, 0.3);
    }

    static short[] silence() {
        return new short[Pcm.FRAME_SAMPLES];
    }

    /** Feeds 20 ms frames for {@code d}, advancing virtual time per frame. */
    void feed(short[] frame, Duration d) {
        long frames = d.toMillis() / Pcm.FRAME_MILLIS;
        for (long i = 0; i < frames; i++) {
            media.listener.onAudio(frame);
            clock.advance(Duration.ofMillis(Pcm.FRAME_MILLIS));
        }
    }

    List<String> eventTypes() {
        return call.history(0).stream().map(CallEvent::type).toList();
    }

    @Override
    public void close() {
        clock.runPending();
        runtime.close();
    }

    static final class FakeSip implements SipAdapter {
        SipAdapterListener adapterListener;
        SipCallListener listener;
        String lastOffer;
        final List<String> commands = new ArrayList<>();

        @Override
        public void start(SipAdapterListener l) {
            adapterListener = l;
        }

        @Override
        public String localAddress() {
            return "127.0.0.1";
        }

        @Override
        public int localPort() {
            return 5060;
        }

        @Override
        public void invite(CallId id, String destination, String sdpOffer, SipCallListener l) {
            commands.add("invite " + destination);
            lastOffer = sdpOffer;
            listener = l;
        }

        @Override
        public void answer(CallId id, String sdpAnswer) {
            commands.add("answer");
        }

        @Override
        public void hangup(CallId id) {
            commands.add("hangup");
            if (listener != null) {
                listener.onTerminated();
            }
        }

        @Override
        public CompletableFuture<RegistrationStatus> register() {
            return CompletableFuture.completedFuture(RegistrationStatus.disabled());
        }

        @Override
        public RegistrationStatus registration() {
            return RegistrationStatus.disabled();
        }

        @Override
        public void close() {
        }
    }

    static final class FakeMedia implements MediaChannel {
        MediaListener listener;
        FrameSource source;
        boolean closed;
        final List<String> dtmf = new ArrayList<>();

        @Override
        public MediaOffer.LocalMedia local() {
            return new MediaOffer.LocalMedia("127.0.0.1", 40000, List.of(AudioCodec.PCMU, AudioCodec.PCMA), 101, 20);
        }

        @Override
        public void start(MediaOffer.Negotiated negotiated, MediaListener l) {
            listener = l;
        }

        @Override
        public void setSource(FrameSource s) {
            source = s;
        }

        /** Pulls one outbound frame as the RTP ticker would. */
        Optional<short[]> pull() {
            return Optional.ofNullable(source == null ? null : source.nextFrame());
        }

        @Override
        public CompletableFuture<Void> sendDtmf(String digits) {
            dtmf.add(digits);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
