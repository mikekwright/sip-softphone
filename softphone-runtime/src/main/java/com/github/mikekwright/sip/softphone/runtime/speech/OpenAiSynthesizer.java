package com.github.mikekwright.sip.softphone.runtime.speech;

import java.util.concurrent.CompletableFuture;

/** Text-to-speech through an OpenAI-compatible {@code /audio/speech} endpoint. */
public final class OpenAiSynthesizer implements SpeechSynthesizer {
    private final OpenAiSpeechClient client;
    private final String model;
    private final String voice;

    public OpenAiSynthesizer(OpenAiSpeechClient client, String model, String voice) {
        this.client = client;
        this.model = model;
        this.voice = voice;
    }

    @Override
    public CompletableFuture<short[]> synthesize(String text) {
        return client.speak(text, model, voice);
    }

    @Override
    public void close() {
        client.close();
    }
}
