package com.github.mikekwright.sip.softphone.core.call;

/** How a new text injection relates to playback already in progress (spec 007). */
public enum InjectionMode {
    /** Play after everything already queued. */
    QUEUE,
    /** Stop current playback, drop the queue, and play this now. */
    INTERRUPT
}
