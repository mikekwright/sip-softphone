package com.github.mikekwright.sip.softphone.runtime.speech;

import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.runtime.media.Pcm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;

/**
 * Base for backends that recognise whole utterances (request/response APIs). Collects audio while
 * the session's voice activity detector says the remote party is speaking, plus a short pre-roll,
 * and submits each utterance when speech stops or after {@link #MAX_UTTERANCE}. Emits only final
 * segments.
 */
public abstract class UtteranceTranscriber implements Transcriber {
    private static final Logger log = LoggerFactory.getLogger(UtteranceTranscriber.class);
    static final int PRE_ROLL_FRAMES = 10;
    static final Duration MAX_UTTERANCE = Duration.ofSeconds(30);

    /** Recognises one utterance of 8 kHz PCM. Runs off the event loop. */
    protected abstract CompletableFuture<String> recognize(CallId callId, short[] pcm);

    @Override
    public TranscriptionStream open(CallId callId, TranscriptSink sink) {
        return new Stream(callId, sink);
    }

    private final class Stream implements TranscriptionStream {
        private final CallId callId;
        private final TranscriptSink sink;
        private final ArrayDeque<short[]> preRoll = new ArrayDeque<>();
        private final List<short[]> utterance = new ArrayList<>();
        private final List<CompletableFuture<?>> pending = new ArrayList<>();
        private long frameIndex;
        private long utteranceStartFrame;
        private boolean collecting;
        private boolean closed;
        private CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);

        Stream(CallId callId, TranscriptSink sink) {
            this.callId = callId;
            this.sink = sink;
        }

        @Override
        public void accept(short[] frame, boolean speaking) {
            if (closed) {
                return;
            }
            frameIndex++;
            if (speaking) {
                if (!collecting) {
                    collecting = true;
                    utteranceStartFrame = frameIndex - preRoll.size();
                    utterance.addAll(preRoll);
                    preRoll.clear();
                }
                utterance.add(frame);
                if (utterance.size() * (long) Pcm.FRAME_MILLIS >= MAX_UTTERANCE.toMillis()) {
                    submit();
                    collecting = true;
                    utteranceStartFrame = frameIndex + 1;
                }
            } else {
                if (collecting) {
                    submit();
                }
                preRoll.addLast(frame);
                if (preRoll.size() > PRE_ROLL_FRAMES) {
                    preRoll.removeFirst();
                }
            }
        }

        private void submit() {
            collecting = false;
            if (utterance.isEmpty()) {
                return;
            }
            short[] pcm = new short[utterance.size() * Pcm.FRAME_SAMPLES];
            for (int i = 0; i < utterance.size(); i++) {
                System.arraycopy(utterance.get(i), 0, pcm, i * Pcm.FRAME_SAMPLES, Pcm.FRAME_SAMPLES);
            }
            Duration start = Duration.ofMillis(utteranceStartFrame * Pcm.FRAME_MILLIS);
            Duration end = start.plusMillis((long) utterance.size() * Pcm.FRAME_MILLIS);
            utterance.clear();
            CompletableFuture<String> result = recognize(callId, pcm);
            // Report in utterance order even when requests finish out of order.
            CompletableFuture<Void> next = chain.thenCompose(ignored -> result.handle((text, error) -> {
                if (error != null) {
                    log.warn("transcription failed: {}", error.getMessage());
                    sink.onError(error.getMessage());
                } else if (!closed && text != null && !text.isBlank()) {
                    sink.onText(text.strip(), true, start, end, OptionalDouble.empty());
                }
                return null;
            }));
            chain = next;
            synchronized (pending) {
                pending.add(next);
            }
        }

        @Override
        public CompletableFuture<Void> flush() {
            if (collecting) {
                submit();
            }
            synchronized (pending) {
                pending.removeIf(CompletableFuture::isDone);
                return CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new));
            }
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
