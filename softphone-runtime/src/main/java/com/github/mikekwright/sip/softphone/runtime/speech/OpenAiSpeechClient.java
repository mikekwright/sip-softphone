package com.github.mikekwright.sip.softphone.runtime.speech;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.mikekwright.sip.softphone.runtime.config.Secret;
import com.github.mikekwright.sip.softphone.runtime.media.Pcm;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

/**
 * Minimal client for the OpenAI audio API: {@code POST /audio/transcriptions} (multipart WAV
 * upload) and {@code POST /audio/speech}. Self-hosted servers that implement the same endpoints,
 * such as whisper.cpp's server or Speaches, work by changing the base URL. The API key is only
 * ever placed in the Authorization header.
 */
public final class OpenAiSpeechClient implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final URI baseUrl;
    private final Optional<Secret> apiKey;
    private final HttpClient http;

    public OpenAiSpeechClient(URI baseUrl, Optional<Secret> apiKey) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .executor(Executors.newVirtualThreadPerTaskExecutor()).build();
    }

    /** Transcribes a WAV file; returns the recognised text. */
    public CompletableFuture<String> transcribe(byte[] wav, String model, Optional<String> language) {
        String boundary = "softphone-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        part(body, boundary, "model", model);
        language.ifPresent(l -> part(body, boundary, "language", l));
        part(body, boundary, "response_format", "json");
        write(body, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n"
                + "Content-Type: audio/wav\r\n\r\n");
        body.writeBytes(wav);
        write(body, "\r\n--" + boundary + "--\r\n");
        HttpRequest request = authorized(HttpRequest.newBuilder(endpoint("audio/transcriptions")))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(r -> {
            requireOk(r.statusCode(), r.body());
            try {
                JsonNode n = JSON.readTree(r.body());
                return n.path("text").asText("").strip();
            } catch (IOException e) {
                throw new SpeechServiceException("unreadable transcription response", e);
            }
        });
    }

    /** Synthesises speech as WAV and returns 8 kHz PCM. */
    public CompletableFuture<short[]> speak(String text, String model, String voice) {
        String payload;
        try {
            payload = JSON.writeValueAsString(Map.of("model", model, "voice", voice, "input", text,
                    "response_format", "wav"));
        } catch (IOException e) {
            return CompletableFuture.failedFuture(e);
        }
        HttpRequest request = authorized(HttpRequest.newBuilder(endpoint("audio/speech")))
                .timeout(Duration.ofSeconds(60)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload)).build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray()).thenApply(r -> {
            requireOk(r.statusCode(), new String(r.body(), StandardCharsets.UTF_8));
            return Pcm.readWav(r.body()).at8k();
        });
    }

    private URI endpoint(String path) {
        String base = baseUrl.toString();
        return URI.create(base.endsWith("/") ? base + path : base + "/" + path);
    }

    private HttpRequest.Builder authorized(HttpRequest.Builder b) {
        apiKey.ifPresent(k -> b.header("Authorization", "Bearer " + k.reveal()));
        return b;
    }

    private static void requireOk(int status, String body) {
        if (status / 100 != 2) {
            String snippet = body.length() > 300 ? body.substring(0, 300) + "..." : body;
            throw new SpeechServiceException("speech service answered HTTP " + status + ": " + snippet, null);
        }
    }

    private static void part(ByteArrayOutputStream out, String boundary, String name, String value) {
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
    }

    private static void write(ByteArrayOutputStream out, String s) {
        out.writeBytes(s.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void close() {
        http.close();
    }

    /** The speech service failed. */
    public static final class SpeechServiceException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        SpeechServiceException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
