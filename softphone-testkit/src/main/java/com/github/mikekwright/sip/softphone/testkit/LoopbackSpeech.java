package com.github.mikekwright.sip.softphone.testkit;

import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.runtime.speech.SpeechSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.ToneSynthesizer;
import com.github.mikekwright.sip.softphone.runtime.speech.UtteranceTranscriber;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Fake speech for tests and the loopback profile. The synthesizer renders text as tones and
 * remembers it; the transcriber answers each utterance it hears with the oldest remembered or
 * scripted text, else with {@code "[speech 1.2s]"}. With an echoing peer, text sent into a call
 * therefore comes back as the same transcript, which exercises the whole pipeline without a
 * speech service.
 */
public final class LoopbackSpeech {
    private final ArrayDeque<String> pending = new ArrayDeque<>();

    public LoopbackSpeech(List<String> script) {
        pending.addAll(script);
    }

    public LoopbackSpeech() {
        this(List.of());
    }

    /** Adds text the transcriber will return for a future utterance. */
    public synchronized void expect(String text) {
        pending.add(text);
    }

    /** Puts text at the front of the queue. */
    public synchronized void expectFirst(String text) {
        pending.addFirst(text);
    }

    private synchronized String next(int samples) {
        String t = pending.poll();
        return t != null ? t : String.format("[speech %.1fs]", samples / 8000.0);
    }

    public SpeechSynthesizer synthesizer() {
        return text -> {
            expect(text);
            return CompletableFuture.completedFuture(ToneSynthesizer.render(text));
        };
    }

    public UtteranceTranscriber transcriber() {
        return new UtteranceTranscriber() {
            @Override
            protected CompletableFuture<String> recognize(CallId callId, short[] pcm) {
                return CompletableFuture.completedFuture(next(pcm.length));
            }
        };
    }
}
