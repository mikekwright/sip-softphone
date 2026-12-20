package com.github.mikekwright.sip.softphone.core.event;

import com.github.mikekwright.sip.softphone.core.call.CallId;

import java.time.Instant;

/** The remote party started ({@code speaking = true}) or stopped speaking, by voice activity detection. */
public record SpeechActivity(CallId callId, long sequence, Instant timestamp, boolean speaking) implements CallEvent {
    @Override
    public String type() {
        return speaking ? "speech_started" : "speech_stopped";
    }
}
