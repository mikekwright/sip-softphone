package com.github.mikekwright.sip.softphone.core.call;

/** Inputs to the call state machine (spec 011). Each is produced by the runtime or a command. */
public enum CallTrigger {
    /** Outbound INVITE sent. */
    DIAL,
    /** Inbound INVITE received and accepted for alerting. */
    INCOMING,
    /** 180 Ringing or 183 Session Progress received. */
    RINGING,
    /** 2xx to the INVITE (outbound) or local answer sent (inbound). */
    ANSWERED,
    /** A local hang-up command: CANCEL before answer, BYE after, or 486/603 for inbound. */
    LOCAL_HANGUP,
    /** BYE or CANCEL received from the remote party. */
    REMOTE_HANGUP,
    /** A final 3xx-6xx response to the INVITE. */
    REJECTED,
    /** The ring timeout or the maximum call duration expired. */
    TIMEOUT,
    /** Transport failure, transaction timeout, or an internal error. */
    FAILURE,
    /** The local teardown transaction completed. */
    TERMINATED
}
