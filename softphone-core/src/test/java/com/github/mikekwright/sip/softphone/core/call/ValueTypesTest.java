package com.github.mikekwright.sip.softphone.core.call;

import com.github.mikekwright.sip.softphone.core.transcript.ListenOptions;
import com.github.mikekwright.sip.softphone.core.transcript.TranscriptSegment;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.OptionalDouble;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValueTypesTest {

    @Test
    void callIdsAreRandomAndValidated() {
        CallId a = CallId.random();
        assertThat(a.value()).startsWith("call-").hasSize(15);
        assertThat(a).isNotEqualTo(CallId.random());
        assertThat(CallId.of(a.value())).isEqualTo(a);
        assertThatThrownBy(() -> CallId.of("bad id!")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void callRequestValidation() {
        assertThat(CallRequest.to("  1001 ").destination()).isEqualTo("1001");
        assertThatThrownBy(() -> CallRequest.to(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CallRequest("1", Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void finalResponseMapping() {
        assertThat(CallEnd.fromFinalResponse(486, "Busy").reason()).isEqualTo(EndReason.BUSY);
        assertThat(CallEnd.fromFinalResponse(600, "Busy").reason()).isEqualTo(EndReason.BUSY);
        assertThat(CallEnd.fromFinalResponse(407, "Auth").reason()).isEqualTo(EndReason.AUTH_FAILED);
        assertThat(CallEnd.fromFinalResponse(480, "Unavailable").reason()).isEqualTo(EndReason.NO_ANSWER);
        assertThat(CallEnd.fromFinalResponse(404, "Not Found").reason()).isEqualTo(EndReason.REJECTED);
        assertThat(CallEnd.fromFinalResponse(404, "Not Found").detail()).contains("Not Found");
    }

    @Test
    void textInjectionValidation() {
        assertThat(TextInjectionRequest.of(" hi ").text()).isEqualTo("hi");
        assertThat(TextInjectionRequest.of("hi").mode()).isEqualTo(InjectionMode.QUEUE);
        assertThatThrownBy(() -> TextInjectionRequest.of("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TextInjectionRequest.of("x".repeat(4001))).isInstanceOf(IllegalArgumentException.class);
        assertThat(InjectionStatus.COMPLETED.isFinal()).isTrue();
        assertThat(InjectionStatus.PLAYING.isFinal()).isFalse();
    }

    @Test
    void listenOptionsDefaultToThreeSecondsOfSilence() {
        ListenOptions o = ListenOptions.defaults();
        assertThat(o.silence()).isEqualTo(Duration.ofSeconds(3));
        assertThat(o.withSilence(Duration.ofSeconds(1)).silence()).isEqualTo(Duration.ofSeconds(1));
        assertThatThrownBy(() -> o.withMaxDuration(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void transcriptSegmentValidation() {
        assertThatThrownBy(() -> new TranscriptSegment(0, "x", true, Duration.ZERO, Duration.ZERO, OptionalDouble.empty()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TranscriptSegment(1, "x", true, Duration.ofSeconds(2), Duration.ofSeconds(1),
                OptionalDouble.empty())).isInstanceOf(IllegalArgumentException.class);
    }
}
