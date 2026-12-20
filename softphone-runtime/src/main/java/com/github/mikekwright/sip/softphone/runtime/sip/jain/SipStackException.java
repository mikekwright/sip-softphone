package com.github.mikekwright.sip.softphone.runtime.sip.jain;

import com.github.mikekwright.sip.softphone.core.SoftphoneException;

/** A JAIN SIP call failed. Unchecked: replaces the legacy checked {@code JainWrappedException}. */
public class SipStackException extends SoftphoneException {
    private static final long serialVersionUID = 1L;

    public SipStackException(String message, Throwable cause) {
        super(message, cause);
    }
}
