package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.call.CallState;
import com.github.mikekwright.sip.softphone.core.transcript.ListenOptions;
import com.github.mikekwright.sip.softphone.core.transcript.ListenOutcome;
import com.github.mikekwright.sip.softphone.core.transcript.ListenResult;
import com.github.mikekwright.sip.softphone.runtime.speech.Transcriber;
import com.github.mikekwright.sip.softphone.testkit.LoopbackSpeech;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/** WD-SIP-29: listen-until-silence on virtual time. */
class ListenUntilSilenceTest {
    private static final Duration VAD_RELEASE = Duration.ofMillis(300);

    @Test
    void speechThenThreeSecondsOfSilenceCompletes() {
        try (SessionHarness h = new SessionHarness(new LoopbackSpeech(List.of("hello there")).transcriber())) {
            CallSession call = h.connectedCall();
            CompletableFuture<ListenResult> listen = call.listen(ListenOptions.defaults());
            h.clock.runPending();
            h.feed(SessionHarness.silence(), Duration.ofMillis(500));
            h.feed(SessionHarness.speech(), Duration.ofSeconds(1));
            // Silence must last VAD release + 3 s; just before that it is still listening.
            h.feed(SessionHarness.silence(), VAD_RELEASE.plus(Duration.ofMillis(2900)));
            assertThat(listen).isNotDone();
            h.feed(SessionHarness.silence(), Duration.ofMillis(200));
            assertThat(listen).isDone();
            ListenResult r = listen.join();
            assertThat(r.outcome()).isEqualTo(ListenOutcome.SILENCE);
            assertThat(r.transcript()).isEqualTo("hello there");
            assertThat(r.heardSpeech()).isTrue();
            assertThat(r.elapsed()).isBetween(Duration.ofMillis(4700), Duration.ofMillis(5000));
            assertThat(h.eventTypes()).containsSubsequence("speech_started", "speech_stopped", "transcript_final",
                    "listen_completed");
            assertThat(call.state()).isEqualTo(CallState.CONNECTED);
        }
    }

    @Test
    void speechResumingAt2900MillisecondsKeepsListening() {
        try (SessionHarness h = new SessionHarness(new LoopbackSpeech(List.of("first", "second")).transcriber())) {
            CallSession call = h.connectedCall();
            CompletableFuture<ListenResult> listen = call.listen(ListenOptions.defaults());
            h.feed(SessionHarness.speech(), Duration.ofMillis(800));
            h.feed(SessionHarness.silence(), VAD_RELEASE.plus(Duration.ofMillis(2900)));
            assertThat(listen).isNotDone();
            h.feed(SessionHarness.speech(), Duration.ofMillis(600));
            h.feed(SessionHarness.silence(), Duration.ofSeconds(2));
            assertThat(listen).isNotDone();
            h.feed(SessionHarness.silence(), Duration.ofMillis(1400));
            ListenResult r = listen.join();
            assertThat(r.outcome()).isEqualTo(ListenOutcome.SILENCE);
            assertThat(r.transcript()).isEqualTo("first second");
            assertThat(r.segments()).hasSize(2);
        }
    }

    @Test
    void noSpeechTimesOut() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            CompletableFuture<ListenResult> listen = call.listen(
                    ListenOptions.defaults().withNoSpeechTimeout(Duration.ofSeconds(5)));
            h.feed(SessionHarness.silence(), Duration.ofMillis(4980));
            assertThat(listen).isNotDone();
            h.feed(SessionHarness.silence(), Duration.ofMillis(40));
            ListenResult r = listen.join();
            assertThat(r.outcome()).isEqualTo(ListenOutcome.NO_SPEECH);
            assertThat(r.heardSpeech()).isFalse();
            assertThat(r.transcript()).isEmpty();
        }
    }

    @Test
    void cancellingTheListenLeavesTheCallUp() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            CompletableFuture<ListenResult> listen = call.listen(ListenOptions.defaults());
            h.feed(SessionHarness.speech(), Duration.ofMillis(200));
            listen.cancel(true);
            h.clock.runPending();
            assertThat(call.state()).isEqualTo(CallState.CONNECTED);
            assertThat(h.eventTypes()).contains("listen_completed");
            ListenResult r = ((com.github.mikekwright.sip.softphone.core.event.ListenCompleted) call.history(0).stream()
                    .filter(e -> e.type().equals("listen_completed")).findFirst().orElseThrow()).result();
            assertThat(r.outcome()).isEqualTo(ListenOutcome.CANCELLED);
            assertThat(h.sip.commands).doesNotContain("hangup");
        }
    }

    @Test
    void hangupDuringListenEndsIt() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            CompletableFuture<ListenResult> listen = call.listen(ListenOptions.defaults());
            h.feed(SessionHarness.speech(), Duration.ofMillis(400));
            call.hangup();
            h.clock.runPending();
            assertThat(listen.join().outcome()).isEqualTo(ListenOutcome.CALL_ENDED);
            assertThat(call.state()).isEqualTo(CallState.ENDED);
            assertThat(h.media.closed).isTrue();
        }
    }

    @Test
    void maxDurationCapsAnEndlessTalker() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            CompletableFuture<ListenResult> listen = call.listen(
                    ListenOptions.defaults().withMaxDuration(Duration.ofSeconds(4)));
            h.feed(SessionHarness.speech(), Duration.ofSeconds(5));
            assertThat(listen.join().outcome()).isEqualTo(ListenOutcome.MAX_DURATION);
        }
    }

    @Test
    void aNewListenSupersedesTheOldOne() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            CompletableFuture<ListenResult> first = call.listen(ListenOptions.defaults());
            h.clock.runPending();
            CompletableFuture<ListenResult> second = call.listen(ListenOptions.defaults());
            h.clock.runPending();
            assertThat(first.join().outcome()).isEqualTo(ListenOutcome.SUPERSEDED);
            assertThat(second).isNotDone();
        }
    }

    @Test
    void customSilenceWindow() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            CompletableFuture<ListenResult> listen = call.listen(ListenOptions.defaults().withSilence(Duration.ofSeconds(1)));
            h.feed(SessionHarness.speech(), Duration.ofMillis(500));
            h.feed(SessionHarness.silence(), VAD_RELEASE.plus(Duration.ofMillis(1040)));
            assertThat(listen.join().outcome()).isEqualTo(ListenOutcome.SILENCE);
        }
    }
}
