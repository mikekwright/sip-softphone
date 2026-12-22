package com.github.mikekwright.sip.softphone.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * MCP over stdio (spec 008): newline-delimited JSON-RPC 2.0 on stdin and stdout, logs on stderr
 * only. Tool calls run concurrently on virtual threads so a long {@code listen} never blocks a
 * {@code hangup} (spec 009). When stdin closes, every call is hung up before the process exits.
 */
public final class McpServer {
    private static final Logger log = LoggerFactory.getLogger(McpServer.class);

    /** Newest first. The newest is offered when the client asks for one we do not know. */
    static final List<String> PROTOCOL_VERSIONS = List.of("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05");

    static final String INSTRUCTIONS = """
            A SIP softphone. Typical flow: start_call returns a call_id once the call is answered; then \
            alternate send_text (speak) and listen (returns the remote party's words once they stop talking). \
            send_dtmf presses keypad digits. hangup ends the call. Calls stay up between tool calls; use \
            get_call or wait_for_call with after_sequence to catch up on events. wait_for_call without a \
            call_id waits for an incoming call, which answer_call picks up. get_diagnostics helps when audio \
            or signalling misbehaves.""";

    private final BufferedReader in;
    private final PrintStream out;
    private final CallTools calls;
    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<String, Running> running = new ConcurrentHashMap<>();
    private final String version;
    private volatile String protocolVersion = PROTOCOL_VERSIONS.getFirst();

    public McpServer(InputStream in, OutputStream out, com.github.mikekwright.sip.softphone.core.Softphone phone) {
        this.in = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        this.out = new PrintStream(out, false, StandardCharsets.UTF_8);
        this.calls = new CallTools(phone);
        calls.tools().forEach(t -> tools.put(t.name(), t));
        String v = McpServer.class.getPackage().getImplementationVersion();
        this.version = v != null ? v : "dev";
    }

    /** Serves until stdin closes, then hangs up every call. Does not close the softphone. */
    public void run() throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            if (!line.isBlank()) {
                handleLine(line);
            }
        }
        log.info("stdin closed; hanging up calls");
        running.values().forEach(Running::cancel);
        calls.hangupAll(Duration.ofSeconds(10));
        workers.shutdown();
        try {
            workers.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    String protocolVersion() {
        return protocolVersion;
    }

    private void handleLine(String line) {
        JsonNode message;
        try {
            message = Views.JSON.readTree(line);
        } catch (JsonProcessingException e) {
            send(error(null, -32700, "parse error: " + e.getOriginalMessage()));
            return;
        }
        if (message.isArray()) {
            // JSON-RPC batches (protocol 2025-03-26); answered one by one.
            message.forEach(this::handleMessage);
        } else {
            handleMessage(message);
        }
    }

    private void handleMessage(JsonNode m) {
        if (!m.isObject() || !"2.0".equals(m.path("jsonrpc").asText())) {
            send(error(m.get("id"), -32600, "invalid request: expected a JSON-RPC 2.0 object"));
            return;
        }
        JsonNode id = m.get("id");
        String method = m.path("method").asText(null);
        if (method == null) {
            return; // a response to something we never send; ignore
        }
        JsonNode params = m.path("params");
        if (id == null || id.isNull()) {
            notification(method, params);
            return;
        }
        switch (method) {
            case "initialize" -> send(result(id, initialize(params)));
            case "ping" -> send(result(id, Views.JSON.createObjectNode()));
            case "tools/list" -> send(result(id, toolsList()));
            case "tools/call" -> startToolCall(id, params);
            case "resources/list" -> send(result(id, emptyList("resources")));
            case "prompts/list" -> send(result(id, emptyList("prompts")));
            default -> send(error(id, -32601, "method not found: " + method));
        }
    }

    private void notification(String method, JsonNode params) {
        switch (method) {
            case "notifications/initialized" -> log.debug("client initialized");
            case "notifications/cancelled" -> {
                Running r = running.get(key(params.get("requestId")));
                if (r != null) {
                    log.info("request {} cancelled: {}", params.get("requestId"), params.path("reason").asText(""));
                    r.cancel();
                }
            }
            default -> log.debug("ignoring notification {}", method);
        }
    }

    private ObjectNode initialize(JsonNode params) {
        String requested = params.path("protocolVersion").asText("");
        protocolVersion = PROTOCOL_VERSIONS.contains(requested) ? requested : PROTOCOL_VERSIONS.getFirst();
        log.info("client {} {} asked for protocol {}, using {}", params.path("clientInfo").path("name").asText("?"),
                params.path("clientInfo").path("version").asText(""), requested, protocolVersion);
        ObjectNode r = Views.JSON.createObjectNode();
        r.put("protocolVersion", protocolVersion);
        ObjectNode caps = r.putObject("capabilities");
        caps.putObject("tools").put("listChanged", false);
        ObjectNode info = r.putObject("serverInfo");
        info.put("name", "softphone-mcp");
        info.put("title", "SIP Softphone");
        info.put("version", version);
        r.put("instructions", INSTRUCTIONS);
        return r;
    }

    private ObjectNode toolsList() {
        ObjectNode r = Views.JSON.createObjectNode();
        ArrayNode list = r.putArray("tools");
        tools.values().forEach(t -> list.add(t.listing()));
        return r;
    }

    private static ObjectNode emptyList(String field) {
        ObjectNode r = Views.JSON.createObjectNode();
        r.putArray(field);
        return r;
    }

    private void startToolCall(JsonNode id, JsonNode params) {
        String name = params.path("name").asText("");
        Tool tool = tools.get(name);
        if (tool == null) {
            send(error(id, -32602, "unknown tool: " + name));
            return;
        }
        String key = key(id);
        if (running.containsKey(key)) {
            send(error(id, -32600, "request id " + id + " is already in use"));
            return;
        }
        JsonNode token = params.path("_meta").get("progressToken");
        Running r = new Running(id, token);
        running.put(key, r);
        workers.execute(() -> {
            r.thread = Thread.currentThread();
            ObjectNode response;
            try {
                Args args = new Args(params.get("arguments"));
                args.allowOnly(tool.argumentNames());
                response = result(id, toolResult(tool.handler().call(args, r), false));
            } catch (ToolException e) {
                response = result(id, errorResult(e.getMessage()));
            } catch (InterruptedException e) {
                response = result(id, errorResult("cancelled"));
            } catch (Exception e) {
                log.warn("tool {} failed", name, e);
                response = result(id, errorResult(name + " failed: " + e));
            } finally {
                running.remove(key);
            }
            if (!r.cancelled()) {
                send(response); // a cancelled request gets no response (MCP cancellation rules)
            }
        });
    }

    private static ObjectNode toolResult(ObjectNode structured, boolean isError) {
        ObjectNode r = Views.JSON.createObjectNode();
        ArrayNode content = r.putArray("content");
        ObjectNode text = content.addObject();
        text.put("type", "text");
        text.put("text", structured.toString());
        r.set("structuredContent", structured);
        r.put("isError", isError);
        return r;
    }

    private static ObjectNode errorResult(String message) {
        ObjectNode r = Views.JSON.createObjectNode();
        ArrayNode content = r.putArray("content");
        ObjectNode text = content.addObject();
        text.put("type", "text");
        text.put("text", message);
        r.put("isError", true);
        return r;
    }

    private static ObjectNode result(JsonNode id, ObjectNode result) {
        ObjectNode m = Views.JSON.createObjectNode();
        m.put("jsonrpc", "2.0");
        m.set("id", id);
        m.set("result", result);
        return m;
    }

    private static ObjectNode error(JsonNode id, int code, String message) {
        ObjectNode m = Views.JSON.createObjectNode();
        m.put("jsonrpc", "2.0");
        m.set("id", id);
        ObjectNode e = m.putObject("error");
        e.put("code", code);
        e.put("message", message);
        return m;
    }

    private void send(ObjectNode message) {
        String line = message.toString(); // compact: never contains a raw newline
        synchronized (out) {
            out.print(line);
            out.print('\n');
            out.flush();
        }
    }

    private static String key(JsonNode id) {
        return id == null ? "null" : id.toString();
    }

    /** One tools/call in flight. */
    private final class Running implements ToolContext {
        final JsonNode id;
        final JsonNode progressToken;
        final AtomicLong progress = new AtomicLong();
        final List<Runnable> onCancel = new CopyOnWriteArrayList<>();
        volatile boolean cancelled;
        volatile Thread thread;

        Running(JsonNode id, JsonNode progressToken) {
            this.id = id;
            this.progressToken = progressToken;
        }

        void cancel() {
            if (cancelled) {
                return;
            }
            cancelled = true;
            onCancel.forEach(Runnable::run);
            Thread t = thread;
            if (t != null) {
                t.interrupt(); // wakes any bounded wait; the call itself is untouched
            }
        }

        @Override
        public void progress(String message) {
            if (progressToken == null || progressToken.isNull() || cancelled) {
                return;
            }
            ObjectNode n = Views.JSON.createObjectNode();
            n.put("jsonrpc", "2.0");
            n.put("method", "notifications/progress");
            ObjectNode p = n.putObject("params");
            p.set("progressToken", progressToken);
            p.put("progress", progress.incrementAndGet());
            p.put("message", message);
            send(n);
        }

        @Override
        public void onCancel(Runnable action) {
            onCancel.add(action);
            if (cancelled) {
                action.run();
            }
        }

        @Override
        public boolean cancelled() {
            return cancelled;
        }
    }
}
