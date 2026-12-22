package com.github.mikekwright.sip.softphone.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.mikekwright.sip.softphone.core.Softphone;

import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Drives an {@link McpServer} over in-memory pipes exactly as a stdio client would. */
final class McpTestClient implements AutoCloseable {
    private final PipedOutputStream toServer = new PipedOutputStream();
    private final Map<String, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
    private final List<JsonNode> notifications = new CopyOnWriteArrayList<>();
    private final List<String> rawLines = new CopyOnWriteArrayList<>();
    private final AtomicLong ids = new AtomicLong();
    private final Thread serverThread;
    private final CompletableFuture<Void> serverDone = new CompletableFuture<>();

    McpTestClient(Softphone phone) {
        try {
            PipedInputStream serverIn = new PipedInputStream(toServer, 1 << 16);
            // Not a pipe for the server's output: piped streams break once the writing thread exits, and
            // the server writes from short-lived virtual threads.
            LineSink serverOut = new LineSink(this::received);
            McpServer server = new McpServer(serverIn, serverOut, phone);
            serverThread = Thread.ofVirtual().start(() -> {
                try {
                    server.run();
                    serverOut.close();
                    serverDone.complete(null);
                } catch (Throwable t) {
                    serverDone.completeExceptionally(t);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void received(String line) {
        rawLines.add(line);
        JsonNode m = json(line);
        if (m.has("method")) {
            notifications.add(m);
        } else {
            pending.computeIfAbsent(m.path("id").toString(), k -> new CompletableFuture<>()).complete(m);
        }
    }

    /** Collects UTF-8 bytes into lines and hands each complete line on. */
    private static final class LineSink extends java.io.OutputStream {
        private final java.util.function.Consumer<String> lines;
        private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();

        LineSink(java.util.function.Consumer<String> lines) {
            this.lines = lines;
        }

        @Override
        public synchronized void write(int b) {
            if (b == '\n') {
                lines.accept(buffer.toString(StandardCharsets.UTF_8));
                buffer.reset();
            } else {
                buffer.write(b);
            }
        }
    }

    void sendRaw(String line) {
        try {
            toServer.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            toServer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Sends a request and returns the id used. */
    long send(String method, JsonNode params) {
        long id = ids.incrementAndGet();
        ObjectNode m = Views.JSON.createObjectNode();
        m.put("jsonrpc", "2.0");
        m.put("id", id);
        m.put("method", method);
        if (params != null) {
            m.set("params", params);
        }
        sendRaw(m.toString());
        return id;
    }

    void notify(String method, JsonNode params) {
        ObjectNode m = Views.JSON.createObjectNode();
        m.put("jsonrpc", "2.0");
        m.put("method", method);
        m.set("params", params);
        sendRaw(m.toString());
    }

    CompletableFuture<JsonNode> response(long id) {
        return pending.computeIfAbsent(String.valueOf(id), k -> new CompletableFuture<>());
    }

    JsonNode request(String method, JsonNode params, Duration timeout) throws Exception {
        return response(send(method, params)).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    JsonNode initialize() throws Exception {
        JsonNode r = request("initialize", json("""
                {"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"test","version":"1"}}"""),
                Duration.ofSeconds(5));
        notify("notifications/initialized", Views.JSON.createObjectNode());
        return r;
    }

    /** Calls a tool and returns its result object (content, structuredContent, isError). */
    JsonNode tool(String name, String argumentsJson, Duration timeout) throws Exception {
        return response(sendTool(name, argumentsJson, null)).get(timeout.toMillis(), TimeUnit.MILLISECONDS).get("result");
    }

    long sendTool(String name, String argumentsJson, String progressToken) {
        ObjectNode p = Views.JSON.createObjectNode();
        p.put("name", name);
        p.set("arguments", json(argumentsJson));
        if (progressToken != null) {
            p.putObject("_meta").put("progressToken", progressToken);
        }
        return send("tools/call", p);
    }

    List<JsonNode> notifications() {
        return notifications;
    }

    List<String> rawLines() {
        return rawLines;
    }

    /** Closes stdin, as a client exiting would, and waits for the server to finish. */
    void closeInput(Duration timeout) throws Exception {
        toServer.close();
        serverDone.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    static JsonNode json(String s) {
        try {
            return Views.JSON.readTree(s);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        try {
            toServer.close();
        } catch (IOException e) {
            // already closed
        }
        serverThread.interrupt();
    }
}
