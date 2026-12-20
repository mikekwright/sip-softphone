package com.github.mikekwright.sip.softphone.core.call;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static com.github.mikekwright.sip.softphone.core.call.CallState.CONNECTED;
import static com.github.mikekwright.sip.softphone.core.call.CallState.CREATED;
import static com.github.mikekwright.sip.softphone.core.call.CallState.DIALING;
import static com.github.mikekwright.sip.softphone.core.call.CallState.ENDED;
import static com.github.mikekwright.sip.softphone.core.call.CallState.ENDING;
import static com.github.mikekwright.sip.softphone.core.call.CallState.FAILED;
import static com.github.mikekwright.sip.softphone.core.call.CallState.RINGING;

/**
 * Pure, transport-free call lifecycle (spec 011). Not thread safe: the runtime confines each
 * instance to its session's event loop.
 *
 * <p>The transition table is the contract; {@link #TABLE} is exported so the spec, tests and
 * front ends can render it.
 */
public final class CallStateMachine {

    /** The complete transition table. A trigger missing for a state is illegal in that state. */
    public static final Map<CallState, Map<CallTrigger, CallState>> TABLE = buildTable();

    private final CallDirection direction;
    private CallState state = CREATED;
    private CallEnd end;
    private CallEnd pendingEnd;

    public CallStateMachine(CallDirection direction) {
        this.direction = Objects.requireNonNull(direction, "direction");
    }

    public CallDirection direction() {
        return direction;
    }

    public CallState state() {
        return state;
    }

    public Optional<CallEnd> end() {
        return Optional.ofNullable(end);
    }

    /** True when {@code trigger} is legal now. */
    public boolean canFire(CallTrigger trigger) {
        return TABLE.get(state).containsKey(trigger) && directionAllows(trigger);
    }

    /**
     * Applies a trigger.
     *
     * <p>{@code ending} says how the call ends. It is used when the transition enters
     * {@code ENDING} (remembered until the teardown finishes) or a terminal state directly. When it
     * is null a default is derived from the state and trigger. Once a call is {@code ENDING}, the
     * end recorded on entry wins over later inputs, because the local side chose to end the call.
     *
     * @return the transition that happened
     * @throws IllegalCallTransitionException when the trigger is not allowed in the current state
     */
    public CallTransition fire(CallTrigger trigger, CallEnd ending) {
        Objects.requireNonNull(trigger, "trigger");
        if (!canFire(trigger)) {
            throw new IllegalCallTransitionException(state, trigger);
        }
        CallState from = state;
        CallState to = TABLE.get(from).get(trigger);
        if (to == ENDING && from != ENDING) {
            pendingEnd = ending != null ? ending : defaultEnd(from, trigger);
        }
        if (to.isTerminal()) {
            if (from == ENDING) {
                end = pendingEnd;
            } else {
                end = ending != null ? ending : defaultEnd(from, trigger);
            }
        }
        state = to;
        return new CallTransition(from, to, trigger, to.isTerminal() ? Optional.of(end) : Optional.empty());
    }

    public CallTransition fire(CallTrigger trigger) {
        return fire(trigger, null);
    }

    /** The end chosen when the call entered {@code ENDING}, if it did. */
    public Optional<CallEnd> pendingEnd() {
        return Optional.ofNullable(pendingEnd);
    }

    private boolean directionAllows(CallTrigger trigger) {
        return switch (trigger) {
            case DIAL -> direction == CallDirection.OUTBOUND;
            case INCOMING -> direction == CallDirection.INBOUND;
            default -> true;
        };
    }

    private CallEnd defaultEnd(CallState from, CallTrigger trigger) {
        boolean answered = from == CONNECTED;
        return switch (trigger) {
            case LOCAL_HANGUP -> CallEnd.of(answered || from == CREATED || direction == CallDirection.INBOUND
                    ? EndReason.LOCAL_HANGUP : EndReason.CANCELLED);
            case REMOTE_HANGUP -> CallEnd.of(EndReason.REMOTE_HANGUP);
            case REJECTED -> CallEnd.of(EndReason.REJECTED);
            case TIMEOUT -> CallEnd.of(answered ? EndReason.MAX_DURATION : EndReason.NO_ANSWER);
            case FAILURE -> CallEnd.of(EndReason.NETWORK_ERROR);
            default -> CallEnd.of(EndReason.INTERNAL_ERROR);
        };
    }

    private static Map<CallState, Map<CallTrigger, CallState>> buildTable() {
        Map<CallState, Map<CallTrigger, CallState>> table = new EnumMap<>(CallState.class);
        for (CallState s : CallState.values()) {
            table.put(s, new EnumMap<>(CallTrigger.class));
        }
        table.get(CREATED).put(CallTrigger.DIAL, DIALING);
        table.get(CREATED).put(CallTrigger.INCOMING, RINGING);
        table.get(CREATED).put(CallTrigger.FAILURE, FAILED);
        table.get(CREATED).put(CallTrigger.LOCAL_HANGUP, ENDED);

        table.get(DIALING).put(CallTrigger.RINGING, RINGING);
        table.get(DIALING).put(CallTrigger.ANSWERED, CONNECTED);
        table.get(DIALING).put(CallTrigger.LOCAL_HANGUP, ENDING);
        table.get(DIALING).put(CallTrigger.REJECTED, ENDED);
        table.get(DIALING).put(CallTrigger.TIMEOUT, ENDING);
        table.get(DIALING).put(CallTrigger.FAILURE, FAILED);

        table.get(RINGING).put(CallTrigger.RINGING, RINGING);
        table.get(RINGING).put(CallTrigger.ANSWERED, CONNECTED);
        table.get(RINGING).put(CallTrigger.LOCAL_HANGUP, ENDING);
        table.get(RINGING).put(CallTrigger.REMOTE_HANGUP, ENDED);
        table.get(RINGING).put(CallTrigger.REJECTED, ENDED);
        table.get(RINGING).put(CallTrigger.TIMEOUT, ENDING);
        table.get(RINGING).put(CallTrigger.FAILURE, FAILED);

        table.get(CONNECTED).put(CallTrigger.LOCAL_HANGUP, ENDING);
        table.get(CONNECTED).put(CallTrigger.REMOTE_HANGUP, ENDED);
        table.get(CONNECTED).put(CallTrigger.TIMEOUT, ENDING);
        table.get(CONNECTED).put(CallTrigger.FAILURE, FAILED);

        // While ending, late signalling is absorbed: a 200 that crossed our CANCEL is answered
        // with ACK and BYE by the runtime, and the call still ends.
        table.get(ENDING).put(CallTrigger.ANSWERED, ENDING);
        table.get(ENDING).put(CallTrigger.RINGING, ENDING);
        table.get(ENDING).put(CallTrigger.TERMINATED, ENDED);
        table.get(ENDING).put(CallTrigger.REJECTED, ENDED);
        table.get(ENDING).put(CallTrigger.REMOTE_HANGUP, ENDED);
        table.get(ENDING).put(CallTrigger.TIMEOUT, ENDED);
        table.get(ENDING).put(CallTrigger.FAILURE, ENDED);

        Map<CallState, Map<CallTrigger, CallState>> frozen = new EnumMap<>(CallState.class);
        table.forEach((k, v) -> frozen.put(k, Collections.unmodifiableMap(v)));
        return Collections.unmodifiableMap(frozen);
    }
}
