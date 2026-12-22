package com.github.mikekwright.sip.softphone.mcp;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.mikekwright.sip.softphone.core.Softphone;
import com.github.mikekwright.sip.softphone.core.SoftphoneListener;
import com.github.mikekwright.sip.softphone.core.call.CallDirection;
import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.core.call.CallNotActiveException;
import com.github.mikekwright.sip.softphone.core.call.CallRequest;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.call.CallState;
import com.github.mikekwright.sip.softphone.core.call.InjectionMode;
import com.github.mikekwright.sip.softphone.core.call.InjectionStatus;
import com.github.mikekwright.sip.softphone.core.call.TextInjection;
import com.github.mikekwright.sip.softphone.core.call.TextInjectionRequest;
import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.core.event.SpeechActivity;
import com.github.mikekwright.sip.softphone.core.event.Subscription;
import com.github.mikekwright.sip.softphone.core.transcript.ListenOptions;
import com.github.mikekwright.sip.softphone.core.transcript.ListenResult;
import com.github.mikekwright.sip.softphone.core.transcript.TranscriptEvent;
import com.github.mikekwright.sip.softphone.runtime.RuntimeDiagnostics;
import com.github.mikekwright.sip.softphone.testkit.Softphones;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The softphone's MCP tools (specs 008 and 009). Each tool is a thin mapping onto the shared
 * {@link Softphone} API: calls outlive the tool calls that touch them, and every blocking tool has
 * a bounded wait and returns the call's event sequence so the client can resume where it left off.
 */
final class CallTools {
    static final Duration MAX_WAIT = Duration.ofMinutes(10);
    static final Duration DEFAULT_WAIT = Duration.ofSeconds(30);
    static final int DEFAULT_MAX_EVENTS = 100;
    static final int MAX_EVENTS = 500;
    private static final Duration HANGUP_WAIT = Duration.ofSeconds(15);

    private final Softphone phone;
    private final LinkedBlockingQueue<CallSession> unclaimedIncoming = new LinkedBlockingQueue<>();
    private final Set<CallId> seenIncoming = ConcurrentHashMap.newKeySet();
    private final Subscription incomingSubscription;
    private final List<Tool> tools;
    private final ListenOptions listenDefaults;
    private final Duration ringDefault;

    CallTools(Softphone phone) {
        this.phone = phone;
        var config = Softphones.config(phone);
        this.listenDefaults = config.map(c -> c.calls().listen()).orElse(ListenOptions.defaults());
        this.ringDefault = config.map(c -> c.calls().ringTimeout()).orElse(CallRequest.DEFAULT_RING_TIMEOUT);
        this.incomingSubscription = phone.subscribe(new SoftphoneListener() {
            @Override
            public void onIncomingCall(CallSession session) {
                unclaimedIncoming.add(session);
            }
        });
        this.tools = List.of(startCall(), answerCall(), getCall(), waitForCall(), listen(), sendText(), sendDtmf(),
                hangup(), listCalls(), diagnostics());
    }

    List<Tool> tools() {
        return tools;
    }

    /** Hangs up every active call and waits up to {@code wait} for them to end (stdin closed, spec 009). */
    void hangupAll(Duration wait) {
        incomingSubscription.close();
        List<CompletableFuture<?>> ending = new ArrayList<>();
        for (CallSession c : phone.activeCalls()) {
            ending.add(c.hangup());
        }
        try {
            CompletableFuture.allOf(ending.toArray(CompletableFuture[]::new)).get(wait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            // Best effort: the runtime still tears down whatever is left when it closes.
        }
    }

    // ------------------------------------------------------------------ tools

    private Tool startCall() {
        Schema s = Schema.object()
                .string("destination", "Who to call: a SIP URI (sip:bob@example.com), a user at the configured domain (bob), or a phone number the provider routes", true)
                .number("ring_timeout_seconds", "Give up if nobody answers in this many seconds (default calls.ring-timeout, 60)")
                .bool("wait_for_answer", "Wait until the call is answered or fails before returning (default true)");
        return Tool.of("start_call", "Start a call",
                "Places an outbound call. By default waits until the call is answered or fails, then returns the call "
                        + "with its call_id. The call stays up after this tool returns; use listen, send_text, send_dtmf "
                        + "and hangup with the call_id.",
                s, false, false, (args, ctx) -> {
                    String destination = args.string("destination");
                    Duration ring = args.optSeconds("ring_timeout_seconds", MAX_WAIT).orElse(ringDefault);
                    boolean wait = args.bool("wait_for_answer", true);
                    CallSession call = phone.startCall(new CallRequest(destination, ring));
                    if (wait) {
                        ctx.progress("ringing " + destination);
                        ctx.onCancel(() -> {
                            if (call.state() != CallState.CONNECTED) {
                                call.hangup();
                            }
                        });
                        awaitQuietly(CompletableFuture.anyOf(call.connected(), call.ended()), ring.plusSeconds(10));
                    }
                    ObjectNode out = Views.call(call);
                    out.put("answered", call.state() == CallState.CONNECTED);
                    return out;
                });
    }

    private Tool answerCall() {
        Schema s = Schema.object().string("call_id", "The incoming call to answer", true);
        return Tool.of("answer_call", "Answer an incoming call",
                "Answers a ringing inbound call (find one with wait_for_call without a call_id) and waits until media is up.",
                s, false, false, (args, ctx) -> {
                    CallSession call = call(args);
                    if (call.direction() != CallDirection.INBOUND) {
                        throw new ToolException("call " + call.id() + " is outbound; only incoming calls can be answered");
                    }
                    unclaimedIncoming.remove(call);
                    seenIncoming.add(call.id());
                    await(call.answer(), Duration.ofSeconds(15), "answer");
                    return Views.call(call);
                });
    }

    private Tool getCall() {
        Schema s = Schema.object()
                .string("call_id", "The call", true)
                .integer("after_sequence", "Only return events with a sequence greater than this (default 0, all retained events)")
                .integer("max_events", "Most events to return (default 100, at most 500)");
        return Tool.of("get_call", "Get a call and its events",
                "Returns a call's state and the events after after_sequence: state changes, transcripts, speech activity, "
                        + "DTMF and text injection progress. Pass the returned next_sequence back as after_sequence to page.",
                s, true, false, (args, ctx) -> {
                    CallSession call = call(args);
                    long after = args.optLong("after_sequence", 0).orElse(0L);
                    int max = (int) Math.min(MAX_EVENTS, args.optLong("max_events", 1).orElse((long) DEFAULT_MAX_EVENTS));
                    return withEvents(call, after, max);
                });
    }

    private Tool waitForCall() {
        Schema s = Schema.object()
                .string("call_id", "The call to wait on. Leave out to wait for a new incoming call instead", false)
                .integer("after_sequence", "Wait for events after this sequence (default: the call's latest, so only new events count)")
                .choice("until_state", "Keep waiting until the call reaches this state instead of returning on the first new event",
                        "ringing", "connected", "ended")
                .number("timeout_seconds", "Most seconds to wait (default 30, at most 600)");
        return Tool.of("wait_for_call", "Wait for call activity",
                "With a call_id, waits for new events on that call (or for until_state) and returns them. Without a "
                        + "call_id, waits for an incoming call and returns it so it can be answered with answer_call. "
                        + "Returns timed_out true when nothing happened in time; the call is unaffected.",
                s, true, false, (args, ctx) -> {
                    Duration timeout = args.optSeconds("timeout_seconds", MAX_WAIT).orElse(DEFAULT_WAIT);
                    Optional<String> id = args.optString("call_id");
                    if (id.isEmpty()) {
                        if (args.optLong("after_sequence", 0).isPresent() || args.optString("until_state").isPresent()) {
                            throw new ToolException("after_sequence and until_state need a call_id");
                        }
                        return waitForIncoming(timeout);
                    }
                    CallSession call = call(args);
                    long after = args.optLong("after_sequence", 0).orElse(call.lastSequence());
                    Optional<CallState> until = args.optString("until_state").map(v -> parseState(v));
                    WaitOutcome outcome = waitForActivity(call, after, until, timeout, ctx);
                    ObjectNode out = withEvents(call, after, MAX_EVENTS);
                    out.put("wait_outcome", Views.lower(outcome));
                    out.put("timed_out", outcome == WaitOutcome.TIMED_OUT);
                    return out;
                });
    }

    private Tool listen() {
        Schema s = Schema.object()
                .string("call_id", "The connected call", true)
                .number("silence_seconds", "Finish after this much silence once the remote has spoken (default listen.silence, 3)")
                .number("no_speech_timeout_seconds", "Finish if the remote says nothing for this long (default listen.no-speech-timeout, 15)")
                .number("max_duration_seconds", "Finish after this long no matter what (default listen.max-duration, 120)");
        return Tool.of("listen", "Listen until the remote stops talking",
                "Transcribes what the remote party says and returns when they have been silent for silence_seconds "
                        + "after speaking, when nobody speaks for no_speech_timeout_seconds, or at max_duration_seconds. "
                        + "outcome says which. Sends progress notifications with partial transcripts when asked. "
                        + "Cancelling this request stops listening but keeps the call up.",
                s, true, false, (args, ctx) -> {
                    CallSession call = call(args);
                    ListenOptions o = listenDefaults;
                    o = args.optSeconds("silence_seconds", MAX_WAIT).map(o::withSilence).orElse(o);
                    o = args.optSeconds("no_speech_timeout_seconds", MAX_WAIT).map(o::withNoSpeechTimeout).orElse(o);
                    o = args.optSeconds("max_duration_seconds", MAX_WAIT).map(o::withMaxDuration).orElse(o);
                    Subscription progress = call.subscribe(e -> {
                        switch (e) {
                            case TranscriptEvent t when t.segment().isFinal() -> ctx.progress("heard: " + t.segment().text());
                            case SpeechActivity a -> ctx.progress(a.speaking() ? "remote is speaking" : "remote paused");
                            default -> {
                            }
                        }
                    });
                    try {
                        CompletableFuture<ListenResult> result = call.listen(o);
                        ctx.onCancel(() -> result.cancel(false));
                        ListenResult r = await(result, o.maxDuration().plusSeconds(15), "listen");
                        ObjectNode out = Views.listen(r);
                        out.put("call_id", call.id().value());
                        out.put("call_state", Views.lower(call.state()));
                        out.put("last_sequence", call.lastSequence());
                        return out;
                    } finally {
                        progress.close();
                    }
                });
    }

    private Tool sendText() {
        Schema s = Schema.object()
                .string("call_id", "The connected call", true)
                .string("text", "What to say, up to " + TextInjectionRequest.MAX_LENGTH + " characters", true)
                .choice("mode", "queue (default) plays after anything already queued; interrupt stops current playback first",
                        "queue", "interrupt")
                .bool("barge_in", "Stop speaking if the remote starts talking (default false)")
                .bool("wait", "Wait until playback finishes before returning (default true)");
        return Tool.of("send_text", "Speak text into the call",
                "Converts text to speech and plays it to the remote party. Returns the injection_id and its status; "
                        + "with wait false it returns at once and progress shows up in get_call events.",
                s, false, false, (args, ctx) -> {
                    CallSession call = call(args);
                    String text = args.string("text");
                    if (text.length() > TextInjectionRequest.MAX_LENGTH) {
                        throw new ToolException("text is longer than " + TextInjectionRequest.MAX_LENGTH + " characters");
                    }
                    InjectionMode mode = args.optString("mode").map(m -> switch (m) {
                        case "queue" -> InjectionMode.QUEUE;
                        case "interrupt" -> InjectionMode.INTERRUPT;
                        default -> throw new ToolException("mode must be queue or interrupt");
                    }).orElse(InjectionMode.QUEUE);
                    TextInjection injection = call.sendText(new TextInjectionRequest(text, mode, args.bool("barge_in", false)));
                    InjectionStatus status = injection.status();
                    if (args.bool("wait", true)) {
                        // Speech runs at roughly 15 characters a second; leave plenty of room for synthesis.
                        Duration budget = Duration.ofSeconds(30 + text.length() / 5);
                        status = await(injection.completion(), budget.compareTo(MAX_WAIT) > 0 ? MAX_WAIT : budget, "send_text");
                    }
                    ObjectNode out = Views.JSON.createObjectNode();
                    out.put("call_id", call.id().value());
                    out.put("injection_id", injection.id().value());
                    out.put("status", Views.lower(status));
                    out.put("last_sequence", call.lastSequence());
                    return out;
                });
    }

    private Tool sendDtmf() {
        Schema s = Schema.object()
                .string("call_id", "The connected call", true)
                .string("digits", "Digits to press: 0-9, *, #, A-D", true);
        return Tool.of("send_dtmf", "Press keypad digits",
                "Sends DTMF digits (RFC 4733) to the remote party, for menus and PIN prompts. Returns once all are sent.",
                s, false, false, (args, ctx) -> {
                    CallSession call = call(args);
                    String digits = args.string("digits").toUpperCase(Locale.ROOT);
                    if (!digits.matches("[0-9*#A-D]{1,64}")) {
                        throw new ToolException("digits may only contain 0-9, *, #, A-D (at most 64)");
                    }
                    await(call.sendDtmf(digits), Duration.ofSeconds(5 + digits.length()), "send_dtmf");
                    ObjectNode out = Views.call(call);
                    out.put("digits_sent", digits);
                    return out;
                });
    }

    private Tool hangup() {
        Schema s = Schema.object().string("call_id", "The call to end", true);
        return Tool.of("hangup", "Hang up",
                "Ends the call (or cancels it while ringing, or declines it if incoming) and returns how it ended. "
                        + "Hanging up a call that already ended just returns its end.",
                s, false, true, (args, ctx) -> {
                    CallSession call = call(args);
                    unclaimedIncoming.remove(call);
                    if (!call.state().isTerminal()) {
                        await(call.hangup(), HANGUP_WAIT, "hangup");
                    }
                    return Views.call(call);
                });
    }

    private Tool listCalls() {
        return Tool.of("list_calls", "List calls",
                "Lists active calls and the most recently ended ones, newest last.",
                Schema.object(), true, false, (args, ctx) -> {
                    ObjectNode out = Views.JSON.createObjectNode();
                    ArrayNode active = out.putArray("active");
                    phone.activeCalls().forEach(c -> active.add(Views.call(c)));
                    ArrayNode ended = out.putArray("recently_ended");
                    Softphones.diagnostics(phone).ifPresent(d -> d.recentlyEnded().forEach(c ->
                            phone.findCall(c.callId()).ifPresent(call -> ended.add(Views.call(call)))));
                    out.set("registration", Views.registration(phone.registration()));
                    return out;
                });
    }

    private Tool diagnostics() {
        return Tool.of("get_diagnostics", "Softphone diagnostics",
                "Troubleshooting snapshot: profile, account, SIP address and port, registration, and per-call state, "
                        + "event counts and RTP packet counters (sent, received, lost). Contains no secrets.",
                Schema.object(), true, false, (args, ctx) -> {
                    RuntimeDiagnostics d = Softphones.diagnostics(phone)
                            .orElseThrow(() -> new ToolException("diagnostics are not available for this softphone"));
                    return Views.diagnostics(d);
                });
    }

    // ------------------------------------------------------------------ helpers

    private CallSession call(Args args) {
        String id = args.string("call_id");
        CallId callId;
        try {
            callId = CallId.of(id);
        } catch (IllegalArgumentException e) {
            throw new ToolException("'" + id + "' is not a call id; call ids look like call-0123456789");
        }
        return phone.findCall(callId).orElseThrow(() ->
                new ToolException("no call " + id + "; it may have ended long ago. Use list_calls to see calls"));
    }

    private ObjectNode withEvents(CallSession call, long after, int max) {
        ObjectNode out = Views.call(call);
        List<CallEvent> events = call.history(after);
        boolean more = events.size() > max;
        if (more) {
            events = events.subList(0, max);
        }
        out.set("events", Views.events(events));
        out.put("next_sequence", events.isEmpty() ? after : events.getLast().sequence());
        out.put("more_events", more);
        if (!events.isEmpty() && events.getFirst().sequence() > after + 1 && after > 0) {
            out.put("note", "some events after " + after + " are no longer retained");
        }
        return out;
    }

    private ObjectNode waitForIncoming(Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            long left = deadline - System.nanoTime();
            CallSession next = left <= 0 ? unclaimedIncoming.poll() : unclaimedIncoming.poll(left, TimeUnit.NANOSECONDS);
            if (next == null) {
                ObjectNode out = Views.JSON.createObjectNode();
                out.put("timed_out", true);
                return out;
            }
            if (next.state().isTerminal() || !seenIncoming.add(next.id())) {
                continue; // caller gave up before anyone looked
            }
            ObjectNode out = Views.call(next);
            out.put("timed_out", false);
            return out;
        }
    }

    enum WaitOutcome { MET, TIMED_OUT, CALL_ENDED, CANCELLED }

    private static WaitOutcome waitForActivity(CallSession call, long after, Optional<CallState> until,
                                               Duration timeout, ToolContext ctx) throws InterruptedException {
        LinkedBlockingQueue<Object> ticks = new LinkedBlockingQueue<>();
        Subscription sub = call.subscribe(ticks::add);
        call.ended().whenComplete((r, e) -> ticks.add(Boolean.TRUE));
        ctx.onCancel(() -> ticks.add(Boolean.FALSE));
        try {
            long deadline = System.nanoTime() + timeout.toNanos();
            while (true) {
                if (ctx.cancelled()) {
                    return WaitOutcome.CANCELLED;
                }
                CallState now = call.state();
                if (until.isPresent() ? reached(now, until.get()) : call.lastSequence() > after) {
                    return WaitOutcome.MET;
                }
                if (now.isTerminal()) {
                    return WaitOutcome.CALL_ENDED;
                }
                long left = deadline - System.nanoTime();
                if (left <= 0 || ticks.poll(left, TimeUnit.NANOSECONDS) == null) {
                    return WaitOutcome.TIMED_OUT;
                }
            }
        } finally {
            sub.close();
        }
    }

    private static boolean reached(CallState now, CallState target) {
        return switch (target) {
            case ENDED -> now.isTerminal();
            case RINGING -> now == CallState.RINGING || now == CallState.CONNECTED;
            default -> now == target;
        };
    }

    private static CallState parseState(String value) {
        return switch (value) {
            case "ringing" -> CallState.RINGING;
            case "connected" -> CallState.CONNECTED;
            case "ended" -> CallState.ENDED;
            default -> throw new ToolException("until_state must be ringing, connected or ended");
        };
    }

    private static <T> T await(CompletableFuture<T> future, Duration timeout, String what) throws InterruptedException {
        try {
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof CallNotActiveException || cause instanceof IllegalStateException
                    || cause instanceof IllegalArgumentException) {
                throw new ToolException(cause.getMessage());
            }
            throw new ToolException(what + " failed: " + cause);
        } catch (TimeoutException e) {
            throw new ToolException(what + " did not finish within " + timeout.toSeconds() + " seconds");
        } catch (java.util.concurrent.CancellationException e) {
            throw new ToolException(what + " was cancelled");
        }
    }

    private static void awaitQuietly(CompletableFuture<?> future, Duration timeout) throws InterruptedException {
        try {
            future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException e) {
            // The call's own state says what happened.
        }
    }
}
