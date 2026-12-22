package com.github.mikekwright.sip.softphone.runtime.media;

import java.util.Objects;

/**
 * A minimal RTP packet (RFC 3550): version 2, no padding, no extension, no CSRCs on send.
 * Received packets with CSRCs, an extension or padding are parsed and those parts skipped.
 */
public record RtpPacket(boolean marker, int payloadType, int sequenceNumber, long timestamp, long ssrc,
                        byte[] payload) {
    public static final int HEADER_SIZE = 12;

    public RtpPacket {
        Objects.requireNonNull(payload, "payload");
        if (payloadType < 0 || payloadType > 127) {
            throw new IllegalArgumentException("payload type out of range");
        }
    }

    public byte[] encode() {
        byte[] out = new byte[HEADER_SIZE + payload.length];
        out[0] = (byte) 0x80;
        out[1] = (byte) ((marker ? 0x80 : 0) | payloadType);
        out[2] = (byte) (sequenceNumber >> 8);
        out[3] = (byte) sequenceNumber;
        out[4] = (byte) (timestamp >> 24);
        out[5] = (byte) (timestamp >> 16);
        out[6] = (byte) (timestamp >> 8);
        out[7] = (byte) timestamp;
        out[8] = (byte) (ssrc >> 24);
        out[9] = (byte) (ssrc >> 16);
        out[10] = (byte) (ssrc >> 8);
        out[11] = (byte) ssrc;
        System.arraycopy(payload, 0, out, HEADER_SIZE, payload.length);
        return out;
    }

    /** Parses a datagram, or returns null when it is not RTP version 2. */
    public static RtpPacket decode(byte[] data, int length) {
        if (length < HEADER_SIZE || ((data[0] >> 6) & 0x03) != 2) {
            return null;
        }
        boolean padding = (data[0] & 0x20) != 0;
        boolean extension = (data[0] & 0x10) != 0;
        int csrcCount = data[0] & 0x0F;
        int offset = HEADER_SIZE + 4 * csrcCount;
        if (extension) {
            if (length < offset + 4) {
                return null;
            }
            int words = ((data[offset + 2] & 0xFF) << 8) | (data[offset + 3] & 0xFF);
            offset += 4 + 4 * words;
        }
        int end = length;
        if (padding) {
            end -= data[length - 1] & 0xFF;
        }
        if (end < offset) {
            return null;
        }
        boolean marker = (data[1] & 0x80) != 0;
        int pt = data[1] & 0x7F;
        int seq = ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);
        long ts = ((long) (data[4] & 0xFF) << 24) | ((data[5] & 0xFF) << 16) | ((data[6] & 0xFF) << 8) | (data[7] & 0xFF);
        long ssrc = ((long) (data[8] & 0xFF) << 24) | ((data[9] & 0xFF) << 16) | ((data[10] & 0xFF) << 8) | (data[11] & 0xFF);
        byte[] payload = new byte[end - offset];
        System.arraycopy(data, offset, payload, 0, payload.length);
        return new RtpPacket(marker, pt, seq, ts, ssrc, payload);
    }
}
