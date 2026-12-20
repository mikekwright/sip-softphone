package com.github.mikekwright.sip.softphone.runtime.sip;

import com.github.mikekwright.sip.softphone.core.RegistrationStatus;
import com.github.mikekwright.sip.softphone.core.call.CallId;

import java.util.Optional;

/** Adapter-level events (spec 004). */
public interface SipAdapterListener {

    /**
     * A new INVITE arrived. Return the listener for the call to accept it for ringing, or empty
     * to reject it with 486 Busy Here. The adapter sends 180 Ringing after this returns.
     *
     * @param from     the caller as a SIP URI, with display name when present
     * @param sdpOffer the offer, or empty when the INVITE had no body (offer in the 200 is not supported)
     */
    Optional<SipCallListener> onIncomingCall(CallId id, String from, Optional<String> sdpOffer);

    void onRegistration(RegistrationStatus status);
}
