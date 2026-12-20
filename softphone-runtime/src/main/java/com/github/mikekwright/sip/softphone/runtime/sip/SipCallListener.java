package com.github.mikekwright.sip.softphone.runtime.sip;

import java.util.Optional;

/** Signalling events of one call, from the adapter to the runtime (spec 004). */
public interface SipCallListener {

    /** 180 or 183 for an outbound call, with early SDP if the response carried a body. */
    void onProgress(int status, Optional<String> sdp);

    /** Outbound call answered (2xx, ACK already sent), with the remote SDP answer. */
    void onAnswered(String sdpAnswer);

    /** Final 3xx-6xx response to our INVITE, after authentication retries are exhausted. */
    void onRejected(int status, String reasonPhrase);

    /** The remote party sent BYE, or CANCEL for an inbound call that was still ringing. */
    void onRemoteHangup();

    /** Our hang-up finished: BYE answered or timed out, or a decline was sent. */
    void onTerminated();

    /** Transport error or transaction timeout. */
    void onFailure(String detail);
}
