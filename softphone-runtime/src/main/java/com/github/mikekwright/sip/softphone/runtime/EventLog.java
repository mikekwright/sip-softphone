package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.core.event.CallEventListener;
import com.github.mikekwright.sip.softphone.core.event.Subscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

/**
 * Ordered event history and fan-out for one call (spec 003). Publishing never blocks: each
 * subscriber has a bounded queue drained on the delivery executor. When a queue is full, new
 * events are dropped for that subscriber only and it is told the dropped range before delivery
 * resumes (backpressure policy: drop and notify, the history allows catching up).
 */
public final class EventLog {
    private static final Logger log = LoggerFactory.getLogger(EventLog.class);

    private final int historyCapacity;
    private final int subscriberCapacity;
    private final Executor delivery;
    private final ArrayDeque<CallEvent> history = new ArrayDeque<>();
    private final List<Subscriber> subscribers = new CopyOnWriteArrayList<>();
    private long lastSequence;

    private final java.util.concurrent.atomic.AtomicLong droppedEvents = new java.util.concurrent.atomic.AtomicLong();

    /** Events dropped for slow subscribers since this log was created (spec 015). */
    public long droppedEvents() {
        return droppedEvents.get();
    }

    /** Subscribers that are still active. */
    public int subscriberCount() {
        return subscribers.size();
    }

    public EventLog(int historyCapacity, int subscriberCapacity, Executor delivery) {
        this.historyCapacity = historyCapacity;
        this.subscriberCapacity = subscriberCapacity;
        this.delivery = delivery;
    }

    /** The sequence number the next event must carry. */
    public synchronized long nextSequence() {
        return lastSequence + 1;
    }

    public synchronized long lastSequence() {
        return lastSequence;
    }

    /** Appends an event. Its sequence must be {@link #nextSequence()}. */
    public void publish(CallEvent event) {
        synchronized (this) {
            if (event.sequence() != lastSequence + 1) {
                throw new IllegalStateException("out of order event " + event.sequence() + " after " + lastSequence);
            }
            lastSequence = event.sequence();
            history.addLast(event);
            if (history.size() > historyCapacity) {
                history.removeFirst();
            }
        }
        for (Subscriber s : subscribers) {
            s.offer(event);
        }
    }

    public synchronized List<CallEvent> after(long sequence) {
        List<CallEvent> out = new ArrayList<>();
        for (CallEvent e : history) {
            if (e.sequence() > sequence) {
                out.add(e);
            }
        }
        return out;
    }

    public Subscription subscribe(CallEventListener listener) {
        Subscriber s = new Subscriber(listener);
        subscribers.add(s);
        return s;
    }

    /** Closes every subscription after the queued events are delivered. */
    public void closeAll() {
        for (Subscriber s : subscribers) {
            s.closeAfterDrain();
        }
    }

    private final class Subscriber implements Subscription {
        private final CallEventListener listener;
        private final ArrayDeque<Object> queue = new ArrayDeque<>();
        private boolean draining;
        private boolean active = true;
        private boolean closeWhenDrained;
        private long droppedFrom = -1;
        private long droppedTo = -1;

        Subscriber(CallEventListener listener) {
            this.listener = listener;
        }

        void offer(CallEvent event) {
            synchronized (this) {
                if (!active) {
                    return;
                }
                if (queue.size() >= subscriberCapacity) {
                    if (droppedFrom < 0) {
                        droppedFrom = event.sequence();
                    }
                    droppedTo = event.sequence();
                    droppedEvents.incrementAndGet();
                    return;
                }
                if (droppedFrom >= 0) {
                    queue.add(new long[]{droppedFrom, droppedTo});
                    droppedFrom = -1;
                }
                queue.add(event);
                if (draining) {
                    return;
                }
                draining = true;
            }
            delivery.execute(this::drain);
        }

        void closeAfterDrain() {
            synchronized (this) {
                closeWhenDrained = true;
                if (!draining) {
                    close();
                }
            }
        }

        private void drain() {
            while (true) {
                Object next;
                synchronized (this) {
                    next = active ? queue.poll() : null;
                    if (next == null) {
                        draining = false;
                        if (closeWhenDrained) {
                            close();
                        }
                        return;
                    }
                }
                try {
                    if (next instanceof long[] range) {
                        listener.onLagged(range[0], range[1]);
                    } else {
                        listener.onEvent((CallEvent) next);
                    }
                } catch (RuntimeException e) {
                    log.warn("event listener failed", e);
                }
            }
        }

        @Override
        public void close() {
            synchronized (this) {
                active = false;
                queue.clear();
            }
            subscribers.remove(this);
        }

        @Override
        public synchronized boolean isActive() {
            return active;
        }
    }
}
