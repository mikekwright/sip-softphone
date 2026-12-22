package com.github.mikekwright.sip.softphone.testkit;

import com.github.mikekwright.sip.softphone.core.RegistrationStatus;
import com.github.mikekwright.sip.softphone.core.Softphone;
import com.github.mikekwright.sip.softphone.core.SoftphoneListener;
import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.event.Subscription;
import com.github.mikekwright.sip.softphone.runtime.SoftphoneRuntime;
import com.github.mikekwright.sip.softphone.runtime.config.ConfigLoader;
import com.github.mikekwright.sip.softphone.runtime.config.Profile;
import com.github.mikekwright.sip.softphone.runtime.config.SoftphoneConfig;
import com.github.mikekwright.sip.softphone.runtime.speech.ToneSynthesizer;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code loopback} profile (spec 016): a real softphone runtime whose calls all go to an
 * in-process {@link SipTestPeer} that answers and echoes. The peer greets each call, and fake
 * speech turns echoed text back into the same transcript. Nothing leaves the machine.
 */
public final class LoopbackSoftphone implements Softphone {
    public static final String GREETING = "Hello, this is the loopback test line. Anything you say will be repeated.";

    private final SipTestPeer peer;
    private final SoftphoneRuntime runtime;

    private LoopbackSoftphone(SipTestPeer peer, SoftphoneRuntime runtime) {
        this.peer = peer;
        this.runtime = runtime;
    }

    public static LoopbackSoftphone start(SoftphoneConfig config) {
        if (config.profile() != Profile.LOOPBACK) {
            throw new IllegalArgumentException("LoopbackSoftphone needs the loopback profile");
        }
        SipTestPeer peer = SipTestPeer.start(config.sip().localAddress());
        peer.behave(PeerBehavior.answer().playing(ToneSynthesizer.render(GREETING)).echoAfterPlayback());
        SoftphoneConfig routed = withProxy(config, peer.hostPort());
        LoopbackSpeech speech = new LoopbackSpeech(List.of());
        SoftphoneRuntime.Builder b = SoftphoneRuntime.builder(routed);
        if (config.speech().stt() == SoftphoneConfig.SttProvider.FAKE) {
            b.transcriber(new GreetingFirst(speech).transcriber());
        }
        if (config.speech().tts() == SoftphoneConfig.TtsProvider.FAKE) {
            b.synthesizer(speech.synthesizer());
        }
        return new LoopbackSoftphone(peer, b.start());
    }

    /** Re-loads the configuration with the peer as outbound proxy. */
    private static SoftphoneConfig withProxy(SoftphoneConfig c, String proxy) {
        return new SoftphoneConfig(c.profile(), new SoftphoneConfig.Sip(c.sip().localAddress(), c.sip().localPort(),
                c.sip().transport(), c.sip().user(), c.sip().domain(), c.sip().displayName(), c.sip().authUser(),
                c.sip().password(), false, c.sip().registrar(), Optional.of(proxy), c.sip().registerExpires(),
                c.sip().userAgent()), c.media(), c.speech(), c.calls(), c.diagnostics());
    }

    /** Defaults for the loopback profile, for tests and demos. */
    public static SoftphoneConfig defaultConfig() {
        return ConfigLoader.resolve(java.util.Map.of(), java.util.Map.of(), java.util.Map.of("profile", "loopback"));
    }

    public SipTestPeer peer() {
        return peer;
    }

    public SoftphoneRuntime runtime() {
        return runtime;
    }

    @Override
    public CallSession startCall(CallRequest request) {
        return runtime.startCall(request);
    }

    @Override
    public Optional<CallSession> findCall(CallId id) {
        return runtime.findCall(id);
    }

    @Override
    public List<CallSession> activeCalls() {
        return runtime.activeCalls();
    }

    @Override
    public RegistrationStatus registration() {
        return runtime.registration();
    }

    @Override
    public CompletableFuture<RegistrationStatus> register() {
        return runtime.register();
    }

    @Override
    public Subscription subscribe(SoftphoneListener listener) {
        return runtime.subscribe(listener);
    }

    @Override
    public void close() {
        runtime.close();
        peer.close();
    }

    /** Each call starts with the greeting, so the transcriber's first answer per call is the greeting. */
    private static final class GreetingFirst {
        private final LoopbackSpeech speech;

        GreetingFirst(LoopbackSpeech speech) {
            this.speech = speech;
        }

        com.github.mikekwright.sip.softphone.runtime.speech.Transcriber transcriber() {
            com.github.mikekwright.sip.softphone.runtime.speech.Transcriber inner = speech.transcriber();
            return (callId, sink) -> {
                speech.expectFirst(GREETING);
                return inner.open(callId, sink);
            };
        }
    }
}
