package com.github.mikekwright.sip.softphone.core.call;

import com.github.mikekwright.sip.softphone.core.SoftphoneException;

/** Thrown when a trigger is not allowed in the current call state (spec 011). */
public class IllegalCallTransitionException extends SoftphoneException {
    private static final long serialVersionUID = 1L;
    private final CallState state;
    private final CallTrigger trigger;

    public IllegalCallTransitionException(CallState state, CallTrigger trigger) {
        super("trigger " + trigger + " is not allowed in state " + state);
        this.state = state;
        this.trigger = trigger;
    }

    public CallState state() {
        return state;
    }

    public CallTrigger trigger() {
        return trigger;
    }
}
