package com.github.mikekwright.sip.softphone.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.mikekwright.sip.softphone.core.RegistrationStatus;
import com.github.mikekwright.sip.softphone.core.call.CallEnd;
import com.github.mikekwright.sip.softphone.core.call.CallSession;
import com.github.mikekwright.sip.softphone.core.event.CallEvent;
import com.github.mikekwright.sip.softphone.core.event.CallStateChanged;
import com.github.mikekwright.sip.softphone.core.event.DtmfReceived;
import com.github.mikekwright.sip.softphone.core.event.ListenCompleted;
import com.github.mikekwright.sip.softphone.core.event.MediaStarted;
import com.github.mikekwright.sip.softphone.core.event.SpeechActivity;
import com.github.mikekwright.sip.softphone.core.event.TextInjectionEvent;
import com.github.mikekwright.sip.softphone.core.transcript.ListenResult;
import com.github.mikekwright.sip.softphone.core.transcript.TranscriptEvent;
import com.github.mikekwright.sip.softphone.core.transcript.TranscriptSegment;
import com.github.mikekwright.sip.softphone.runtime.CallDiagnostics;
import com.github.mikekwright.sip.softphone.runtime.RuntimeDiagnostics;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * JSON shapes for MCP results (spec 008). Field names are snake_case and stable; MCP request
 * and response schemas stay in this module and never leak into the shared API.
 */
final class Views {
    static final ObjectMapper JSON = new ObjectMapper();

    private Views() {
    }

    static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    static double seconds(Duration d) {
        return d.toMillis() / 1000.0;
    }

    static ObjectNode call(CallSession call) {
        ObjectNode n = JSON.createObjectNode();
        n.put("call_id", call.id().value());
        n.put("direction", lower(call.direction()));
        n.put("remote_party", call.remoteParty());
        n.put("state", lower(call.state()));
        n.put("created_at", call.createdAt().toString());
        call.end().ifPresent(e -> n.set("end", end(e)));
        n.put("last_sequence", call.lastSequence());
        return n;
    }

    static ObjectNode end(CallEnd e) {
        ObjectNode n = JSON.createObjectNode();
        n.put("reason", lower(e.reason()));
        e.sipStatus().ifPresent(s -> n.put("sip_status", s));
        e.detail().ifPresent(d -> n.put("detail", d));
        return n;
    }

    static ArrayNode events(List<CallEvent> events) {
        ArrayNode a = JSON.createArrayNode();
        events.forEach(e -> a.add(event(e)));
        return a;
    }

    static ObjectNode event(CallEvent event) {
        ObjectNode n = JSON.createObjectNode();
        n.put("sequence", event.sequence());
        n.put("type", event.type());
        n.put("timestamp", event.timestamp().toString());
        switch (event) {
            case CallStateChanged s -> {
                n.put("from", lower(s.from()));
                n.put("to", lower(s.to()));
                n.put("trigger", lower(s.trigger()));
                s.end().ifPresent(e -> n.set("end", end(e)));
            }
            case MediaStarted m -> n.put("codec", m.codec());
            case SpeechActivity s -> n.put("speaking", s.speaking());
            case DtmfReceived d -> {
                n.put("digit", String.valueOf(d.digit()));
                n.put("duration_ms", d.duration().toMillis());
            }
            case TextInjectionEvent t -> {
                n.put("injection_id", t.injectionId().value());
                n.put("status", lower(t.status()));
                n.put("text", t.text());
                t.detail().ifPresent(d -> n.put("detail", d));
            }
            case TranscriptEvent t -> n.setAll(segment(t.segment()));
            case ListenCompleted l -> n.set("result", listen(l.result()));
            default -> {
                // Unknown event types still carry sequence, type and timestamp.
            }
        }
        return n;
    }

    static ObjectNode segment(TranscriptSegment s) {
        ObjectNode n = JSON.createObjectNode();
        n.put("segment_id", s.segmentId());
        n.put("text", s.text());
        n.put("final", s.isFinal());
        n.put("start_seconds", seconds(s.start()));
        n.put("end_seconds", seconds(s.end()));
        s.confidence().ifPresent(c -> n.put("confidence", c));
        return n;
    }

    static ObjectNode listen(ListenResult r) {
        ObjectNode n = JSON.createObjectNode();
        n.put("outcome", lower(r.outcome()));
        n.put("transcript", r.transcript());
        n.put("heard_speech", r.heardSpeech());
        n.put("elapsed_seconds", seconds(r.elapsed()));
        ArrayNode segs = n.putArray("segments");
        r.segments().forEach(s -> segs.add(segment(s)));
        return n;
    }

    static ObjectNode registration(RegistrationStatus r) {
        ObjectNode n = JSON.createObjectNode();
        n.put("state", lower(r.state()));
        r.registrar().ifPresent(v -> n.put("registrar", v));
        r.expiresAt().ifPresent(v -> n.put("expires_at", v.toString()));
        r.detail().ifPresent(v -> n.put("detail", v));
        return n;
    }

    static ObjectNode diagnostics(RuntimeDiagnostics d) {
        ObjectNode n = JSON.createObjectNode();
        n.put("profile", d.profile());
        n.put("account", d.account());
        n.put("sip_address", d.sipAddress());
        n.put("sip_port", d.sipPort());
        n.set("registration", registration(d.registration()));
        n.put("started_at", d.startedAt().toString());
        n.put("uptime_seconds", d.uptime().toSeconds());
        ArrayNode active = n.putArray("active_calls");
        d.activeCalls().forEach(c -> active.add(callDiagnostics(c)));
        ArrayNode ended = n.putArray("recently_ended");
        d.recentlyEnded().forEach(c -> ended.add(callDiagnostics(c)));
        return n;
    }

    static ObjectNode callDiagnostics(CallDiagnostics c) {
        ObjectNode n = JSON.createObjectNode();
        n.put("call_id", c.callId().value());
        n.put("direction", lower(c.direction()));
        n.put("remote_party", c.remoteParty());
        n.put("state", lower(c.state()));
        n.put("created_at", c.createdAt().toString());
        c.connectedAt().ifPresent(t -> n.put("connected_at", t.toString()));
        c.end().ifPresent(e -> n.set("end", end(e)));
        n.put("last_sequence", c.lastSequence());
        n.put("subscribers", c.subscribers());
        n.put("dropped_events", c.droppedEvents());
        ObjectNode m = n.putObject("media");
        m.put("packets_sent", c.media().packetsSent());
        m.put("packets_received", c.media().packetsReceived());
        m.put("packets_lost", c.media().packetsLost());
        m.put("packets_discarded", c.media().packetsDiscarded());
        m.put("dtmf_sent", c.media().dtmfSent());
        m.put("dtmf_received", c.media().dtmfReceived());
        return n;
    }
}
