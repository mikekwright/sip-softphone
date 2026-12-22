package com.github.mikekwright.sip.softphone.tui;

import com.github.mikekwright.sip.softphone.core.Softphone;
import com.github.mikekwright.sip.softphone.core.SoftphoneListener;
import com.github.mikekwright.sip.softphone.core.call.CallDirection;
import com.github.mikekwright.sip.softphone.core.call.CallEnd;
import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.call.InjectionMode;
import com.github.mikekwright.sip.softphone.core.call.TextInjectionRequest;
import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.core.event.CallStateChanged;
import com.github.mikekwright.sip.softphone.core.event.DtmfReceived;
import com.github.mikekwright.sip.softphone.core.event.ListenCompleted;
import com.github.mikekwright.sip.softphone.core.event.MediaStarted;
import com.github.mikekwright.sip.softphone.core.event.SpeechActivity;
import com.github.mikekwright.sip.softphone.core.event.Subscription;
import com.github.mikekwright.sip.softphone.core.event.TextInjectionEvent;
import com.github.mikekwright.sip.softphone.core.transcript.ListenOptions;
import com.github.mikekwright.sip.softphone.core.transcript.ListenResult;
import com.github.mikekwright.sip.softphone.core.transcript.TranscriptEvent;
import com.github.mikekwright.sip.softphone.runtime.CallDiagnostics;
import com.github.mikekwright.sip.softphone.runtime.RuntimeDiagnostics;
import com.github.mikekwright.sip.softphone.testkit.Softphones;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * The TUI's command language (spec 012), kept apart from JLine so it can be tested directly.
 * Commands never block on the network: calls, speech and listening run in the background and
 * report through {@link Console#event}.
 */
final class Commands implements AutoCloseable {
    static final List<String> NAMES = List.of("help", "call", "calls", "use", "answer", "say", "interrupt", "listen",
            "dtmf", "hangup", "status", "quit", "exit");

    private final Softphone phone;
    private final Console console;
    private final Map<CallId, Subscription> watching = new ConcurrentHashMap<>();
    private final Subscription incoming;
    private volatile CallSession current;
    private volatile CallSession lastIncoming;
    private final ListenOptions listenDefaults;
    private final Duration ringDefault;

    Commands(Softphone phone, Console console) {
        this.phone = phone;
        var config = Softphones.config(phone);
        this.listenDefaults = config.map(c -> c.calls().listen()).orElse(ListenOptions.defaults());
        this.ringDefault = config.map(c -> c.calls().ringTimeout()).orElse(CallRequest.DEFAULT_RING_TIMEOUT);
        this.console = console;
        this.incoming = phone.subscribe(new SoftphoneListener() {
            @Override
            public void onIncomingCall(CallSession session) {
                lastIncoming = session;
                watch(session);
                console.event("Incoming call from " + session.remoteParty() + " (" + session.id()
                        + "). Type 'answer' to pick up or 'hangup " + session.id() + "' to decline.");
            }
        });
    }

    /** The prompt, which shows the current call. */
    String prompt() {
        CallSession c = current;
        if (c == null) {
            return "softphone> ";
        }
        return c.id() + " " + c.state().name().toLowerCase(Locale.ROOT) + "> ";
    }

    Optional<CallSession> current() {
        return Optional.ofNullable(current);
    }

    /** Runs one command line. Returns false when the user asked to quit. */
    boolean execute(String line) {
        String trimmed = line.strip();
        if (trimmed.isEmpty()) {
            return true;
        }
        int space = trimmed.indexOf(' ');
        String verb = (space < 0 ? trimmed : trimmed.substring(0, space)).toLowerCase(Locale.ROOT);
        String rest = space < 0 ? "" : trimmed.substring(space + 1).strip();
        try {
            switch (verb) {
                case "help", "?" -> help();
                case "call", "dial" -> call(rest);
                case "calls" -> calls();
                case "use" -> use(rest);
                case "answer" -> answer(rest);
                case "say" -> say(rest, InjectionMode.QUEUE);
                case "interrupt" -> say(rest, InjectionMode.INTERRUPT);
                case "listen" -> listen(rest);
                case "dtmf" -> dtmf(rest);
                case "hangup", "bye" -> hangup(rest);
                case "status" -> status();
                case "quit", "exit" -> {
                    return false;
                }
                default -> console.println("Unknown command '" + verb + "'. Type 'help' for the list.");
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            console.println("Error: " + e.getMessage());
        }
        return true;
    }

    private void help() {
        console.println("""
                call <destination> [ring-seconds]  place a call (sip:bob@example.com, bob, or a number)
                calls                              list calls; * marks the current one
                use <call-id|number>               switch the current call
                answer [call-id]                   answer an incoming call
                say <text>                         speak text into the current call (queued)
                interrupt <text>                   stop current speech and say this instead
                listen [silence-seconds]           transcribe until the remote stops talking (default 3 s)
                dtmf <digits>                      press keypad digits: 0-9 * # A-D
                hangup [call-id]                   end the current (or given) call
                status                             account, registration and call diagnostics
                quit                               hang up everything and exit""");
    }

    private void call(String rest) {
        String[] parts = rest.split("\\s+");
        if (rest.isEmpty() || parts.length > 2) {
            throw new IllegalArgumentException("usage: call <destination> [ring-seconds]");
        }
        Duration ring = parts.length == 2 ? seconds(parts[1]) : ringDefault;
        CallSession call = phone.startCall(new CallRequest(parts[0], ring));
        current = call;
        watch(call);
        console.println("Calling " + parts[0] + " (" + call.id() + ")...");
    }

    private void calls() {
        List<CallSession> active = phone.activeCalls();
        if (active.isEmpty()) {
            console.println("No active calls.");
            return;
        }
        for (int i = 0; i < active.size(); i++) {
            CallSession c = active.get(i);
            console.println(String.format(Locale.ROOT, "%s%d. %s %-8s %-9s %s", c == current ? "*" : " ", i + 1,
                    c.id(), c.direction().name().toLowerCase(Locale.ROOT), c.state().name().toLowerCase(Locale.ROOT),
                    c.remoteParty()));
        }
    }

    private void use(String rest) {
        current = find(rest);
        console.println("Current call is " + current.id() + ".");
    }

    private void answer(String rest) {
        CallSession call = rest.isEmpty() ? Optional.ofNullable(lastIncoming)
                .filter(c -> !c.state().isTerminal())
                .orElseThrow(() -> new IllegalStateException("no incoming call is ringing")) : find(rest);
        if (call.direction() != CallDirection.INBOUND) {
            throw new IllegalStateException(call.id() + " is an outbound call");
        }
        current = call;
        call.answer().whenComplete((v, e) -> {
            if (e != null) {
                console.event(call.id() + ": could not answer: " + rootMessage(e));
            }
        });
        console.println("Answering " + call.id() + "...");
    }

    private void say(String text, InjectionMode mode) {
        if (text.isEmpty()) {
            throw new IllegalArgumentException("usage: say <text>");
        }
        CallSession call = requireCurrent();
        call.sendText(new TextInjectionRequest(text, mode, false));
    }

    private void listen(String rest) {
        CallSession call = requireCurrent();
        ListenOptions options = listenDefaults;
        if (!rest.isEmpty()) {
            options = options.withSilence(seconds(rest));
        }
        console.println("Listening on " + call.id() + "...");
        CompletableFuture<ListenResult> result = call.listen(options);
        result.whenComplete((r, e) -> {
            if (e != null) {
                console.event(call.id() + ": listen failed: " + rootMessage(e));
            } else {
                console.event(call.id() + " heard (" + r.outcome().name().toLowerCase(Locale.ROOT) + "): "
                        + (r.transcript().isEmpty() ? "<nothing>" : "\"" + r.transcript() + "\""));
            }
        });
    }

    private void dtmf(String digits) {
        String d = digits.replace(" ", "").toUpperCase(Locale.ROOT);
        if (!d.matches("[0-9*#A-D]+")) {
            throw new IllegalArgumentException("usage: dtmf <digits> with 0-9 * # A-D");
        }
        CallSession call = requireCurrent();
        call.sendDtmf(d).whenComplete((v, e) -> console.event(call.id() + (e == null
                ? ": sent DTMF " + d : ": DTMF failed: " + rootMessage(e))));
    }

    private void hangup(String rest) {
        CallSession call = rest.isEmpty() ? requireCurrent() : find(rest);
        call.hangup();
        console.println("Hanging up " + call.id() + "...");
    }

    private void status() {
        Optional<RuntimeDiagnostics> diagnostics = Softphones.diagnostics(phone);
        if (diagnostics.isEmpty()) {
            console.println("Registration: " + phone.registration().state());
            return;
        }
        RuntimeDiagnostics d = diagnostics.get();
        console.println("Profile " + d.profile() + ", account " + d.account() + ", SIP " + d.sipAddress() + ":"
                + d.sipPort() + ", up " + d.uptime().toSeconds() + " s");
        console.println("Registration: " + d.registration().state().name().toLowerCase(Locale.ROOT)
                + d.registration().detail().map(x -> " (" + x + ")").orElse(""));
        for (CallDiagnostics c : d.activeCalls()) {
            console.println(String.format(Locale.ROOT, "  %s %s %s: RTP sent %d, received %d, lost %d; DTMF sent %d, received %d",
                    c.callId(), c.state().name().toLowerCase(Locale.ROOT), c.remoteParty(), c.media().packetsSent(),
                    c.media().packetsReceived(), c.media().packetsLost(), c.media().dtmfSent(), c.media().dtmfReceived()));
        }
        if (d.activeCalls().isEmpty()) {
            console.println("  no active calls");
        }
    }

    // ------------------------------------------------------------------ events

    private void watch(CallSession call) {
        watching.computeIfAbsent(call.id(), id -> call.subscribe(e -> {
            String line = describe(call, e);
            if (line != null) {
                console.event(line);
            }
        }));
        call.ended().whenComplete((end, e) -> {
            // The runtime closes the subscription itself once the last events are delivered.
            watching.remove(call.id());
            if (current == call) {
                current = phone.activeCalls().stream().findFirst().orElse(null);
            }
        });
    }

    /** One line for an event worth showing, or null for chatter (partial transcripts, voice activity). */
    static String describe(CallSession call, CallEvent event) {
        String prefix = call.id() + ": ";
        return switch (event) {
            case CallStateChanged s -> prefix + s.to().name().toLowerCase(Locale.ROOT)
                    + s.end().map(Commands::describeEnd).orElse("");
            case TranscriptEvent t when t.segment().isFinal() -> prefix + "remote said \"" + t.segment().text() + "\"";
            case TranscriptEvent t -> null;
            case SpeechActivity a -> null;
            case ListenCompleted l -> null; // the listen command prints its own result
            case MediaStarted m -> prefix + "audio connected (" + m.codec() + ")";
            case DtmfReceived d -> prefix + "remote pressed " + d.digit();
            case TextInjectionEvent t -> prefix + "speech " + t.status().name().toLowerCase(Locale.ROOT)
                    + ": \"" + t.text() + "\"" + t.detail().map(x -> " (" + x + ")").orElse("");
            default -> prefix + event.type().replace('_', ' ');
        };
    }

    private static String describeEnd(CallEnd end) {
        return " (" + end.reason().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                + end.sipStatus().stream().mapToObj(s -> " " + s).findFirst().orElse("")
                + end.detail().map(d -> ", " + d).orElse("") + ")";
    }

    // ------------------------------------------------------------------ helpers

    private CallSession requireCurrent() {
        CallSession c = current;
        if (c == null || c.state().isTerminal()) {
            throw new IllegalStateException("no current call; start one with 'call <destination>'");
        }
        return c;
    }

    private CallSession find(String ref) {
        if (ref.isEmpty()) {
            throw new IllegalArgumentException("which call? give a call id or its number from 'calls'");
        }
        if (ref.matches("\\d{1,3}")) {
            List<CallSession> active = phone.activeCalls();
            int n = Integer.parseInt(ref);
            if (n < 1 || n > active.size()) {
                throw new IllegalArgumentException("no call number " + n + "; see 'calls'");
            }
            return active.get(n - 1);
        }
        return phone.findCall(CallId.of(ref)).orElseThrow(() -> new IllegalArgumentException("no call " + ref));
    }

    private static Duration seconds(String s) {
        try {
            double v = Double.parseDouble(s);
            if (v <= 0 || v > 600) {
                throw new IllegalArgumentException("seconds must be between 0 and 600");
            }
            return Duration.ofMillis(Math.round(v * 1000));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + s + "' is not a number of seconds");
        }
    }

    private static String rootMessage(Throwable t) {
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getMessage() != null ? t.getMessage() : t.toString();
    }

    /** Hangs up every call and waits a little for them to end. */
    @Override
    public void close() {
        incoming.close();
        CompletableFuture<?>[] ending = phone.activeCalls().stream().map(CallSession::hangup).toArray(CompletableFuture[]::new);
        try {
            CompletableFuture.allOf(ending).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            // The runtime tears down whatever is left when it closes.
        }
        watching.values().forEach(Subscription::close);
    }
}
