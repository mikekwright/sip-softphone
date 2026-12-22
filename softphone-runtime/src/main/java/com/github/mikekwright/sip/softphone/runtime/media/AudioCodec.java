package com.github.mikekwright.sip.softphone.runtime.media;

import java.util.Locale;
import java.util.Optional;

/** Audio codecs this softphone can send and receive (spec 005: G.711 first). */
public enum AudioCodec {
    PCMU(0, "PCMU", 8000),
    PCMA(8, "PCMA", 8000);

    private final int staticPayloadType;
    private final String encodingName;
    private final int clockRate;

    AudioCodec(int staticPayloadType, String encodingName, int clockRate) {
        this.staticPayloadType = staticPayloadType;
        this.encodingName = encodingName;
        this.clockRate = clockRate;
    }

    public int staticPayloadType() {
        return staticPayloadType;
    }

    public String encodingName() {
        return encodingName;
    }

    public int clockRate() {
        return clockRate;
    }

    public String displayName() {
        return encodingName + "/" + clockRate;
    }

    public static Optional<AudioCodec> fromEncoding(String encoding, int clockRate) {
        for (AudioCodec c : values()) {
            if (c.encodingName.equals(encoding.toUpperCase(Locale.ROOT)) && c.clockRate == clockRate) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    /** Encodes 16-bit linear PCM samples. */
    public byte[] encode(short[] pcm) {
        byte[] out = new byte[pcm.length];
        for (int i = 0; i < pcm.length; i++) {
            out[i] = this == PCMU ? G711.linearToUlaw(pcm[i]) : G711.linearToAlaw(pcm[i]);
        }
        return out;
    }

    /** Decodes to 16-bit linear PCM samples. */
    public short[] decode(byte[] encoded) {
        short[] out = new short[encoded.length];
        for (int i = 0; i < encoded.length; i++) {
            out[i] = this == PCMU ? G711.ulawToLinear(encoded[i]) : G711.alawToLinear(encoded[i]);
        }
        return out;
    }
}
