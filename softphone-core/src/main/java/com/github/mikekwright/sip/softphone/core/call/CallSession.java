package com.github.mikekwright.sip.softphone.core.call;

import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.core.event.CallEventListener;
import com.github.mikekwright.sip.softphone.core.event.Subscription;
import com.github.mikekwright.sip.softphone.core.transcript.ListenOptions;
import com.github.mikekwright.sip.softphone.core.transcript.ListenResult;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * One call (spec 002). All commands are asynchronous and safe to call from any thread. Commands
 * that need a connected call fail their future with {@link CallNotActiveException} otherwise.
 */
public interface CallSession {
    CallId id();

    CallDirection direction();

    /** The remote party as dialled or as presented in the From header. */
    String remoteParty();

    Instant createdAt();

    CallState state();

    /** Present once the call is terminal. */
    Optional<CallEnd> end();

    /** Completes when the call reaches a terminal state. Never completes exceptionally. */
    CompletableFuture<CallEnd> ended();

    /** Completes when the call is connected, or exceptionally with {@link CallNotActiveException} if it ends first. */
    CompletableFuture<Void> connected();

    /** Answers an inbound ringing call. */
    CompletableFuture<Void> answer();

    /**
     * Ends the call: CANCEL before answer, BYE after, a decline for an inbound ringing call.
     * Completes when the call is terminal. Idempotent.
     */
    CompletableFuture<CallEnd> hangup();

    /**
     * Listens to the remote party until they stop talking for {@link ListenOptions#silence()}
     * (spec 010). Cancelling the returned future cancels the listen, not the call. Starting a new
     * listen supersedes one in progress.
     */
    CompletableFuture<ListenResult> listen(ListenOptions options);

    /** Speaks text into the call (spec 007). */
    TextInjection sendText(TextInjectionRequest request);

    /** Sends DTMF digits as RFC 4733 telephone events. Completes when the last digit is sent. */
    CompletableFuture<Void> sendDtmf(String digits);

    /**
     * Subscribes to this call's events. Delivery starts with events after the current sequence;
     * use {@link #history(long)} first to replay earlier ones.
     */
    Subscription subscribe(CallEventListener listener);

    /** Retained events with a sequence greater than {@code afterSequence}, oldest first. */
    List<CallEvent> history(long afterSequence);

    /** Sequence number of the newest event, or 0 when there is none. */
    long lastSequence();
}
