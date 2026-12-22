package com.github.mikekwright.sip.softphone.runtime.sip;

import com.github.mikekwright.sip.softphone.core.RegistrationStatus;
import com.github.mikekwright.sip.softphone.core.call.CallId;

import java.util.concurrent.CompletableFuture;

/**
 * SIP signalling for the runtime (spec 004). Implementations are thread safe. Listener callbacks
 * arrive on signalling threads and must only hand work to the owning session's executor.
 */
public interface SipAdapter extends AutoCloseable {

    /** Binds the listening point and starts receiving requests. */
    void start(SipAdapterListener listener);

    /** The address in our Via and Contact headers. */
    String localAddress();

    /** The bound SIP port. */
    int localPort();

    /**
     * Sends an INVITE with {@code sdpOffer}. {@code destination} is a full {@code sip:} URI or a
     * user part that is completed with the account domain.
     */
    void invite(CallId id, String destination, String sdpOffer, SipCallListener listener);

    /** Sends a 200 OK with {@code sdpAnswer} to a ringing inbound call. */
    void answer(CallId id, String sdpAnswer);

    /**
     * Ends a call in whatever way its signalling state requires: CANCEL before a final response,
     * BYE in a confirmed dialog, 603 Decline for an unanswered inbound call. The listener's
     * {@link SipCallListener#onTerminated()} or a final response follows. Unknown ids are ignored.
     */
    void hangup(CallId id);

    /** Sends REGISTER now. Completes when the registrar gives a final answer. */
    CompletableFuture<RegistrationStatus> register();

    RegistrationStatus registration();

    /** Unregisters (best effort, bounded wait), tears down remaining dialogs and releases the stack. */
    @Override
    void close();
}
