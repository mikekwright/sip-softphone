package com.github.mikekwright.sip.softphone.runtime.media;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class MediaCodecTest {

    @ParameterizedTest
    @EnumSource(AudioCodec.class)
    void g711RoundTripIsCloseToTheInput(AudioCodec codec) {
        short[] tone = Pcm.tone(1000, 20, 0.5);
        short[] decoded = codec.decode(codec.encode(tone));
        for (int i = 0; i < tone.length; i++) {
            int tolerance = Math.max(16, Math.abs(tone[i]) / 16);
            assertThat(Math.abs(decoded[i] - tone[i])).as("sample %d", i).isLessThanOrEqualTo(tolerance);
        }
    }

    @Test
    void knownG711Values() {
        assertThat(G711.linearToUlaw((short) 0)).isEqualTo((byte) 0xFF);
        assertThat(G711.ulawToLinear((byte) 0xFF)).isEqualTo((short) 0);
        assertThat(G711.linearToAlaw((short) 0)).isEqualTo((byte) 0xD5);
        assertThat(G711.ulawToLinear(G711.linearToUlaw(Short.MAX_VALUE))).isGreaterThan((short) 32000);
        assertThat(G711.alawToLinear(G711.linearToAlaw(Short.MIN_VALUE))).isLessThan((short) -32000);
    }

    @Test
    void rtpPacketRoundTrip() {
        RtpPacket p = new RtpPacket(true, 0, 65535, 0xFFFFFFF0L, 0xDEADBEEFL, new byte[]{1, 2, 3});
        RtpPacket back = RtpPacket.decode(p.encode(), p.encode().length);
        assertThat(back.marker()).isTrue();
        assertThat(back.sequenceNumber()).isEqualTo(65535);
        assertThat(back.timestamp()).isEqualTo(0xFFFFFFF0L);
        assertThat(back.ssrc()).isEqualTo(0xDEADBEEFL);
        assertThat(back.payload()).containsExactly(1, 2, 3);
    }

    @Test
    void rtpSkipsCsrcsAndExtensionsAndRejectsJunk() {
        byte[] data = new byte[12 + 4 + 8 + 2];
        data[0] = (byte) 0x91; // v2, extension, 1 CSRC
        data[1] = 8;
        data[12 + 4 + 3] = 1; // extension length: one word
        data[data.length - 2] = 42;
        data[data.length - 1] = 43;
        RtpPacket p = RtpPacket.decode(data, data.length);
        assertThat(p.payloadType()).isEqualTo(8);
        assertThat(p.payload()).containsExactly(42, 43);
        assertThat(RtpPacket.decode(new byte[]{0, 1, 2}, 3)).isNull();
        assertThat(RtpPacket.decode(new byte[12], 12)).isNull(); // version 0
    }

    @Test
    void telephoneEvents() {
        TelephoneEvent e = new TelephoneEvent(TelephoneEvent.eventFor('#'), true, 10, 800);
        TelephoneEvent back = TelephoneEvent.decode(e.encode());
        assertThat(back).isEqualTo(e);
        assertThat(back.digit()).isEqualTo('#');
        assertThat(TelephoneEvent.eventFor('a')).isEqualTo(12);
        assertThat(TelephoneEvent.isDigit('x')).isFalse();
    }

    @Test
    void voiceActivityNeedsSustainedEnergy() {
        VoiceActivityDetector vad = VoiceActivityDetector.defaults();
        short[] loud = Pcm.tone(300, 20, 0.2);
        short[] quiet = new short[160];
        assertThat(vad.accept(loud)).isEqualTo(VoiceActivityDetector.Change.NONE);
        assertThat(vad.accept(quiet)).isEqualTo(VoiceActivityDetector.Change.NONE);
        assertThat(vad.accept(loud)).isEqualTo(VoiceActivityDetector.Change.NONE);
        assertThat(vad.accept(loud)).isEqualTo(VoiceActivityDetector.Change.NONE);
        assertThat(vad.accept(loud)).isEqualTo(VoiceActivityDetector.Change.STARTED);
        for (int i = 0; i < 14; i++) {
            assertThat(vad.accept(quiet)).isEqualTo(VoiceActivityDetector.Change.NONE);
        }
        assertThat(vad.accept(quiet)).isEqualTo(VoiceActivityDetector.Change.STOPPED);
        assertThat(VoiceActivityDetector.levelDbfs(quiet)).isEqualTo(-120.0);
    }

    @Test
    void wavRoundTripAndResampling() {
        short[] tone = Pcm.tone(440, 100, 0.5);
        Pcm.Audio audio = Pcm.readWav(Pcm.writeWav(tone, 8000));
        assertThat(audio.sampleRate()).isEqualTo(8000);
        assertThat(audio.samples()).containsExactly(tone);
        short[] at24k = Pcm.resample(tone, 8000, 24000);
        assertThat(at24k).hasSize(2400);
        assertThat(Pcm.resample(at24k, 24000, 8000)).hasSize(800);
        assertThat(Pcm.frames(new short[161])).hasNumberOfRows(2);
    }
}
