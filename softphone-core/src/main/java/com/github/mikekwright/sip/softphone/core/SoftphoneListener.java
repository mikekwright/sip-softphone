package com.github.mikekwright.sip.softphone.core;

import com.github.mikekwright.sip.softphone.core.call.CallSession;

/** Receives softphone-level events. Callbacks run on a delivery thread, never on the runtime loop. */
public interface SoftphoneListener {

    /** A remote party is calling. The session is in {@code RINGING} with direction {@code INBOUND}. */
    default void onIncomingCall(CallSession session) {
    }

    /** The account's registration changed. */
    default void onRegistration(RegistrationStatus status) {
    }
}
