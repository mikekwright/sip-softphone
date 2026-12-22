package com.github.mikekwright.sip.softphone.core.call;

/** Why a call reached a terminal state. */
public enum EndReason {
    LOCAL_HANGUP,
    REMOTE_HANGUP,
    /** Local hang-up before the call was answered. */
    CANCELLED,
    /** Remote party was busy (486, 600). */
    BUSY,
    /** Remote party or network declined the call (other 3xx-6xx). */
    REJECTED,
    /** Nobody answered within the ring timeout. */
    NO_ANSWER,
    /** The call exceeded the configured maximum duration. */
    MAX_DURATION,
    /** Authentication with the provider failed. */
    AUTH_FAILED,
    /** Transport or transaction failure. */
    NETWORK_ERROR,
    /** The softphone was shut down while the call was active. */
    SHUTDOWN,
    /** An unexpected internal error. */
    INTERNAL_ERROR
}
