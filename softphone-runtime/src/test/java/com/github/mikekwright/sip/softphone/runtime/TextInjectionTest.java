package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.call.InjectionMode;
import com.github.mikekwright.sip.softphone.core.call.InjectionStatus;
import com.github.mikekwright.sip.softphone.core.call.TextInjection;
import com.github.mikekwright.sip.softphone.core.call.TextInjectionRequest;
import com.github.mikekwright.sip.softphone.core.event.TextInjectionEvent;
import com.github.mikekwright.sip.softphone.runtime.speech.SpeechSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.ToneSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.Transcriber;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/** WD-SIP-28: text injection queueing, interruption and barge-in on virtual time. */
class TextInjectionTest {

    private static int drain(SessionHarness h, TextInjection injection) {
        int frames = 0;
        while (!injection.completion().isDone() && frames < 10_000) {
            if (h.media.pull().isPresent()) {
                frames++;
            }
            h.clock.runPending();
        }
        return frames;
    }

    @Test
    void textIsPlayedToTheEndAndReported() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            TextInjection t = call.sendText(TextInjectionRequest.of("hello world"));
            h.clock.runPending();
            assertThat(t.status()).isEqualTo(InjectionStatus.PLAYING);
            int frames = drain(h, t);
            int expected = (ToneSynthesizer.render("hello world").length + 159) / 160;
            assertThat(frames).isEqualTo(expected);
            assertThat(t.completion().join()).isEqualTo(InjectionStatus.COMPLETED);
            assertThat(h.media.pull()).isEmpty();
            assertThat(statuses(call)).containsExactly(InjectionStatus.QUEUED, InjectionStatus.PLAYING,
                    InjectionStatus.COMPLETED);
        }
    }

    @Test
    void queuedTextsPlayInOrder() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            TextInjection a = call.sendText(TextInjectionRequest.of("one"));
            TextInjection b = call.sendText(TextInjectionRequest.of("two"));
            h.clock.runPending();
            assertThat(b.status()).isEqualTo(InjectionStatus.QUEUED);
            drain(h, a);
            h.clock.runPending();
            assertThat(b.status()).isEqualTo(InjectionStatus.PLAYING);
            drain(h, b);
            assertThat(b.completion().join()).isEqualTo(InjectionStatus.COMPLETED);
        }
    }

    @Test
    void interruptModeReplacesPlaybackAndQueue() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            TextInjection a = call.sendText(TextInjectionRequest.of("a long sentence that keeps going"));
            TextInjection b = call.sendText(TextInjectionRequest.of("queued"));
            h.clock.runPending();
            h.media.pull();
            TextInjection c = call.sendText(new TextInjectionRequest("urgent", InjectionMode.INTERRUPT, false));
            h.clock.runPending();
            assertThat(a.completion().join()).isEqualTo(InjectionStatus.INTERRUPTED);
            assertThat(b.completion().join()).isEqualTo(InjectionStatus.INTERRUPTED);
            assertThat(c.status()).isEqualTo(InjectionStatus.PLAYING);
            drain(h, c);
            assertThat(c.completion().join()).isEqualTo(InjectionStatus.COMPLETED);
        }
    }

    @Test
    void bargeInStopsPlaybackWhenTheRemoteSpeaks() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            TextInjection t = call.sendText(new TextInjectionRequest("please hold the line", InjectionMode.QUEUE, true));
            h.clock.runPending();
            h.media.pull();
            h.feed(SessionHarness.speech(), Duration.ofMillis(100));
            assertThat(t.completion().join()).isEqualTo(InjectionStatus.INTERRUPTED);
        }
    }

    @Test
    void textOnACallThatIsNotConnectedFails() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            call.hangup();
            h.clock.runPending();
            TextInjection t = call.sendText(TextInjectionRequest.of("too late"));
            h.clock.runPending();
            assertThat(t.completion().join()).isEqualTo(InjectionStatus.FAILED);
        }
    }

    @Test
    void synthesisFailureIsReportedAndTheQueueContinues() {
        SpeechSynthesizer flaky = text -> text.equals("bad")
                ? CompletableFuture.failedFuture(new IllegalStateException("service down"))
                : new ToneSynthesizer().synthesize(text);
        try (SessionHarness h = new SessionHarness(Transcriber.none(), flaky, Map.of())) {
            CallSession call = h.connectedCall();
            TextInjection bad = call.sendText(TextInjectionRequest.of("bad"));
            TextInjection good = call.sendText(TextInjectionRequest.of("good"));
            h.clock.runPending();
            assertThat(bad.completion().join()).isEqualTo(InjectionStatus.FAILED);
            drain(h, good);
            assertThat(good.completion().join()).isEqualTo(InjectionStatus.COMPLETED);
            TextInjectionEvent failed = (TextInjectionEvent) call.history(0).stream()
                    .filter(e -> e.type().equals("text_failed")).findFirst().orElseThrow();
            assertThat(failed.detail()).contains("service down");
        }
    }

    @Test
    void dtmfGoesToMedia() {
        try (SessionHarness h = new SessionHarness(Transcriber.none())) {
            CallSession call = h.connectedCall();
            CompletableFuture<Void> f = call.sendDtmf("12#");
            h.clock.runPending();
            assertThat(f).isCompleted();
            assertThat(h.media.dtmf).containsExactly("12#");
        }
    }

    @Test
    void maxCallDurationHangsUp() {
        try (SessionHarness h = new SessionHarness(Transcriber.none(), new ToneSynthesizer(),
                Map.of("calls.max-duration", "60"))) {
            CallSession call = h.connectedCall();
            h.clock.advance(Duration.ofSeconds(61));
            assertThat(call.end().orElseThrow().reason())
                    .isEqualTo(com.github.mikekwright.sip.softphone.core.call.EndReason.MAX_DURATION);
        }
    }

    private static List<InjectionStatus> statuses(CallSession call) {
        return call.history(0).stream().filter(TextInjectionEvent.class::isInstance)
                .map(e -> ((TextInjectionEvent) e).status()).toList();
    }
}
