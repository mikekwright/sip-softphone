package com.github.mikekwright.sip.softphone.core.transcript;

/** How a listen operation finished (spec 010). */
public enum ListenOutcome {
    /** The remote party spoke and then was silent for the configured silence period. */
    SILENCE,
    /** Nobody spoke within the no-speech timeout. */
    NO_SPEECH,
    /** The maximum listen duration was reached while the remote party was still talking. */
    MAX_DURATION,
    /** The caller cancelled the listen. The call is unaffected. */
    CANCELLED,
    /** The call ended during the listen. */
    CALL_ENDED,
    /** The listen was superseded by a newer listen on the same call. */
    SUPERSEDED
}
