package com.github.mikekwright.sip.softphone.core;

import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.event.Subscription;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The shared softphone contract (spec 002). One instance owns one SIP account and any number of
 * call sessions. Implementations are thread safe.
 */
public interface Softphone extends AutoCloseable {

    /**
     * Starts an outbound call. Returns as soon as the session exists; follow its progress through
     * {@link CallSession#subscribe} or {@link CallSession#history}.
     */
    CallSession startCall(CallRequest request);

    /** Looks up a call that this softphone still tracks, including ended calls kept for history. */
    Optional<CallSession> findCall(CallId id);

    /** Calls that have not reached a terminal state, oldest first. */
    List<CallSession> activeCalls();

    /** Current registration state of the account. */
    RegistrationStatus registration();

    /** Re-registers now (or registers for the first time). Completes when the registrar answers. */
    CompletableFuture<RegistrationStatus> register();

    /** Subscribes to softphone-level events: registration changes and incoming calls. */
    Subscription subscribe(SoftphoneListener listener);

    /** Hangs up every active call, unregisters and releases all sockets. Idempotent. */
    @Override
    void close();
}
