package com.github.mikekwright.sip.softphone.mcp;

/** A tool call that cannot be done as asked; reported to the client as a tool error, not a protocol error. */
final class ToolException extends RuntimeException {
    ToolException(String message) {
        super(message);
    }
}
