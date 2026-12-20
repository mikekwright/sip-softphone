package com.github.mikekwright.sip.softphone.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.mikekwright.sip.softphone.testkit.LoopbackSoftphone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** WD-SIP-30 and WD-SIP-31 (specs 008, 009): the MCP server over stdio pipes, against the loopback line. */
class McpServerTest {
    private static final Duration T = Duration.ofSeconds(30);
    private LoopbackSoftphone phone;
    private McpTestClient client;

    @BeforeEach
    void setUp() {
        phone = LoopbackSoftphone.start(LoopbackSoftphone.defaultConfig());
        client = new McpTestClient(phone);
    }

    @AfterEach
    void tearDown() {
        client.close();
        phone.close();
    }

    @Test
    void initializeNegotiatesTheProtocolAndListsTools() throws Exception {
        JsonNode init = client.initialize().get("result");
        assertThat(init.path("protocolVersion").asText()).isEqualTo("2025-11-25");
        assertThat(init.path("serverInfo").path("name").asText()).isEqualTo("softphone-mcp");
        assertThat(init.path("capabilities").has("tools")).isTrue();
        assertThat(init.path("instructions").asText()).contains("start_call");

        JsonNode older = client.request("initialize", McpTestClient.json("""
                {"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"old"}}"""), T);
        assertThat(older.path("result").path("protocolVersion").asText()).isEqualTo("2025-03-26");
        JsonNode unknown = client.request("initialize", McpTestClient.json("""
                {"protocolVersion":"1999-01-01","capabilities":{}}"""), T);
        assertThat(unknown.path("result").path("protocolVersion").asText()).isEqualTo("2025-11-25");

        JsonNode tools = client.request("tools/list", null, T).path("result").path("tools");
        List<String> names = new ArrayList<>();
        tools.forEach(t -> {
            names.add(t.path("name").asText());
            assertThat(t.path("inputSchema").path("type").asText()).isEqualTo("object");
            assertThat(t.path("description").asText()).isNotBlank();
        });
        assertThat(names).containsExactly("start_call", "answer_call", "get_call", "wait_for_call", "listen",
                "send_text", "send_dtmf", "hangup", "list_calls", "get_diagnostics");
        assertThat(client.request("ping", null, T).path("result").isObject()).isTrue();
    }

    @Test
    void protocolErrorsAndToolErrorsAreReportedDifferently() throws Exception {
        client.initialize();
        client.sendRaw("{not json");
        client.sendRaw("{\"jsonrpc\":\"2.0\",\"id\":99,\"method\":\"no/such\"}");
        assertThat(client.response(99).get(5, TimeUnit.SECONDS).path("error").path("code").asInt()).isEqualTo(-32601);
        OutboundWait.until(() -> client.rawLines().stream().anyMatch(l -> l.contains("-32700")));

        JsonNode unknownTool = client.request("tools/call", McpTestClient.json("{\"name\":\"fly\",\"arguments\":{}}"), T);
        assertThat(unknownTool.path("error").path("code").asInt()).isEqualTo(-32602);

        JsonNode noCall = client.tool("get_call", "{\"call_id\":\"call-0000000000\"}", T);
        assertThat(noCall.path("isError").asBoolean()).isTrue();
        assertThat(noCall.path("content").get(0).path("text").asText()).contains("no call call-0000000000");

        JsonNode typo = client.tool("start_call", "{\"destinaton\":\"bob\"}", T);
        assertThat(typo.path("isError").asBoolean()).isTrue();
        assertThat(typo.path("content").get(0).path("text").asText()).contains("unknown argument 'destinaton'");

        JsonNode badDigits = client.tool("send_dtmf", "{\"call_id\":\"call-0000000000\",\"digits\":\"12x\"}", T);
        assertThat(badDigits.path("isError").asBoolean()).isTrue();
    }

    @Test
    void aWholeConversationOverTheLoopbackLine() throws Exception {
        client.initialize();
        JsonNode started = client.tool("start_call", "{\"destination\":\"echo\"}", T).path("structuredContent");
        assertThat(started.path("answered").asBoolean()).isTrue();
        assertThat(started.path("state").asText()).isEqualTo("connected");
        String id = started.path("call_id").asText();

        JsonNode greeting = client.tool("listen", "{\"call_id\":\"" + id + "\",\"silence_seconds\":1}", T)
                .path("structuredContent");
        assertThat(greeting.path("outcome").asText()).isEqualTo("silence");
        assertThat(greeting.path("transcript").asText()).isEqualTo(LoopbackSoftphone.GREETING);

        JsonNode said = client.tool("send_text", "{\"call_id\":\"" + id + "\",\"text\":\"testing one two\"}", T)
                .path("structuredContent");
        assertThat(said.path("status").asText()).isEqualTo("completed");
        JsonNode echo = client.tool("listen", "{\"call_id\":\"" + id + "\",\"silence_seconds\":1}", T)
                .path("structuredContent");
        assertThat(echo.path("transcript").asText()).isEqualTo("testing one two");

        JsonNode dtmf = client.tool("send_dtmf", "{\"call_id\":\"" + id + "\",\"digits\":\"12#\"}", T);
        assertThat(dtmf.path("isError").asBoolean()).isFalse();

        JsonNode events = client.tool("get_call", "{\"call_id\":\"" + id + "\",\"max_events\":500}", T)
                .path("structuredContent");
        List<String> types = new ArrayList<>();
        events.path("events").forEach(e -> types.add(e.path("type").asText()));
        assertThat(types).contains("state_changed", "media_started", "transcript_final", "listen_completed",
                "text_completed");
        long next = events.path("next_sequence").asLong();
        JsonNode nothingNew = client.tool("get_call", "{\"call_id\":\"" + id + "\",\"after_sequence\":" + next + "}", T)
                .path("structuredContent");
        assertThat(nothingNew.path("events").size()).isZero();

        JsonNode diag = client.tool("get_diagnostics", "{}", T).path("structuredContent");
        assertThat(diag.path("profile").asText()).isEqualTo("loopback");
        assertThat(diag.path("active_calls").get(0).path("media").path("packets_received").asLong()).isPositive();
        assertThat(diag.path("active_calls").get(0).path("media").path("dtmf_sent").asLong()).isEqualTo(3);

        JsonNode hung = client.tool("hangup", "{\"call_id\":\"" + id + "\"}", T).path("structuredContent");
        assertThat(hung.path("state").asText()).isEqualTo("ended");
        assertThat(hung.path("end").path("reason").asText()).isEqualTo("local_hangup");

        JsonNode list = client.tool("list_calls", "{}", T).path("structuredContent");
        assertThat(list.path("active").size()).isZero();
        assertThat(list.path("recently_ended").get(0).path("call_id").asText()).isEqualTo(id);
    }

    @Test
    void cancellingListenStopsListeningButKeepsTheCall() throws Exception {
        client.initialize();
        String id = startAndSkipGreeting();
        long listenId = client.sendTool("listen", "{\"call_id\":\"" + id + "\",\"no_speech_timeout_seconds\":60}", "p1");
        Thread.sleep(300);
        client.notify("notifications/cancelled", McpTestClient.json("{\"requestId\":" + listenId + ",\"reason\":\"user\"}"));

        JsonNode waited = client.tool("wait_for_call", "{\"call_id\":\"" + id + "\",\"after_sequence\":0,\"timeout_seconds\":5}", T)
                .path("structuredContent");
        OutboundWait.until(() -> {
            try {
                JsonNode c = client.tool("get_call", "{\"call_id\":\"" + id + "\",\"max_events\":500}", T).path("structuredContent");
                for (JsonNode e : c.path("events")) {
                    if (e.path("type").asText().equals("listen_completed")
                            && e.path("result").path("outcome").asText().equals("cancelled")) {
                        return true;
                    }
                }
                return false;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(waited.path("state").asText()).isEqualTo("connected");
        assertThatThrownBy(() -> client.response(listenId).get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
        client.tool("hangup", "{\"call_id\":\"" + id + "\"}", T);
    }

    @Test
    void hangupDuringALongListenEndsTheListenAndProgressIsReported() throws Exception {
        client.initialize();
        String id = startAndSkipGreeting();
        long listenId = client.sendTool("listen", "{\"call_id\":\"" + id + "\",\"no_speech_timeout_seconds\":60}", "tok");
        client.tool("send_text", "{\"call_id\":\"" + id + "\",\"text\":\"are you there\",\"wait\":false}", T);
        OutboundWait.until(() -> client.notifications().stream()
                .anyMatch(n -> n.path("params").path("message").asText().equals("heard: are you there")));

        JsonNode hung = client.tool("hangup", "{\"call_id\":\"" + id + "\"}", T).path("structuredContent");
        assertThat(hung.path("state").asText()).isEqualTo("ended");
        JsonNode listen = client.response(listenId).get(10, TimeUnit.SECONDS).path("result").path("structuredContent");
        assertThat(listen.path("outcome").asText()).isIn("call_ended", "silence");
        assertThat(client.notifications()).allSatisfy(n -> {
            assertThat(n.path("method").asText()).isEqualTo("notifications/progress");
            assertThat(n.path("params").path("progressToken").asText()).isEqualTo("tok");
        });
    }

    @Test
    void incomingCallsAreFoundAnsweredAndHungUp() throws Exception {
        client.initialize();
        long waitId = client.sendTool("wait_for_call", "{\"timeout_seconds\":10}", null);
        Thread.sleep(200);
        var remote = phone.peer().call("sip:softphone@127.0.0.1:" + phone.runtime().sipPort());
        JsonNode incoming = client.response(waitId).get(15, TimeUnit.SECONDS).path("result").path("structuredContent");
        assertThat(incoming.path("timed_out").asBoolean()).isFalse();
        assertThat(incoming.path("direction").asText()).isEqualTo("inbound");
        String id = incoming.path("call_id").asText();

        JsonNode answered = client.tool("answer_call", "{\"call_id\":\"" + id + "\"}", T).path("structuredContent");
        assertThat(answered.path("state").asText()).isEqualTo("connected");
        phone.peer().await(remote.answered(), Duration.ofSeconds(5));
        client.tool("hangup", "{\"call_id\":\"" + id + "\"}", T);
        assertThat(phone.peer().await(remote.ended(), Duration.ofSeconds(5))).isEqualTo("BYE");

        JsonNode none = client.tool("wait_for_call", "{\"timeout_seconds\":0.2}", T).path("structuredContent");
        assertThat(none.path("timed_out").asBoolean()).isTrue();
    }

    @Test
    void closingStdinHangsUpEveryCall() throws Exception {
        client.initialize();
        client.tool("start_call", "{\"destination\":\"one\"}", T);
        client.tool("start_call", "{\"destination\":\"two\"}", T);
        assertThat(phone.activeCalls()).hasSize(2);
        client.closeInput(Duration.ofSeconds(20));
        assertThat(phone.activeCalls()).isEmpty();
    }

    @Test
    void stdoutCarriesOnlyJsonRpc() throws Exception {
        client.initialize();
        client.tool("list_calls", "{}", T);
        for (String line : client.rawLines()) {
            assertThat(McpTestClient.json(line).path("jsonrpc").asText()).isEqualTo("2.0");
        }
    }

    private String startAndSkipGreeting() throws Exception {
        String id = client.tool("start_call", "{\"destination\":\"echo\"}", T).path("structuredContent")
                .path("call_id").asText();
        client.tool("listen", "{\"call_id\":\"" + id + "\",\"silence_seconds\":1}", T);
        return id;
    }

    /** Polls a condition for up to ten seconds. */
    static final class OutboundWait {
        static void until(java.util.function.BooleanSupplier condition) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!condition.getAsBoolean()) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("condition not met in 10 s");
                }
                Thread.sleep(50);
            }
        }
    }
}
