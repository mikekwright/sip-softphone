package com.github.mikekwright.sip.softphone.core.event;

/**
 * Receives the events of one call. Callbacks for one subscription are serialised and arrive in
 * sequence order on a delivery thread owned by the runtime, never on the call's event loop, so a
 * slow listener cannot stall the call.
 */
@FunctionalInterface
public interface CallEventListener {
    void onEvent(CallEvent event);

    /**
     * The subscription's buffer overflowed and events {@code fromSequence} to {@code toSequence}
     * (inclusive) were dropped for this listener. Use the session history to catch up.
     */
    default void onLagged(long fromSequence, long toSequence) {
    }
}
