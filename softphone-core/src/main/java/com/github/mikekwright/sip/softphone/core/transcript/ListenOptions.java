package com.github.mikekwright.sip.softphone.core.transcript;

import java.time.Duration;
import java.util.Objects;

/**
 * Options for listen-until-silence (spec 010).
 *
 * @param silence         silence after speech that completes the listen; 3 seconds by default
 * @param noSpeechTimeout how long to wait for the remote party to start speaking
 * @param maxDuration     hard cap on the whole listen
 */
public record ListenOptions(Duration silence, Duration noSpeechTimeout, Duration maxDuration) {
    public static final Duration DEFAULT_SILENCE = Duration.ofSeconds(3);
    public static final Duration DEFAULT_NO_SPEECH_TIMEOUT = Duration.ofSeconds(15);
    public static final Duration DEFAULT_MAX_DURATION = Duration.ofSeconds(120);

    public ListenOptions {
        Objects.requireNonNull(silence, "silence");
        Objects.requireNonNull(noSpeechTimeout, "noSpeechTimeout");
        Objects.requireNonNull(maxDuration, "maxDuration");
        requirePositive(silence, "silence");
        requirePositive(noSpeechTimeout, "noSpeechTimeout");
        requirePositive(maxDuration, "maxDuration");
    }

    public static ListenOptions defaults() {
        return new ListenOptions(DEFAULT_SILENCE, DEFAULT_NO_SPEECH_TIMEOUT, DEFAULT_MAX_DURATION);
    }

    public ListenOptions withSilence(Duration value) {
        return new ListenOptions(value, noSpeechTimeout, maxDuration);
    }

    public ListenOptions withNoSpeechTimeout(Duration value) {
        return new ListenOptions(silence, value, maxDuration);
    }

    public ListenOptions withMaxDuration(Duration value) {
        return new ListenOptions(silence, noSpeechTimeout, value);
    }

    private static void requirePositive(Duration d, String name) {
        if (d.isNegative() || d.isZero()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
