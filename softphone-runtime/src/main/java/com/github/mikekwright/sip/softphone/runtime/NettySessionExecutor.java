package com.github.mikekwright.sip.softphone.runtime;

import io.netty.channel.EventLoop;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

/** A {@link SessionExecutor} backed by one Netty event loop. */
public final class NettySessionExecutor implements SessionExecutor {
    private final EventLoop loop;

    public NettySessionExecutor(EventLoop loop) {
        this.loop = loop;
    }

    public EventLoop eventLoop() {
        return loop;
    }

    @Override
    public void execute(Runnable command) {
        loop.execute(command);
    }

    @Override
    public Timer schedule(Runnable task, Duration delay) {
        var future = loop.schedule(task, Math.max(0, delay.toNanos()), TimeUnit.NANOSECONDS);
        return () -> future.cancel(false);
    }

    @Override
    public Timer scheduleAtFixedRate(Runnable task, Duration period) {
        long nanos = period.toNanos();
        var future = loop.scheduleAtFixedRate(task, nanos, nanos, TimeUnit.NANOSECONDS);
        return () -> future.cancel(false);
    }

    @Override
    public boolean inExecutor() {
        return loop.inEventLoop();
    }

    @Override
    public Instant now() {
        return Instant.now();
    }

    @Override
    public long nanoTime() {
        return System.nanoTime();
    }
}
