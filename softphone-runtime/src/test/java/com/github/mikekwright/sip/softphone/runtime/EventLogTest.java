package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.core.event.CallEventListener;
import com.github.mikekwright.sip.softphone.core.event.SpeechActivity;
import com.github.mikekwright.sip.softphone.core.event.Subscription;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** WD-SIP-18: ordered delivery, bounded history, and drop-and-notify backpressure. */
class EventLogTest {
    private final CallId id = CallId.of("call-test");
    private final ArrayDeque<Runnable> deliveries = new ArrayDeque<>();
    private final Executor manual = deliveries::add;

    private CallEvent event(long seq) {
        return new SpeechActivity(id, seq, Instant.EPOCH, seq % 2 == 1);
    }

    private void deliver() {
        Runnable r;
        while ((r = deliveries.poll()) != null) {
            r.run();
        }
    }

    @Test
    void deliversInOrderAndKeepsBoundedHistory() {
        EventLog log = new EventLog(3, 100, manual);
        List<Long> seen = new ArrayList<>();
        log.subscribe(e -> seen.add(e.sequence()));
        for (long i = 1; i <= 5; i++) {
            log.publish(event(i));
        }
        deliver();
        assertThat(seen).containsExactly(1L, 2L, 3L, 4L, 5L);
        assertThat(log.after(0)).extracting(CallEvent::sequence).containsExactly(3L, 4L, 5L);
        assertThat(log.after(4)).extracting(CallEvent::sequence).containsExactly(5L);
        assertThatThrownBy(() -> log.publish(event(9))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void slowSubscriberIsToldWhatItMissed() {
        EventLog log = new EventLog(100, 2, manual);
        List<String> seen = new ArrayList<>();
        log.subscribe(new CallEventListener() {
            @Override
            public void onEvent(CallEvent e) {
                seen.add("e" + e.sequence());
            }

            @Override
            public void onLagged(long from, long to) {
                seen.add("lag " + from + "-" + to);
            }
        });
        for (long i = 1; i <= 5; i++) {
            log.publish(event(i));
        }
        deliver();
        log.publish(event(6));
        deliver();
        assertThat(seen).containsExactly("e1", "e2", "lag 3-5", "e6");
    }

    @Test
    void closedSubscriptionsStopReceiving() {
        EventLog log = new EventLog(10, 10, manual);
        List<Long> seen = new ArrayList<>();
        Subscription s = log.subscribe(e -> seen.add(e.sequence()));
        log.publish(event(1));
        deliver();
        s.close();
        log.publish(event(2));
        deliver();
        assertThat(seen).containsExactly(1L);
        assertThat(s.isActive()).isFalse();
    }
}
