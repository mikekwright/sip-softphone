package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.call.CallDirection;
import com.github.mikekwright.sip.softphone.core.call.CallEnd;
import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.CallNotActiveException;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.call.CallState;
import com.github.mikekwright.sip.softphone.core.call.CallStateMachine;
import com.github.mikekwright.sip.softphone.core.call.CallTransition;
import com.github.mikekwright.sip.softphone.core.call.CallTrigger;
import com.github.mikekwright.sip.softphone.core.call.EndReason;
import com.github.mikekwright.sip.softphone.core.call.InjectionId;
import com.github.mikekwright.sip.softphone.core.call.InjectionMode;
import com.github.mikekwright.sip.softphone.core.call.InjectionStatus;
import com.github.mikekwright.sip.softphone.core.call.TextInjection;
import com.github.mikekwright.sip.softphone.core.call.TextInjectionRequest;
import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.core.event.CallEventListener;
import com.github.mikekwright.sip.softphone.core.event.CallStateChanged;
import com.github.mikekwright.sip.softphone.core.event.DtmfReceived;
import com.github.mikekwright.sip.softphone.core.event.ListenCompleted;
import com.github.mikekwright.sip.softphone.core.event.MediaStarted;
import com.github.mikekwright.sip.softphone.core.event.SpeechActivity;
import com.github.mikekwright.sip.softphone.core.event.Subscription;
import com.github.mikekwright.sip.softphone.core.event.TextInjectionEvent;
import com.github.mikekwright.sip.softphone.core.transcript.ListenOptions;
import com.github.mikekwright.sip.softphone.core.transcript.ListenOutcome;
import com.github.mikekwright.sip.softphone.core.transcript.ListenResult;
import com.github.mikekwright.sip.softphone.core.transcript.TranscriptEvent;
import com.github.mikekwright.sip.softphone.core.transcript.TranscriptSegment;
import com.github.mikekwright.sip.softphone.runtime.media.MediaChannel;
import com.github.mikekwright.sip.softphone.runtime.media.Pcm;
import com.github.mikekwright.sip.softphone.runtime.media.VoiceActivityDetector;
import com.github.mikekwright.sip.softphone.runtime.media.sdp.MediaOffer;
import com.github.mikekwright.sip.softphone.runtime.media.sdp.SessionDescription;
import com.github.mikekwright.sip.softphone.runtime.sip.SipAdapter;
import com.github.mikekwright.sip.softphone.runtime.sip.SipCallListener;
import com.github.mikekwright.sip.softphone.runtime.speech.SpeechSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.Transcriber;
import com.github.mikekwright.sip.softphone.runtime.speech.TranscriptionStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * One call, confined to its {@link SessionExecutor} (spec 003). Drives the call state machine
 * from signalling (spec 011), owns media, voice activity, transcription (spec 006), playback of
 * injected text (spec 007) and listen-until-silence (spec 010).
 */
final class RuntimeCallSession implements CallSession {
    private static final Logger log = LoggerFactory.getLogger(RuntimeCallSession.class);
    /** How long a local teardown may take before the call is declared ended anyway. */
    static final Duration TEARDOWN_TIMEOUT = Duration.ofSeconds(10);
    /** How long a finished listen waits for transcripts of speech it already heard. */
    static final Duration TRANSCRIPT_GRACE = Duration.ofSeconds(5);

    /** What the session needs from its owner. */
    interface Context {
        SipAdapter sip();

        MediaChannel openMedia(SessionExecutor executor);

        Transcriber transcriber();

        SpeechSynthesizer synthesizer();

        Duration maxCallDuration();

        void onTerminal(RuntimeCallSession session);
    }

    private final CallId id;
    private final CallDirection direction;
    private final String remoteParty;
    private final Instant createdAt;
    private final SessionExecutor executor;
    private final Context context;
    private final EventLog events;
    private final CallStateMachine machine;
    private final CompletableFuture<CallEnd> ended = new CompletableFuture<>();
    private final CompletableFuture<Void> connected = new CompletableFuture<>();
    private volatile CallState state = CallState.CREATED;
    private volatile CallEnd end;

    // Confined to the executor.
    private volatile MediaChannel media;
    private volatile java.time.Instant connectedAt;
    private Optional<String> remoteOffer = Optional.empty();
    private SessionExecutor.Timer ringTimer;
    private SessionExecutor.Timer durationTimer;
    private SessionExecutor.Timer teardownTimer;
    private final VoiceActivityDetector vad = VoiceActivityDetector.defaults();
    private TranscriptionStream transcription;
    private int segmentId = 1;
    private ListenOperation listen;
    private final ArrayDeque<Injection> playbackQueue = new ArrayDeque<>();
    private Injection playing;
    private short[][] playingFrames;
    private int playingIndex;
    private final AtomicInteger injectionCounter = new AtomicInteger();
    private long mediaStartNanos;

    RuntimeCallSession(CallId id, CallDirection direction, String remoteParty, SessionExecutor executor,
                       EventLog events, Context context) {
        this.id = id;
        this.direction = direction;
        this.remoteParty = remoteParty;
        this.executor = executor;
        this.events = events;
        this.context = context;
        this.createdAt = executor.now();
        this.machine = new CallStateMachine(direction);
    }

    // ------------------------------------------------------------------ lifecycle entry points

    /** Outbound: open media, send the INVITE, start the ring timer. */
    void dial(String destination, Duration ringTimeout) {
        onLoop(() -> {
            try {
                media = context.openMedia(executor);
            } catch (RuntimeException e) {
                log.warn("cannot open media", e);
                fire(CallTrigger.FAILURE, CallEnd.of(EndReason.INTERNAL_ERROR, "cannot open media: " + e.getMessage()));
                return;
            }
            SessionDescription offer = MediaOffer.offer(media.local(), sessionIdForSdp(), "1");
            fire(CallTrigger.DIAL, null);
            ringTimer = executor.schedule(() -> timeout("ring timeout"), ringTimeout);
            try {
                context.sip().invite(id, destination, offer.encode(), new Signalling());
            } catch (RuntimeException e) {
                log.warn("cannot send INVITE", e);
                fire(CallTrigger.FAILURE, CallEnd.of(EndReason.INTERNAL_ERROR, e.getMessage()));
            }
        });
    }

    /** Inbound: the INVITE arrived; start alerting. */
    SipCallListener incoming(Optional<String> sdpOffer, Duration ringTimeout, Runnable whenRinging) {
        onLoop(() -> {
            remoteOffer = sdpOffer;
            fire(CallTrigger.INCOMING, null);
            ringTimer = executor.schedule(() -> timeout("not answered"), ringTimeout);
            whenRinging.run();
        });
        return new Signalling();
    }

    // ------------------------------------------------------------------ CallSession

    @Override
    public CallId id() {
        return id;
    }

    @Override
    public CallDirection direction() {
        return direction;
    }

    @Override
    public String remoteParty() {
        return remoteParty;
    }

    @Override
    public Instant createdAt() {
        return createdAt;
    }

    @Override
    public CallState state() {
        return state;
    }

    @Override
    public Optional<CallEnd> end() {
        return Optional.ofNullable(end);
    }

    @Override
    public CompletableFuture<CallEnd> ended() {
        return ended.copy();
    }

    @Override
    public CompletableFuture<Void> connected() {
        return connected.copy();
    }

    @Override
    public CompletableFuture<Void> answer() {
        CompletableFuture<Void> result = new CompletableFuture<>();
        onLoop(() -> {
            if (direction != CallDirection.INBOUND || state != CallState.RINGING) {
                result.completeExceptionally(new CallNotActiveException(id, state, "answer"));
                return;
            }
            try {
                media = context.openMedia(executor);
                SessionDescription offer = SessionDescription.parse(remoteOffer.orElseThrow());
                MediaOffer.Answer answer = MediaOffer.answer(offer, media.local(), sessionIdForSdp(), "1");
                context.sip().answer(id, answer.sdp().encode());
                fire(CallTrigger.ANSWERED, null);
                startMedia(answer.media());
                result.complete(null);
            } catch (RuntimeException e) {
                log.warn("cannot answer: {}", e.getMessage());
                result.completeExceptionally(e);
                localEnd(CallEnd.of(EndReason.INTERNAL_ERROR, "cannot answer: " + e.getMessage()));
            }
        });
        return result;
    }

    @Override
    public CompletableFuture<CallEnd> hangup() {
        onLoop(() -> localEnd(null));
        return ended();
    }

    @Override
    public CompletableFuture<ListenResult> listen(ListenOptions options) {
        Objects.requireNonNull(options, "options");
        CompletableFuture<ListenResult> result = new CompletableFuture<>();
        onLoop(() -> {
            if (state != CallState.CONNECTED) {
                result.completeExceptionally(new CallNotActiveException(id, state, "listen"));
                return;
            }
            if (listen != null) {
                listen.finish(ListenOutcome.SUPERSEDED);
            }
            listen = new ListenOperation(options, result);
        });
        // Cancelling the caller's future cancels the listen, never the call.
        result.whenComplete((r, e) -> {
            if (result.isCancelled()) {
                onLoop(() -> {
                    if (listen != null && listen.result == result) {
                        listen.finish(ListenOutcome.CANCELLED);
                    }
                });
            }
        });
        return result;
    }

    @Override
    public TextInjection sendText(TextInjectionRequest request) {
        Objects.requireNonNull(request, "request");
        Injection injection = new Injection(new InjectionId("text-" + injectionCounter.incrementAndGet()), request);
        onLoop(() -> enqueue(injection));
        return injection;
    }

    @Override
    public CompletableFuture<Void> sendDtmf(String digits) {
        CompletableFuture<Void> result = new CompletableFuture<>();
        onLoop(() -> {
            if (state != CallState.CONNECTED || media == null) {
                result.completeExceptionally(new CallNotActiveException(id, state, "send DTMF"));
                return;
            }
            media.sendDtmf(digits).whenComplete((v, e) -> {
                if (e != null) {
                    result.completeExceptionally(e);
                } else {
                    result.complete(null);
                }
            });
        });
        return result;
    }

    @Override
    public Subscription subscribe(CallEventListener listener) {
        return events.subscribe(listener);
    }

    @Override
    public List<CallEvent> history(long afterSequence) {
        return events.after(afterSequence);
    }

    @Override
    public long lastSequence() {
        return events.lastSequence();
    }

    /** A thread-safe snapshot for troubleshooting (spec 015). */
    CallDiagnostics diagnostics() {
        MediaChannel m = media;
        CallDiagnostics.Media stats = CallDiagnostics.Media.NONE;
        if (m != null) {
            var s = m.stats();
            stats = new CallDiagnostics.Media(s.packetsSent(), s.packetsReceived(), s.packetsLost(),
                    s.packetsDiscarded(), s.dtmfSent(), s.dtmfReceived());
        }
        return new CallDiagnostics(id, direction, remoteParty, state, createdAt, Optional.ofNullable(connectedAt),
                Optional.ofNullable(end), events.lastSequence(), events.subscriberCount(), events.droppedEvents(), stats);
    }

    @Override
    public String toString() {
        return id + " " + direction + " " + remoteParty + " " + state;
    }

    // ------------------------------------------------------------------ state machine

    private void fire(CallTrigger trigger, CallEnd ending) {
        if (!machine.canFire(trigger)) {
            log.debug("ignoring {} in {}", trigger, machine.state());
            return;
        }
        CallTransition t = machine.fire(trigger, ending);
        state = t.to();
        if (t.from() != t.to()) {
            log.info("call {} -> {}{}", t.from(), t.to(), t.end().map(e -> " (" + e.reason() + ")").orElse(""));
            publish(seq -> new CallStateChanged(id, seq, executor.now(), t.from(), t.to(), t.trigger(), t.end()));
        }
        if (t.to() == CallState.CONNECTED && t.from() != CallState.CONNECTED) {
            cancel(ringTimer);
            connectedAt = executor.now();
            durationTimer = executor.schedule(() -> timeout("maximum call duration"), context.maxCallDuration());
            connected.complete(null);
        }
        if (t.to().isTerminal()) {
            terminated(t.end().orElseThrow());
        }
    }

    private void localEnd(CallEnd reason) {
        CallState s = state;
        if (s.isTerminal() || s == CallState.ENDING) {
            return;
        }
        if (s == CallState.CREATED) {
            fire(CallTrigger.LOCAL_HANGUP, reason);
            return;
        }
        fire(CallTrigger.LOCAL_HANGUP, reason);
        beginTeardown();
    }

    private void timeout(String why) {
        if (state.isTerminal() || state == CallState.ENDING) {
            return;
        }
        log.info("{}", why);
        fire(CallTrigger.TIMEOUT, null);
        beginTeardown();
    }

    private void beginTeardown() {
        stopMediaWork();
        context.sip().hangup(id);
        teardownTimer = executor.schedule(() -> {
            if (!state.isTerminal()) {
                log.warn("teardown did not finish in {}, ending the call anyway", TEARDOWN_TIMEOUT);
                fire(CallTrigger.TIMEOUT, null);
            }
        }, TEARDOWN_TIMEOUT);
    }

    private void terminated(CallEnd how) {
        end = how;
        cancel(ringTimer);
        cancel(durationTimer);
        cancel(teardownTimer);
        stopMediaWork();
        if (media != null) {
            media.close();
        }
        // Registry first, so whoever waits on ended() sees the call among the ended ones.
        context.onTerminal(this);
        connected.completeExceptionally(new CallNotActiveException(id, state, "connect"));
        ended.complete(how);
        events.closeAll();
    }

    private void stopMediaWork() {
        if (listen != null) {
            listen.finish(ListenOutcome.CALL_ENDED);
        }
        if (playing != null) {
            playing.finish(InjectionStatus.INTERRUPTED, "call ended");
            playing = null;
        }
        while (!playbackQueue.isEmpty()) {
            playbackQueue.poll().finish(InjectionStatus.INTERRUPTED, "call ended");
        }
        if (transcription != null) {
            transcription.close();
            transcription = null;
        }
    }

    // ------------------------------------------------------------------ media

    private void startMedia(MediaOffer.Negotiated negotiated) {
        mediaStartNanos = executor.nanoTime();
        transcription = context.transcriber().open(id, new Transcripts());
        media.setSource(this::nextPlaybackFrame);
        media.start(negotiated, new MediaEvents());
        publish(seq -> new MediaStarted(id, seq, executor.now(), negotiated.codecName()));
    }

    private final class MediaEvents implements MediaChannel.MediaListener {
        @Override
        public void onAudio(short[] frame) {
            audioFrame(frame);
        }

        @Override
        public void onDtmf(char digit, int durationMillis) {
            publish(seq -> new DtmfReceived(id, seq, executor.now(), digit, Duration.ofMillis(durationMillis)));
        }
    }

    /** One 20 ms frame of remote audio, on the loop. Package-private for tests. */
    void audioFrame(short[] frame) {
        if (state != CallState.CONNECTED) {
            return;
        }
        VoiceActivityDetector.Change change = vad.accept(frame);
        if (change != VoiceActivityDetector.Change.NONE) {
            boolean speaking = change == VoiceActivityDetector.Change.STARTED;
            publish(seq -> new SpeechActivity(id, seq, executor.now(), speaking));
            if (listen != null) {
                listen.onVoice(speaking);
            }
            if (speaking && playing != null && playing.request.bargeIn()) {
                interruptPlaying("remote party spoke");
            }
        }
        if (transcription != null) {
            transcription.accept(frame, vad.isSpeaking());
        }
    }

    private final class Transcripts implements com.github.mikekwright.sip.softphone.runtime.speech.TranscriptSink {
        @Override
        public void onText(String text, boolean isFinal, Duration start, Duration end, OptionalDouble confidence) {
            onLoop(() -> transcript(text, isFinal, start, end, confidence));
        }

        @Override
        public void onError(String detail) {
            log.warn("transcription error: {}", detail);
        }
    }

    /** A transcript result, on the loop. Package-private for tests. */
    void transcript(String text, boolean isFinal, Duration start, Duration end, OptionalDouble confidence) {
        if (state.isTerminal()) {
            return;
        }
        TranscriptSegment segment = new TranscriptSegment(segmentId, text, isFinal, start, end, confidence);
        if (isFinal) {
            segmentId++;
        }
        publish(seq -> new TranscriptEvent(id, seq, executor.now(), segment));
        if (listen != null) {
            listen.onTranscript(segment);
        }
    }

    // ------------------------------------------------------------------ text injection (spec 007)

    private void enqueue(Injection injection) {
        if (state != CallState.CONNECTED) {
            injection.finish(InjectionStatus.FAILED, "call is " + state);
            return;
        }
        if (injection.request.mode() == InjectionMode.INTERRUPT) {
            while (!playbackQueue.isEmpty()) {
                playbackQueue.poll().finish(InjectionStatus.INTERRUPTED, "replaced by " + injection.injectionId);
            }
            if (playing != null) {
                interruptPlaying("replaced by " + injection.injectionId);
            }
        }
        playbackQueue.add(injection);
        injection.update(InjectionStatus.QUEUED, null);
        pump();
    }

    private void interruptPlaying(String why) {
        Injection p = playing;
        playing = null;
        playingFrames = null;
        p.finish(InjectionStatus.INTERRUPTED, why);
        pump();
    }

    private void pump() {
        if (playing != null || playbackQueue.isEmpty() || state != CallState.CONNECTED) {
            return;
        }
        Injection next = playbackQueue.poll();
        playing = next;
        next.update(InjectionStatus.PLAYING, null);
        CompletableFuture<short[]> audio;
        try {
            audio = context.synthesizer().synthesize(next.request.text());
        } catch (RuntimeException e) {
            audio = CompletableFuture.failedFuture(e);
        }
        audio.whenComplete((pcm, error) -> onLoop(() -> {
            if (playing != next) {
                return; // interrupted while synthesising
            }
            if (error != null || pcm == null) {
                playing = null;
                next.finish(InjectionStatus.FAILED, error == null ? "no audio" : rootMessage(error));
                pump();
                return;
            }
            playingFrames = Pcm.frames(pcm);
            playingIndex = 0;
            if (playingFrames.length == 0) {
                finishPlaying();
            }
        }));
    }

    private short[] nextPlaybackFrame() {
        if (playing == null || playingFrames == null) {
            return null;
        }
        short[] frame = playingFrames[playingIndex++];
        if (playingIndex >= playingFrames.length) {
            finishPlaying();
        }
        return frame;
    }

    private void finishPlaying() {
        Injection done = playing;
        playing = null;
        playingFrames = null;
        done.finish(InjectionStatus.COMPLETED, null);
        pump();
    }

    private final class Injection implements TextInjection {
        final InjectionId injectionId;
        final TextInjectionRequest request;
        final CompletableFuture<InjectionStatus> completion = new CompletableFuture<>();
        volatile InjectionStatus status = InjectionStatus.QUEUED;

        Injection(InjectionId injectionId, TextInjectionRequest request) {
            this.injectionId = injectionId;
            this.request = request;
        }

        void update(InjectionStatus s, String detail) {
            status = s;
            publish(seq -> new TextInjectionEvent(id, seq, executor.now(), injectionId, s, request.text(),
                    Optional.ofNullable(detail)));
        }

        void finish(InjectionStatus s, String detail) {
            if (completion.isDone()) {
                return;
            }
            update(s, detail);
            completion.complete(s);
        }

        @Override
        public InjectionId id() {
            return injectionId;
        }

        @Override
        public InjectionStatus status() {
            return status;
        }

        @Override
        public CompletableFuture<InjectionStatus> completion() {
            return completion.copy();
        }
    }

    // ------------------------------------------------------------------ listen-until-silence (spec 010)

    private final class ListenOperation {
        final ListenOptions options;
        final CompletableFuture<ListenResult> result;
        final long startNanos = executor.nanoTime();
        final List<TranscriptSegment> segments = new ArrayList<>();
        boolean heard;
        boolean finishing;
        SessionExecutor.Timer noSpeechTimer;
        SessionExecutor.Timer silenceTimer;
        final SessionExecutor.Timer maxTimer;

        ListenOperation(ListenOptions options, CompletableFuture<ListenResult> result) {
            this.options = options;
            this.result = result;
            maxTimer = executor.schedule(() -> complete(ListenOutcome.MAX_DURATION), options.maxDuration());
            if (vad.isSpeaking()) {
                heard = true;
            } else {
                noSpeechTimer = executor.schedule(() -> finish(ListenOutcome.NO_SPEECH), options.noSpeechTimeout());
            }
        }

        void onVoice(boolean speaking) {
            if (finishing) {
                return;
            }
            heard = true;
            cancel(noSpeechTimer);
            cancel(silenceTimer);
            silenceTimer = null;
            if (!speaking) {
                armSilence();
            }
        }

        void onTranscript(TranscriptSegment segment) {
            if (segment.isFinal()) {
                segments.add(segment);
            }
            if (finishing) {
                return;
            }
            heard = true;
            cancel(noSpeechTimer);
            if (!vad.isSpeaking()) {
                // Transcript activity counts as activity: restart the silence clock.
                cancel(silenceTimer);
                armSilence();
            }
        }

        private void armSilence() {
            silenceTimer = executor.schedule(() -> complete(ListenOutcome.SILENCE), options.silence());
        }

        /** Natural completion: wait briefly for transcripts of speech already heard. */
        private void complete(ListenOutcome outcome) {
            if (finishing || listen != this) {
                return;
            }
            finishing = true;
            cancelTimers();
            TranscriptionStream t = transcription;
            if (!heard || t == null) {
                finish(outcome);
                return;
            }
            SessionExecutor.Timer grace = executor.schedule(() -> finish(outcome), TRANSCRIPT_GRACE);
            t.flush().whenComplete((v, e) -> onLoop(() -> {
                grace.cancel();
                finish(outcome);
            }));
        }

        void finish(ListenOutcome outcome) {
            if (listen != this) {
                return;
            }
            listen = null;
            cancelTimers();
            Duration elapsed = Duration.ofNanos(executor.nanoTime() - startNanos);
            String text = segments.stream().map(TranscriptSegment::text).filter(s -> !s.isBlank())
                    .collect(Collectors.joining(" "));
            ListenResult r = new ListenResult(outcome, text, segments, elapsed, heard || !segments.isEmpty());
            log.info("listen finished: {} after {} ms, {} segment(s)", outcome, elapsed.toMillis(), segments.size());
            publish(seq -> new ListenCompleted(id, seq, executor.now(), r));
            result.complete(r);
        }

        private void cancelTimers() {
            cancel(noSpeechTimer);
            cancel(silenceTimer);
            cancel(maxTimer);
        }
    }

    // ------------------------------------------------------------------ signalling (spec 004)

    private final class Signalling implements SipCallListener {
        @Override
        public void onProgress(int status, Optional<String> sdp) {
            onLoop(() -> fire(CallTrigger.RINGING, null));
        }

        @Override
        public void onAnswered(String sdpAnswer) {
            onLoop(() -> {
                if (state == CallState.ENDING || state.isTerminal()) {
                    return;
                }
                MediaOffer.Negotiated negotiated;
                try {
                    negotiated = MediaOffer.fromAnswer(SessionDescription.parse(sdpAnswer), media.local());
                } catch (RuntimeException e) {
                    log.warn("unusable SDP answer: {}", e.getMessage());
                    fire(CallTrigger.ANSWERED, null);
                    localEnd(CallEnd.of(EndReason.INTERNAL_ERROR, "unusable SDP answer: " + e.getMessage()));
                    return;
                }
                fire(CallTrigger.ANSWERED, null);
                startMedia(negotiated);
            });
        }

        @Override
        public void onRejected(int status, String reasonPhrase) {
            onLoop(() -> fire(CallTrigger.REJECTED, CallEnd.fromFinalResponse(status, reasonPhrase)));
        }

        @Override
        public void onRemoteHangup() {
            onLoop(() -> fire(CallTrigger.REMOTE_HANGUP, null));
        }

        @Override
        public void onTerminated() {
            onLoop(() -> fire(CallTrigger.TERMINATED, null));
        }

        @Override
        public void onFailure(String detail) {
            onLoop(() -> fire(CallTrigger.FAILURE, CallEnd.of(EndReason.NETWORK_ERROR, detail)));
        }
    }

    // ------------------------------------------------------------------ helpers

    private void publish(java.util.function.LongFunction<CallEvent> factory) {
        events.publish(factory.apply(events.nextSequence()));
    }

    /** Runs on the session executor with the call id in the logging context (spec 015). */
    private void onLoop(Runnable task) {
        executor.execute(() -> {
            try (var ignored = MDC.putCloseable("callId", id.value())) {
                task.run();
            } catch (RuntimeException e) {
                log.error("session task failed", e);
            }
        });
    }

    private static void cancel(SessionExecutor.Timer timer) {
        if (timer != null) {
            timer.cancel();
        }
    }

    private String sessionIdForSdp() {
        return Long.toString(createdAt.getEpochSecond() + 2208988800L);
    }

    private static String rootMessage(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null && c.getCause() != c) {
            c = c.getCause();
        }
        return c.getMessage() == null ? c.getClass().getSimpleName() : c.getMessage();
    }
}
