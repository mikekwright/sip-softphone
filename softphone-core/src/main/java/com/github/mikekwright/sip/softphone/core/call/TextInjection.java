package com.github.mikekwright.sip.softphone.core.call;

import java.util.concurrent.CompletableFuture;

/** Handle for a submitted text injection. */
public interface TextInjection {
    InjectionId id();

    /** Status right now. */
    InjectionStatus status();

    /** Completes with the final status: COMPLETED, INTERRUPTED or FAILED. Never completes exceptionally. */
    CompletableFuture<InjectionStatus> completion();
}
