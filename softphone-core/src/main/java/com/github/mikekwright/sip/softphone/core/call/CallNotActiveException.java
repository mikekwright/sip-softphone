package com.github.mikekwright.sip.softphone.core.call;

import com.github.mikekwright.sip.softphone.core.SoftphoneException;

/** A command needs the call in another state, for example connected. */
public class CallNotActiveException extends SoftphoneException {
    private static final long serialVersionUID = 1L;

    public CallNotActiveException(CallId id, CallState state, String action) {
        super("cannot " + action + ": call " + id + " is " + state);
    }
}
