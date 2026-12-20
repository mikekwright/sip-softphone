package com.github.mikekwright.sip.softphone.testkit;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * What the {@link SipTestPeer} does with the next incoming INVITE.
 *
 * @param ringFor     how long to send 180 Ringing before the final response
 * @param finalStatus 200 to answer, or a 3xx-6xx code to reject; empty never answers
 * @param media       what to send once answered
 * @param hangupAfter send BYE this long after answering
 */
public record PeerBehavior(Duration ringFor, Optional<Integer> finalStatus, Media media, Optional<short[]> playback,
                           Optional<Duration> hangupAfter) {

    public enum Media {
        /** Send back what is received, delayed by one frame. */
        ECHO,
        /** Play {@code playback} once, then silence. */
        PLAY,
        /** Play {@code playback} once, then echo. */
        PLAY_THEN_ECHO,
        /** Send silence. */
        SILENT
    }

    public PeerBehavior {
        Objects.requireNonNull(ringFor, "ringFor");
        Objects.requireNonNull(finalStatus, "finalStatus");
        Objects.requireNonNull(media, "media");
        Objects.requireNonNull(playback, "playback");
        Objects.requireNonNull(hangupAfter, "hangupAfter");
    }

    /** Ring for 100 ms, answer, echo audio. */
    public static PeerBehavior answer() {
        return new PeerBehavior(Duration.ofMillis(100), Optional.of(200), Media.ECHO, Optional.empty(), Optional.empty());
    }

    public static PeerBehavior reject(int status) {
        return new PeerBehavior(Duration.ofMillis(50), Optional.of(status), Media.SILENT, Optional.empty(),
                Optional.empty());
    }

    public static PeerBehavior neverAnswer() {
        return new PeerBehavior(Duration.ZERO, Optional.empty(), Media.SILENT, Optional.empty(), Optional.empty());
    }

    public PeerBehavior ringingFor(Duration d) {
        return new PeerBehavior(d, finalStatus, media, playback, hangupAfter);
    }

    public PeerBehavior playing(short[] pcm) {
        return new PeerBehavior(ringFor, finalStatus, Media.PLAY, Optional.of(pcm), hangupAfter);
    }

    public PeerBehavior echoAfterPlayback() {
        return new PeerBehavior(ringFor, finalStatus, Media.PLAY_THEN_ECHO, playback, hangupAfter);
    }

    public PeerBehavior silent() {
        return new PeerBehavior(ringFor, finalStatus, Media.SILENT, Optional.empty(), hangupAfter);
    }

    public PeerBehavior hangingUpAfter(Duration d) {
        return new PeerBehavior(ringFor, finalStatus, media, playback, Optional.of(d));
    }
}
