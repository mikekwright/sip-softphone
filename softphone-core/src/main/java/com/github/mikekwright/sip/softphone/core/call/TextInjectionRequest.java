package com.github.mikekwright.sip.softphone.core.call;

import java.util.Objects;

/**
 * Text to speak into the call (spec 007).
 *
 * @param text    the text; must not be blank, at most {@value #MAX_LENGTH} characters
 * @param mode    queue behind or interrupt current playback
 * @param bargeIn when true, playback stops if the remote party starts speaking
 */
public record TextInjectionRequest(String text, InjectionMode mode, boolean bargeIn) {
    public static final int MAX_LENGTH = 4000;

    public TextInjectionRequest {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(mode, "mode");
        text = text.strip();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("text must not be blank");
        }
        if (text.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("text longer than " + MAX_LENGTH + " characters");
        }
    }

    public static TextInjectionRequest of(String text) {
        return new TextInjectionRequest(text, InjectionMode.QUEUE, false);
    }
}
