package com.github.mikekwright.sip.softphone.testkit;

import com.github.mikekwright.sip.softphone.runtime.SessionExecutor;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.PriorityQueue;

/**
 * A {@link SessionExecutor} on virtual time for deterministic tests (spec 014): nothing runs until
 * the test calls {@link #runPending()} or {@link #advance(Duration)}, and time only moves when
 * advanced, so a 3 second silence test takes microseconds. Single threaded: call it from the test
 * thread only.
 */
public final class VirtualTimeExecutor implements SessionExecutor {
    private final ArrayDeque<Runnable> ready = new ArrayDeque<>();
    private final PriorityQueue<Scheduled> timers = new PriorityQueue<>();
    private final Instant epoch = Instant.parse("2026-01-01T00:00:00Z");
    private long nowNanos;
    private long counter;
    private boolean running;

    private final class Scheduled implements Comparable<Scheduled>, Timer {
        long due;
        long order = counter++;
        final Runnable task;
        final long period;
        boolean cancelled;

        Scheduled(long due, Runnable task, long period) {
            this.due = due;
            this.task = task;
            this.period = period;
        }

        @Override
        public int compareTo(Scheduled o) {
            int c = Long.compare(due, o.due);
            return c != 0 ? c : Long.compare(order, o.order);
        }

        @Override
        public void cancel() {
            cancelled = true;
        }
    }

    @Override
    public void execute(Runnable command) {
        ready.add(command);
    }

    @Override
    public Timer schedule(Runnable task, Duration delay) {
        Scheduled s = new Scheduled(nowNanos + Math.max(0, delay.toNanos()), task, 0);
        timers.add(s);
        return s;
    }

    @Override
    public Timer scheduleAtFixedRate(Runnable task, Duration period) {
        Scheduled s = new Scheduled(nowNanos + period.toNanos(), task, period.toNanos());
        timers.add(s);
        return s;
    }

    @Override
    public boolean inExecutor() {
        return running;
    }

    @Override
    public Instant now() {
        return epoch.plusNanos(nowNanos);
    }

    @Override
    public long nanoTime() {
        return nowNanos;
    }

    /** Runs every queued task, including tasks they queue. */
    public void runPending() {
        running = true;
        try {
            Runnable r;
            while ((r = ready.poll()) != null) {
                r.run();
            }
        } finally {
            running = false;
        }
    }

    /** Moves time forward, running due timers in order and queued tasks after each. */
    public void advance(Duration d) {
        long target = nowNanos + d.toNanos();
        runPending();
        while (true) {
            Scheduled next = timers.peek();
            if (next == null || next.due > target) {
                break;
            }
            timers.poll();
            if (next.cancelled) {
                continue;
            }
            nowNanos = next.due;
            running = true;
            try {
                next.task.run();
            } finally {
                running = false;
            }
            if (next.period > 0 && !next.cancelled) {
                next.due += next.period;
                next.order = counter++;
                timers.add(next);
            }
            runPending();
        }
        nowNanos = target;
        runPending();
    }
}
