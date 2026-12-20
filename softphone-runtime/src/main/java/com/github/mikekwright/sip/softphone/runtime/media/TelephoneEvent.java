package com.github.mikekwright.sip.softphone.runtime.media;

/**
 * RFC 4733 telephone-event payload: event code, end bit, volume and duration in timestamp units.
 */
public record TelephoneEvent(int event, boolean end, int volume, int duration) {
    private static final String DIGITS = "0123456789*#ABCD";

    public TelephoneEvent {
        if (event < 0 || event > 255) {
            throw new IllegalArgumentException("event out of range");
        }
        if (volume < 0 || volume > 63) {
            throw new IllegalArgumentException("volume out of range");
        }
        if (duration < 0 || duration > 0xFFFF) {
            throw new IllegalArgumentException("duration out of range");
        }
    }

    public static int eventFor(char digit) {
        int i = DIGITS.indexOf(Character.toUpperCase(digit));
        if (i < 0) {
            throw new IllegalArgumentException("not a DTMF digit: " + digit);
        }
        return i;
    }

    public static boolean isDigit(char c) {
        return DIGITS.indexOf(Character.toUpperCase(c)) >= 0;
    }

    /** The digit for this event, or '?' for non-DTMF events. */
    public char digit() {
        return event < DIGITS.length() ? DIGITS.charAt(event) : '?';
    }

    public byte[] encode() {
        return new byte[]{(byte) event, (byte) ((end ? 0x80 : 0) | volume), (byte) (duration >> 8), (byte) duration};
    }

    public static TelephoneEvent decode(byte[] payload) {
        if (payload.length < 4) {
            return null;
        }
        return new TelephoneEvent(payload[0] & 0xFF, (payload[1] & 0x80) != 0, payload[1] & 0x3F,
                ((payload[2] & 0xFF) << 8) | (payload[3] & 0xFF));
    }
}
