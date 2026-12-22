package com.github.mikekwright.sip.softphone.runtime.media;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** 16-bit mono PCM helpers: framing, resampling, WAV and tone generation. */
public final class Pcm {
    /** The pipeline's internal format: 8 kHz mono, 20 ms frames of 160 samples. */
    public static final int SAMPLE_RATE = 8000;
    public static final int FRAME_SAMPLES = 160;
    public static final int FRAME_MILLIS = 20;

    private Pcm() {
    }

    /** Splits audio into 20 ms frames, padding the last one with silence. */
    public static short[][] frames(short[] samples) {
        int count = (samples.length + FRAME_SAMPLES - 1) / FRAME_SAMPLES;
        short[][] out = new short[count][];
        for (int i = 0; i < count; i++) {
            out[i] = Arrays.copyOfRange(samples, i * FRAME_SAMPLES, (i + 1) * FRAME_SAMPLES);
        }
        return out;
    }

    /** Linear-interpolation resampling with a simple averaging pre-filter when downsampling. */
    public static short[] resample(short[] in, int fromRate, int toRate) {
        if (fromRate == toRate || in.length == 0) {
            return in.clone();
        }
        short[] src = in;
        if (toRate < fromRate) {
            int window = Math.max(1, fromRate / toRate);
            short[] filtered = new short[in.length];
            long acc = 0;
            for (int i = 0; i < in.length; i++) {
                acc += in[i];
                if (i >= window) {
                    acc -= in[i - window];
                }
                filtered[i] = (short) (acc / Math.min(i + 1, window));
            }
            src = filtered;
        }
        int outLength = (int) ((long) src.length * toRate / fromRate);
        short[] out = new short[outLength];
        double step = (double) fromRate / toRate;
        for (int i = 0; i < outLength; i++) {
            double pos = i * step;
            int idx = (int) pos;
            double frac = pos - idx;
            int a = src[Math.min(idx, src.length - 1)];
            int b = src[Math.min(idx + 1, src.length - 1)];
            out[i] = (short) Math.round(a + (b - a) * frac);
        }
        return out;
    }

    /** Decoded WAV audio. */
    public record Audio(short[] samples, int sampleRate) {
        public short[] at8k() {
            return resample(samples, sampleRate, SAMPLE_RATE);
        }
    }

    /** Reads a PCM16 WAV (mono or stereo, which is mixed down). */
    public static Audio readWav(byte[] wav) {
        ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        if (wav.length < 12 || b.getInt(0) != 0x46464952 || b.getInt(8) != 0x45564157) {
            throw new IllegalArgumentException("not a RIFF/WAVE file");
        }
        int pos = 12;
        int channels = 0;
        int rate = 0;
        int bits = 0;
        while (pos + 8 <= wav.length) {
            int id = b.getInt(pos);
            int size = b.getInt(pos + 4);
            int body = pos + 8;
            if (id == 0x20746d66) { // "fmt "
                int format = b.getShort(body) & 0xFFFF;
                channels = b.getShort(body + 2);
                rate = b.getInt(body + 4);
                bits = b.getShort(body + 14);
                if (format != 1 && format != 0xFFFE) {
                    throw new IllegalArgumentException("WAV is not PCM (format " + format + ")");
                }
            } else if (id == 0x61746164) { // "data"
                if (bits != 16 || channels < 1) {
                    throw new IllegalArgumentException("WAV must be 16-bit PCM");
                }
                // Streaming servers often write 0 or 0xFFFFFFFF as the data size.
                int available = wav.length - body;
                int length = size <= 0 || size > available ? available : size;
                int frames = length / (2 * channels);
                short[] out = new short[frames];
                for (int i = 0; i < frames; i++) {
                    int sum = 0;
                    for (int ch = 0; ch < channels; ch++) {
                        sum += b.getShort(body + 2 * (i * channels + ch));
                    }
                    out[i] = (short) (sum / channels);
                }
                return new Audio(out, rate);
            }
            pos = body + Math.max(0, size) + (size & 1);
        }
        throw new IllegalArgumentException("WAV has no data chunk");
    }

    /** Writes mono PCM16 as a WAV file. */
    public static byte[] writeWav(short[] samples, int sampleRate) {
        ByteBuffer b = ByteBuffer.allocate(44 + samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46464952).putInt(36 + samples.length * 2).putInt(0x45564157);
        b.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1).putInt(sampleRate)
                .putInt(sampleRate * 2).putShort((short) 2).putShort((short) 16);
        b.putInt(0x61746164).putInt(samples.length * 2);
        for (short s : samples) {
            b.putShort(s);
        }
        return b.array();
    }

    /** A sine tone at 8 kHz. */
    public static short[] tone(double frequency, int millis, double amplitude) {
        int n = SAMPLE_RATE * millis / 1000;
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            out[i] = (short) Math.round(amplitude * 32767 * Math.sin(2 * Math.PI * frequency * i / SAMPLE_RATE));
        }
        return out;
    }

    public static short[] silence(int millis) {
        return new short[SAMPLE_RATE * millis / 1000];
    }

    public static short[] concat(short[]... parts) {
        int total = 0;
        for (short[] p : parts) {
            total += p.length;
        }
        short[] out = new short[total];
        int pos = 0;
        for (short[] p : parts) {
            System.arraycopy(p, 0, out, pos, p.length);
            pos += p.length;
        }
        return out;
    }
}
