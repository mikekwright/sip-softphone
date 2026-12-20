package com.github.mikekwright.sip.softphone.core.call;

/** Call lifecycle states (spec 011). {@link #ENDED} and {@link #FAILED} are terminal. */
public enum CallState {
    /** The session exists; nothing has been sent or received yet. */
    CREATED,
    /** Outbound: the INVITE is out and no ringing indication has arrived. */
    DIALING,
    /** Outbound: the remote side is alerting (180/183). Inbound: we are alerting the local user. */
    RINGING,
    /** The call is answered and media may flow. */
    CONNECTED,
    /** Local teardown is in progress (CANCEL or BYE sent, waiting for the transaction to finish). */
    ENDING,
    /** The call finished normally or was cancelled, rejected or not answered. Terminal. */
    ENDED,
    /** The call could not be set up or was lost through an error. Terminal. */
    FAILED;

    public boolean isTerminal() {
        return this == ENDED || this == FAILED;
    }

    /** True while media may be flowing. */
    public boolean isConnected() {
        return this == CONNECTED;
    }
}
