package com.github.mikekwright.sip.softphone.runtime;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executor;

/**
 * The single thread a call session runs on (spec 003). Every state change, timer and media
 * callback of one session happens on its executor, so session code needs no locks. Production
 * uses a Netty event loop ({@link NettySessionExecutor}); tests use virtual time.
 */
public interface SessionExecutor extends Executor {

    /** Runs a task once after a delay. */
    Timer schedule(Runnable task, Duration delay);

    /** Runs a task repeatedly at a fixed rate, first after {@code period}. */
    Timer scheduleAtFixedRate(Runnable task, Duration period);

    /** True when the calling thread is this executor's thread. */
    boolean inExecutor();

    /** Current time on this executor's clock. */
    Instant now();

    /** Monotonic time in nanoseconds on this executor's clock. */
    long nanoTime();

    /** A cancellable scheduled task. Cancelling twice, or after it ran, is harmless. */
    interface Timer {
        void cancel();
    }

    /** Runs {@code task} now when already on the executor, otherwise queues it. */
    default void run(Runnable task) {
        if (inExecutor()) {
            task.run();
        } else {
            execute(task);
        }
    }
}
