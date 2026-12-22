package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.RegistrationStatus;
import com.github.mikekwright.sip.softphone.core.Softphone;
import com.github.mikekwright.sip.softphone.core.SoftphoneException;
import com.github.mikekwright.sip.softphone.core.SoftphoneListener;
import com.github.mikekwright.sip.softphone.core.call.CallDirection;
import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.event.Subscription;
import com.github.mikekwright.sip.softphone.runtime.config.SoftphoneConfig;
import com.github.mikekwright.sip.softphone.runtime.media.MediaChannel;
import com.github.mikekwright.sip.softphone.runtime.media.RtpMediaChannel;
import com.github.mikekwright.sip.softphone.runtime.sip.SipAdapter;
import com.github.mikekwright.sip.softphone.runtime.sip.SipAdapterListener;
import com.github.mikekwright.sip.softphone.runtime.sip.SipCallListener;
import com.github.mikekwright.sip.softphone.runtime.sip.jain.JainSipAdapter;
import com.github.mikekwright.sip.softphone.runtime.speech.OpenAiSpeechClient;
import com.github.mikekwright.sip.softphone.runtime.speech.OpenAiSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.OpenAiTranscriber;
import com.github.mikekwright.sip.softphone.runtime.speech.SpeechSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.ToneSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.Transcriber;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.util.concurrent.DefaultThreadFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * The shared API on Netty and JAIN SIP (spec 003). Create with {@link #builder(SoftphoneConfig)};
 * replace the SIP adapter, media or speech backends for tests.
 */
public final class SoftphoneRuntime implements Softphone {
    private static final Logger log = LoggerFactory.getLogger(SoftphoneRuntime.class);
    private static final int HISTORY_CAPACITY = 2048;
    private static final int SUBSCRIBER_CAPACITY = 1024;
    private static final int ENDED_CALLS_KEPT = 50;

    private final SoftphoneConfig config;
    private final SipAdapter sip;
    private final Transcriber transcriber;
    private final SpeechSynthesizer synthesizer;
    private final EventLoopGroup loops;
    private final Function<EventLoopGroup, SessionExecutor> executorFactory;
    private final MediaFactory mediaFactory;
    private final ExecutorService delivery = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<CallId, RuntimeCallSession> active = new ConcurrentHashMap<>();
    private final Map<CallId, RuntimeCallSession> ended = new LinkedHashMap<>();
    private final List<SoftphoneListener> listeners = new CopyOnWriteArrayList<>();
    private volatile boolean closed;
    private final java.time.Instant startedAt = java.time.Instant.now();

    /** Opens the media channel of a call on its executor. */
    @FunctionalInterface
    public interface MediaFactory {
        MediaChannel open(SessionExecutor executor, SoftphoneConfig config);
    }

    private SoftphoneRuntime(Builder b) {
        this.config = b.config;
        this.loops = new MultiThreadIoEventLoopGroup(b.eventLoops, new DefaultThreadFactory("softphone-loop", true),
                NioIoHandler.newFactory());
        this.sip = b.sip != null ? b.sip : new JainSipAdapter(adapterSettings(b.config));
        this.transcriber = b.transcriber != null ? b.transcriber : defaultTranscriber(b.config);
        this.synthesizer = b.synthesizer != null ? b.synthesizer : defaultSynthesizer(b.config);
        this.executorFactory = b.executorFactory != null ? b.executorFactory
                : group -> new NettySessionExecutor(group.next());
        this.mediaFactory = b.mediaFactory != null ? b.mediaFactory : SoftphoneRuntime::openRtp;
    }

    public static Builder builder(SoftphoneConfig config) {
        return new Builder(config);
    }

    /** Builds and starts a runtime from configuration alone. */
    public static SoftphoneRuntime start(SoftphoneConfig config) {
        return builder(config).start();
    }

    public static final class Builder {
        private final SoftphoneConfig config;
        private SipAdapter sip;
        private Transcriber transcriber;
        private SpeechSynthesizer synthesizer;
        private MediaFactory mediaFactory;
        private Function<EventLoopGroup, SessionExecutor> executorFactory;
        private int eventLoops = Math.max(2, Runtime.getRuntime().availableProcessors());

        private Builder(SoftphoneConfig config) {
            this.config = Objects.requireNonNull(config, "config");
        }

        public Builder sipAdapter(SipAdapter value) {
            this.sip = value;
            return this;
        }

        public Builder transcriber(Transcriber value) {
            this.transcriber = value;
            return this;
        }

        public Builder synthesizer(SpeechSynthesizer value) {
            this.synthesizer = value;
            return this;
        }

        public Builder mediaFactory(MediaFactory value) {
            this.mediaFactory = value;
            return this;
        }

        /** Tests: run sessions on a custom executor, such as virtual time. */
        public Builder executorFactory(Function<EventLoopGroup, SessionExecutor> value) {
            this.executorFactory = value;
            return this;
        }

        public Builder eventLoops(int value) {
            this.eventLoops = value;
            return this;
        }

        public SoftphoneRuntime start() {
            SoftphoneRuntime runtime = new SoftphoneRuntime(this);
            runtime.startInternal();
            return runtime;
        }
    }

    private void startInternal() {
        sip.start(new AdapterEvents());
        log.info("softphone started: profile {}, account {}, SIP {}:{}", config.profile().key(), config.sip().aor(),
                sip.localAddress(), sip.localPort());
        if (config.sip().register()) {
            sip.register();
        }
    }

    public SoftphoneConfig config() {
        return config;
    }

    /** A snapshot of the softphone and its calls for troubleshooting (spec 015). Contains no secrets. */
    public RuntimeDiagnostics diagnostics() {
        List<CallDiagnostics> live = active.values().stream().map(RuntimeCallSession::diagnostics)
                .sorted(Comparator.comparing(CallDiagnostics::createdAt)).toList();
        List<CallDiagnostics> recent;
        synchronized (ended) {
            recent = ended.values().stream().map(RuntimeCallSession::diagnostics).toList();
        }
        java.time.Instant now = java.time.Instant.now();
        return new RuntimeDiagnostics(config.profile().key(), config.sip().aor(), sip.localAddress(), sip.localPort(),
                sip.registration(), startedAt, java.time.Duration.between(startedAt, now), live, recent);
    }

    /** The SIP port actually bound. */
    public int sipPort() {
        return sip.localPort();
    }

    @Override
    public CallSession startCall(CallRequest request) {
        requireOpen();
        CallId id = CallId.random();
        RuntimeCallSession session = newSession(id, CallDirection.OUTBOUND, request.destination());
        active.put(id, session);
        session.dial(request.destination(), request.ringTimeout());
        return session;
    }

    @Override
    public Optional<CallSession> findCall(CallId id) {
        RuntimeCallSession s = active.get(id);
        if (s != null) {
            return Optional.of(s);
        }
        synchronized (ended) {
            return Optional.ofNullable(ended.get(id));
        }
    }

    @Override
    public List<CallSession> activeCalls() {
        List<CallSession> out = new ArrayList<>(active.values());
        out.sort(Comparator.comparing(CallSession::createdAt));
        return out;
    }

    @Override
    public RegistrationStatus registration() {
        return sip.registration();
    }

    @Override
    public CompletableFuture<RegistrationStatus> register() {
        requireOpen();
        return sip.register();
    }

    @Override
    public Subscription subscribe(SoftphoneListener listener) {
        listeners.add(listener);
        return new Subscription() {
            @Override
            public void close() {
                listeners.remove(listener);
            }

            @Override
            public boolean isActive() {
                return listeners.contains(listener);
            }
        };
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        List<CompletableFuture<?>> pending = new ArrayList<>();
        for (RuntimeCallSession s : active.values()) {
            pending.add(s.hangup());
        }
        try {
            CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new)).get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("some calls did not end cleanly during shutdown");
        }
        sip.close();
        transcriber.close();
        synthesizer.close();
        loops.shutdownGracefully(0, 2, TimeUnit.SECONDS).syncUninterruptibly();
        delivery.shutdown();
        log.info("softphone stopped");
    }

    private RuntimeCallSession newSession(CallId id, CallDirection direction, String remote) {
        SessionExecutor executor = executorFactory.apply(loops);
        return new RuntimeCallSession(id, direction, remote, executor,
                new EventLog(HISTORY_CAPACITY, SUBSCRIBER_CAPACITY, delivery), new SessionContext());
    }

    private final class SessionContext implements RuntimeCallSession.Context {
        @Override
        public SipAdapter sip() {
            return sip;
        }

        @Override
        public MediaChannel openMedia(SessionExecutor executor) {
            return mediaFactory.open(executor, config);
        }

        @Override
        public Transcriber transcriber() {
            return transcriber;
        }

        @Override
        public SpeechSynthesizer synthesizer() {
            return synthesizer;
        }

        @Override
        public Duration maxCallDuration() {
            return config.calls().maxCallDuration();
        }

        @Override
        public void onTerminal(RuntimeCallSession session) {
            active.remove(session.id());
            synchronized (ended) {
                ended.put(session.id(), session);
                if (ended.size() > ENDED_CALLS_KEPT) {
                    CallId oldest = ended.keySet().iterator().next();
                    ended.remove(oldest);
                }
            }
        }
    }

    private final class AdapterEvents implements SipAdapterListener {
        @Override
        public Optional<SipCallListener> onIncomingCall(CallId id, String from, Optional<String> sdpOffer) {
            if (closed || sdpOffer.isEmpty()) {
                return Optional.empty();
            }
            RuntimeCallSession session = newSession(id, CallDirection.INBOUND, from);
            active.put(id, session);
            // Listeners hear about the call only once it is RINGING, so they never see it half set up.
            SipCallListener l = session.incoming(sdpOffer, config.calls().ringTimeout(), () -> {
                for (SoftphoneListener listener : listeners) {
                    delivery.execute(() -> listener.onIncomingCall(session));
                }
            });
            return Optional.of(l);
        }

        @Override
        public void onRegistration(RegistrationStatus status) {
            for (SoftphoneListener listener : listeners) {
                delivery.execute(() -> listener.onRegistration(status));
            }
        }
    }

    private void requireOpen() {
        if (closed) {
            throw new SoftphoneException("softphone is closed");
        }
    }

    private static MediaChannel openRtp(SessionExecutor executor, SoftphoneConfig config) {
        if (!(executor instanceof NettySessionExecutor netty)) {
            throw new IllegalStateException("RTP media needs a Netty session executor");
        }
        String advertised = config.media().publicAddress().orElse(config.sip().localAddress());
        return RtpMediaChannel.open(netty.eventLoop(), executor, config.sip().localAddress(), advertised,
                config.media().rtpPortMin(), config.media().rtpPortMax(), config.media().codecs());
    }

    public static JainSipAdapter.Settings adapterSettings(SoftphoneConfig c) {
        SoftphoneConfig.Sip s = c.sip();
        return new JainSipAdapter.Settings(s.localAddress(), s.localPort(), s.transport().jain(), s.user(), s.domain(),
                s.displayName(), s.effectiveAuthUser(), s.password(), s.register(), s.effectiveRegistrar(),
                s.outboundProxy(), s.registerExpires(), s.userAgent(), c.diagnostics().sipTrace());
    }

    static Transcriber defaultTranscriber(SoftphoneConfig c) {
        return switch (c.speech().stt()) {
            case NONE, FAKE -> Transcriber.none();
            case OPENAI -> new OpenAiTranscriber(new OpenAiSpeechClient(c.speech().sttUrl(), c.speech().sttApiKey()),
                    c.speech().sttModel(), c.speech().sttLanguage());
        };
    }

    static SpeechSynthesizer defaultSynthesizer(SoftphoneConfig c) {
        return switch (c.speech().tts()) {
            case TONE, FAKE -> new ToneSynthesizer();
            case OPENAI -> new OpenAiSynthesizer(new OpenAiSpeechClient(c.speech().ttsUrl(), c.speech().ttsApiKey()),
                    c.speech().ttsModel(), c.speech().ttsVoice());
        };
    }
}
