package com.github.mikekwright.sip.softphone.mcp;

/** What a running tool call can do besides return: report progress and react to cancellation (spec 009). */
interface ToolContext {
    /** Sends {@code notifications/progress} when the client asked for it; otherwise does nothing. */
    void progress(String message);

    /** Runs {@code action} if the client cancels this request; runs it at once if already cancelled. */
    void onCancel(Runnable action);

    boolean cancelled();

    ToolContext NONE = new ToolContext() {
        @Override
        public void progress(String message) {
        }

        @Override
        public void onCancel(Runnable action) {
        }

        @Override
        public boolean cancelled() {
            return false;
        }
    };
}
