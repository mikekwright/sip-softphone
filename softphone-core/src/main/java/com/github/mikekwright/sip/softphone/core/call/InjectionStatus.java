package com.github.mikekwright.sip.softphone.core.call;

/** Lifecycle of a text injection (spec 007). The last three are final. */
public enum InjectionStatus {
    /** Accepted and waiting behind earlier injections. */
    QUEUED,
    /** Being synthesised and played into the call. */
    PLAYING,
    /** Played to the end. */
    COMPLETED,
    /** Stopped early: an INTERRUPT injection replaced it, the remote party barged in, or the call ended. */
    INTERRUPTED,
    /** Synthesis or playback failed. */
    FAILED;

    public boolean isFinal() {
        return this == COMPLETED || this == INTERRUPTED || this == FAILED;
    }
}
