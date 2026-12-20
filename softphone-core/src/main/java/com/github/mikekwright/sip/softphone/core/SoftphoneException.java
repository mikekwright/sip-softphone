package com.github.mikekwright.sip.softphone.core;

/** Base unchecked exception for the shared API. */
public class SoftphoneException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public SoftphoneException(String message) {
        super(message);
    }

    public SoftphoneException(String message, Throwable cause) {
        super(message, cause);
    }
}
