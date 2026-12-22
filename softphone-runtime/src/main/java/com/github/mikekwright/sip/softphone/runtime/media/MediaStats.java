package com.github.mikekwright.sip.softphone.runtime.media;

/**
 * RTP counters for one call (spec 015).
 *
 * @param packetsSent      audio and DTMF packets sent
 * @param packetsReceived  packets received and accepted
 * @param packetsLost      sequence numbers skipped by the remote stream, an estimate of loss
 * @param packetsDiscarded duplicate, late, malformed or unexpected-payload packets
 * @param dtmfSent         digits sent with RFC 4733
 * @param dtmfReceived     digits received with RFC 4733
 */
public record MediaStats(long packetsSent, long packetsReceived, long packetsLost, long packetsDiscarded,
                         long dtmfSent, long dtmfReceived) {
    public static final MediaStats NONE = new MediaStats(0, 0, 0, 0, 0, 0);
}
