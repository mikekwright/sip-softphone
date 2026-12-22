package com.github.mikekwright.sip.softphone.core.call;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CallStateMachineTest {

    @Test
    void outboundHappyPath() {
        CallStateMachine m = new CallStateMachine(CallDirection.OUTBOUND);
        assertThat(m.fire(CallTrigger.DIAL).to()).isEqualTo(CallState.DIALING);
        assertThat(m.fire(CallTrigger.RINGING).to()).isEqualTo(CallState.RINGING);
        assertThat(m.fire(CallTrigger.RINGING).to()).isEqualTo(CallState.RINGING);
        assertThat(m.fire(CallTrigger.ANSWERED).to()).isEqualTo(CallState.CONNECTED);
        assertThat(m.fire(CallTrigger.LOCAL_HANGUP).to()).isEqualTo(CallState.ENDING);
        CallTransition last = m.fire(CallTrigger.TERMINATED);
        assertThat(last.to()).isEqualTo(CallState.ENDED);
        assertThat(last.end()).contains(CallEnd.of(EndReason.LOCAL_HANGUP));
        assertThat(m.end()).contains(CallEnd.of(EndReason.LOCAL_HANGUP));
    }

    @Test
    void remoteHangupEndsConnectedCall() {
        CallStateMachine m = connected();
        CallTransition t = m.fire(CallTrigger.REMOTE_HANGUP);
        assertThat(t.to()).isEqualTo(CallState.ENDED);
        assertThat(t.end().orElseThrow().reason()).isEqualTo(EndReason.REMOTE_HANGUP);
    }

    @Test
    void localCancelBeforeAnswerIsCancelledEvenIfA487Follows() {
        CallStateMachine m = new CallStateMachine(CallDirection.OUTBOUND);
        m.fire(CallTrigger.DIAL);
        m.fire(CallTrigger.RINGING);
        assertThat(m.fire(CallTrigger.LOCAL_HANGUP).to()).isEqualTo(CallState.ENDING);
        CallTransition t = m.fire(CallTrigger.REJECTED, CallEnd.fromFinalResponse(487, "Request Terminated"));
        assertThat(t.to()).isEqualTo(CallState.ENDED);
        assertThat(t.end().orElseThrow().reason()).isEqualTo(EndReason.CANCELLED);
    }

    @Test
    void answerThatCrossesCancelStaysEnding() {
        CallStateMachine m = new CallStateMachine(CallDirection.OUTBOUND);
        m.fire(CallTrigger.DIAL);
        m.fire(CallTrigger.LOCAL_HANGUP);
        assertThat(m.fire(CallTrigger.ANSWERED).to()).isEqualTo(CallState.ENDING);
        assertThat(m.fire(CallTrigger.TERMINATED).end().orElseThrow().reason()).isEqualTo(EndReason.CANCELLED);
    }

    @Test
    void ringTimeoutEndsAsNoAnswer() {
        CallStateMachine m = new CallStateMachine(CallDirection.OUTBOUND);
        m.fire(CallTrigger.DIAL);
        m.fire(CallTrigger.RINGING);
        m.fire(CallTrigger.TIMEOUT);
        assertThat(m.fire(CallTrigger.TERMINATED).end().orElseThrow().reason()).isEqualTo(EndReason.NO_ANSWER);
    }

    @Test
    void timeoutWhileConnectedIsMaxDuration() {
        CallStateMachine m = connected();
        m.fire(CallTrigger.TIMEOUT);
        assertThat(m.fire(CallTrigger.TERMINATED).end().orElseThrow().reason()).isEqualTo(EndReason.MAX_DURATION);
    }

    @Test
    void busyRejection() {
        CallStateMachine m = new CallStateMachine(CallDirection.OUTBOUND);
        m.fire(CallTrigger.DIAL);
        CallTransition t = m.fire(CallTrigger.REJECTED, CallEnd.fromFinalResponse(486, "Busy Here"));
        assertThat(t.to()).isEqualTo(CallState.ENDED);
        assertThat(t.end().orElseThrow().reason()).isEqualTo(EndReason.BUSY);
        assertThat(t.end().orElseThrow().sipStatus()).hasValue(486);
    }

    @Test
    void transportFailureFails() {
        CallStateMachine m = new CallStateMachine(CallDirection.OUTBOUND);
        m.fire(CallTrigger.DIAL);
        CallTransition t = m.fire(CallTrigger.FAILURE);
        assertThat(t.to()).isEqualTo(CallState.FAILED);
        assertThat(t.end().orElseThrow().reason()).isEqualTo(EndReason.NETWORK_ERROR);
    }

    @Test
    void inboundAnswerAndDecline() {
        CallStateMachine answered = new CallStateMachine(CallDirection.INBOUND);
        assertThat(answered.fire(CallTrigger.INCOMING).to()).isEqualTo(CallState.RINGING);
        assertThat(answered.fire(CallTrigger.ANSWERED).to()).isEqualTo(CallState.CONNECTED);

        CallStateMachine declined = new CallStateMachine(CallDirection.INBOUND);
        declined.fire(CallTrigger.INCOMING);
        declined.fire(CallTrigger.LOCAL_HANGUP);
        assertThat(declined.fire(CallTrigger.TERMINATED).end().orElseThrow().reason()).isEqualTo(EndReason.LOCAL_HANGUP);

        CallStateMachine callerGaveUp = new CallStateMachine(CallDirection.INBOUND);
        callerGaveUp.fire(CallTrigger.INCOMING);
        assertThat(callerGaveUp.fire(CallTrigger.REMOTE_HANGUP).to()).isEqualTo(CallState.ENDED);
    }

    @Test
    void directionSpecificTriggers() {
        assertThat(new CallStateMachine(CallDirection.INBOUND).canFire(CallTrigger.DIAL)).isFalse();
        assertThat(new CallStateMachine(CallDirection.OUTBOUND).canFire(CallTrigger.INCOMING)).isFalse();
        assertThatThrownBy(() -> new CallStateMachine(CallDirection.INBOUND).fire(CallTrigger.DIAL))
                .isInstanceOf(IllegalCallTransitionException.class);
    }

    @ParameterizedTest
    @EnumSource(value = CallState.class, names = {"ENDED", "FAILED"})
    void terminalStatesRejectEveryTrigger(CallState terminal) {
        assertThat(CallStateMachine.TABLE.get(terminal)).isEmpty();
    }

    /** Exhaustive: every (state, trigger) pair not in the expected table is rejected. */
    @Test
    void everyUnlistedTransitionIsIllegal() {
        Map<CallState, Set<CallTrigger>> legal = Map.of(
                CallState.CREATED, Set.of(CallTrigger.DIAL, CallTrigger.INCOMING, CallTrigger.FAILURE, CallTrigger.LOCAL_HANGUP),
                CallState.DIALING, Set.of(CallTrigger.RINGING, CallTrigger.ANSWERED, CallTrigger.LOCAL_HANGUP,
                        CallTrigger.REJECTED, CallTrigger.TIMEOUT, CallTrigger.FAILURE),
                CallState.RINGING, Set.of(CallTrigger.RINGING, CallTrigger.ANSWERED, CallTrigger.LOCAL_HANGUP,
                        CallTrigger.REMOTE_HANGUP, CallTrigger.REJECTED, CallTrigger.TIMEOUT, CallTrigger.FAILURE),
                CallState.CONNECTED, Set.of(CallTrigger.LOCAL_HANGUP, CallTrigger.REMOTE_HANGUP, CallTrigger.TIMEOUT,
                        CallTrigger.FAILURE),
                CallState.ENDING, Set.of(CallTrigger.ANSWERED, CallTrigger.RINGING, CallTrigger.TERMINATED,
                        CallTrigger.REJECTED, CallTrigger.REMOTE_HANGUP, CallTrigger.TIMEOUT, CallTrigger.FAILURE),
                CallState.ENDED, Set.of(),
                CallState.FAILED, Set.of());
        for (CallState state : CallState.values()) {
            assertThat(CallStateMachine.TABLE.get(state).keySet()).as("legal triggers in %s", state)
                    .containsExactlyInAnyOrderElementsOf(legal.get(state));
            for (CallTrigger trigger : CallTrigger.values()) {
                if (legal.get(state).contains(trigger)) {
                    continue;
                }
                CallStateMachine m = machineIn(state);
                assertThatThrownBy(() -> m.fire(trigger)).as("%s in %s", trigger, state)
                        .isInstanceOf(IllegalCallTransitionException.class);
                assertThat(m.state()).isEqualTo(state);
            }
        }
    }

    @Test
    void terminalTransitionsAlwaysCarryAnEnd() {
        for (CallState state : CallState.values()) {
            for (Map.Entry<CallTrigger, CallState> e : CallStateMachine.TABLE.get(state).entrySet()) {
                CallStateMachine m = machineIn(state);
                if (!m.canFire(e.getKey())) {
                    continue;
                }
                CallTransition t = m.fire(e.getKey());
                assertThat(t.end().isPresent()).as("%s --%s--> %s", state, e.getKey(), t.to())
                        .isEqualTo(t.to().isTerminal());
            }
        }
    }

    private static CallStateMachine connected() {
        CallStateMachine m = new CallStateMachine(CallDirection.OUTBOUND);
        m.fire(CallTrigger.DIAL);
        m.fire(CallTrigger.ANSWERED);
        return m;
    }

    private static CallStateMachine machineIn(CallState state) {
        CallStateMachine m = new CallStateMachine(CallDirection.OUTBOUND);
        switch (state) {
            case CREATED -> { }
            case DIALING -> m.fire(CallTrigger.DIAL);
            case RINGING -> { m.fire(CallTrigger.DIAL); m.fire(CallTrigger.RINGING); }
            case CONNECTED -> { m.fire(CallTrigger.DIAL); m.fire(CallTrigger.ANSWERED); }
            case ENDING -> { m.fire(CallTrigger.DIAL); m.fire(CallTrigger.LOCAL_HANGUP); }
            case ENDED -> { m.fire(CallTrigger.DIAL); m.fire(CallTrigger.REJECTED); }
            case FAILED -> { m.fire(CallTrigger.DIAL); m.fire(CallTrigger.FAILURE); }
        }
        assertThat(m.state()).isEqualTo(state);
        return m;
    }
}
