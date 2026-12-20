package com.github.mikekwright.sip.softphone.runtime.config;

import java.util.Locale;

/** Runtime profiles (spec 016). */
public enum Profile {
    /**
     * No SIP account: an in-process peer answers every call, echoes audio, and fake speech
     * backends produce text. For trying the TUI and the MCP server and for demos.
     */
    LOOPBACK,
    /** Real SIP with developer conveniences: the password may come from the config file. */
    DEV,
    /** Real SIP, strict: secrets only from the environment or a password file, SIP trace off by default. */
    PROD;

    public static Profile parse(String value) {
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown profile '" + value + "', use loopback, dev or prod");
        }
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
