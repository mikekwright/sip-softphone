package com.github.mikekwright.sip.softphone.core.event;

/** Handle for a listener registration. Closing it stops delivery. Idempotent. */
public interface Subscription extends AutoCloseable {
    @Override
    void close();

    boolean isActive();
}
