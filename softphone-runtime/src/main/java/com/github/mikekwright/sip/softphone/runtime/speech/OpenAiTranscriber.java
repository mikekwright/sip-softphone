package com.github.mikekwright.sip.softphone.runtime.speech;

import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.runtime.media.Pcm;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Speech-to-text through an OpenAI-compatible {@code /audio/transcriptions} endpoint, one request
 * per utterance (spec 006). With a local whisper.cpp or Speaches server no audio leaves the host.
 */
public final class OpenAiTranscriber extends UtteranceTranscriber {
    private final OpenAiSpeechClient client;
    private final String model;
    private final Optional<String> language;

    public OpenAiTranscriber(OpenAiSpeechClient client, String model, Optional<String> language) {
        this.client = client;
        this.model = model;
        this.language = language;
    }

    @Override
    protected CompletableFuture<String> recognize(CallId callId, short[] pcm) {
        return client.transcribe(Pcm.writeWav(pcm, Pcm.SAMPLE_RATE), model, language);
    }

    @Override
    public void close() {
        client.close();
    }
}
