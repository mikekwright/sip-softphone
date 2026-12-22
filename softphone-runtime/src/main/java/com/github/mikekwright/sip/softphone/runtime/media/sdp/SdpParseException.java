package com.github.mikekwright.sip.softphone.runtime.media.sdp;

/** The text is not a session description we can use. */
public class SdpParseException extends IllegalArgumentException {
    private static final long serialVersionUID = 1L;

    public SdpParseException(String message) {
        super(message);
    }
}
