package com.github.mikekwright.sip.softphone.tui;

/** Where the TUI writes. The JLine implementation prints events above the prompt; tests record lines. */
interface Console {
    /** A direct answer to the command just typed. */
    void println(String line);

    /** Something that happened on its own (a call event), printed without disturbing the line being typed. */
    void event(String line);
}
