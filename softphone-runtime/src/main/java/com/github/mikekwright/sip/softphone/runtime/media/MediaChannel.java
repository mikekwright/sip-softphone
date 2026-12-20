package com.github.mikekwright.sip.softphone.runtime.media;

import com.github.mikekwright.sip.softphone.runtime.media.sdp.MediaOffer;

import java.util.concurrent.CompletableFuture;

/**
 * The media of one call (spec 005): an RTP socket that sends a 20 ms frame stream and delivers
 * decoded inbound frames. All callbacks run on the owning session's executor.
 */
public interface MediaChannel extends AutoCloseable {

    /** Local address, port and codecs, for our SDP. */
    MediaOffer.LocalMedia local();

    /** Starts sending to and receiving from the negotiated remote. Idempotent per call. */
    void start(MediaOffer.Negotiated negotiated, MediaListener listener);

    /** Where outbound audio comes from. Without a source, or when it returns null, silence is sent. */
    void setSource(FrameSource source);

    /** Queues RFC 4733 DTMF digits. Completes when the last one has been sent. */
    CompletableFuture<Void> sendDtmf(String digits);

    /** Packet counters for diagnostics (spec 015). Safe to call from any thread. */
    default MediaStats stats() {
        return MediaStats.NONE;
    }

    @Override
    void close();

    /** Supplies 160-sample (20 ms, 8 kHz) PCM frames for sending. */
    @FunctionalInterface
    interface FrameSource {
        /** The next frame, or null for silence. Called on the session executor. */
        short[] nextFrame();
    }

    /** Receives inbound media on the session executor. */
    interface MediaListener {
        void onAudio(short[] frame);

        void onDtmf(char digit, int durationMillis);

        /** First packet from the remote arrived. */
        default void onRemoteMedia() {
        }
    }
}
