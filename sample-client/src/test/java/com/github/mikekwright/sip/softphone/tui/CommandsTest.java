package com.github.mikekwright.sip.softphone.tui;

import com.github.mikekwright.sip.softphone.core.call.CallState;
import com.github.mikekwright.sip.softphone.testkit.LoopbackSoftphone;
import com.github.mikekwright.sip.softphone.testkit.SipTestPeer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** WD-SIP-32 (spec 012): the TUI command language against the loopback line, without a terminal. */
class CommandsTest {
    private LoopbackSoftphone phone;
    private Commands commands;
    private final List<String> output = new CopyOnWriteArrayList<>();
    private final List<String> events = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() {
        phone = LoopbackSoftphone.start(LoopbackSoftphone.defaultConfig());
        commands = new Commands(phone, new Console() {
            @Override
            public void println(String line) {
                output.add(line);
            }

            @Override
            public void event(String line) {
                events.add(line);
            }
        });
    }

    @AfterEach
    void tearDown() {
        commands.close();
        phone.close();
    }

    @Test
    void callSpeakListenPressDigitsAndHangUp() throws Exception {
        assertThat(commands.prompt()).isEqualTo("softphone> ");
        assertThat(commands.execute("call echo")).isTrue();
        await(() -> commands.current().map(c -> c.state() == CallState.CONNECTED).orElse(false));
        assertThat(commands.prompt()).endsWith(" connected> ");
        await(() -> events.stream().anyMatch(e -> e.contains("audio connected (PCMU)") || e.contains("audio connected")));

        commands.execute("listen 1");
        await(() -> events.stream().anyMatch(e -> e.contains("heard (silence): \"" + LoopbackSoftphone.GREETING + "\"")));

        commands.execute("listen 1");
        commands.execute("say hello from the terminal");
        await(() -> events.stream().anyMatch(e -> e.contains("speech completed: \"hello from the terminal\"")));
        await(() -> events.stream().anyMatch(e -> e.contains("heard (silence): \"hello from the terminal\"")));

        commands.execute("dtmf 1 2 #");
        await(() -> events.stream().anyMatch(e -> e.endsWith("sent DTMF 12#")));

        commands.execute("status");
        assertThat(output).anyMatch(l -> l.startsWith("Profile loopback"));
        assertThat(output).anyMatch(l -> l.contains("RTP sent") && l.contains("DTMF sent 3"));

        commands.execute("calls");
        assertThat(output).anyMatch(l -> l.startsWith("*1. call-") && l.contains("connected"));

        commands.execute("hangup");
        await(() -> events.stream().anyMatch(e -> e.contains("ended (local hangup)")));
        await(() -> commands.current().isEmpty());
        assertThat(commands.prompt()).isEqualTo("softphone> ");
    }

    @Test
    void incomingCallIsAnnouncedAndAnswered() throws Exception {
        SipTestPeer.PeerCall remote = phone.peer().call("sip:softphone@127.0.0.1:" + phone.runtime().sipPort());
        await(() -> events.stream().anyMatch(e -> e.startsWith("Incoming call from")));
        commands.execute("answer");
        phone.peer().await(remote.answered(), Duration.ofSeconds(5));
        await(() -> commands.current().map(c -> c.state() == CallState.CONNECTED).orElse(false));
        remote.hangup();
        await(() -> events.stream().anyMatch(e -> e.contains("ended (remote hangup)")));
    }

    @Test
    void mistakesGetHelpfulMessagesAndQuitStops() {
        commands.execute("say hi");
        assertThat(output.getLast()).isEqualTo("Error: no current call; start one with 'call <destination>'");
        commands.execute("frobnicate");
        assertThat(output.getLast()).contains("Unknown command 'frobnicate'");
        commands.execute("call");
        assertThat(output.getLast()).contains("usage: call");
        commands.execute("dtmf xyz");
        assertThat(output.getLast()).contains("usage: dtmf");
        commands.execute("use 4");
        assertThat(output.getLast()).contains("no call number 4");
        commands.execute("answer");
        assertThat(output.getLast()).contains("no incoming call is ringing");
        commands.execute("help");
        assertThat(output.getLast()).contains("listen [silence-seconds]");
        assertThat(commands.execute("quit")).isFalse();
    }

    private static void await(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not met in 20 s");
            }
            Thread.sleep(50);
        }
    }
}
