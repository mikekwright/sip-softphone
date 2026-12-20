# Architecture Overview

## What the system is

A Java 21 SIP softphone with one shared call API and two front ends:

- `softphone-mcp`: a stdio-only MCP server for LLM clients
- `softphone-tui` (module `sample-client`): a line-oriented terminal client

Direction (WD-SIP-8): both, layered. The MCP server and TUI are the products. The shared core is kept clean enough to embed, but it is not published to Maven Central yet.

## Capabilities

- outbound and inbound calls over UDP or TCP, with digest authentication and registration
- G.711 audio and RFC 4733 DTMF both ways
- speech-to-text of the remote side and text-to-speech into the call, through OpenAI-compatible endpoints or offline fakes
- listen until the remote has been silent for 3 seconds (configurable)
- long-lived calls that MCP clients address across many tool calls, with resumable event streams
- diagnostics with per-call RTP counters
- a loopback profile where everything runs in-process

## Layers

```text
 softphone-mcp            sample-client (softphone-tui)
        \                      /
         \                    /
          softphone-testkit  (Softphones launcher, LoopbackSoftphone, SipTestPeer)
                  |
          softphone-runtime  (SoftphoneRuntime facade)
            |-- runtime            sessions, executors, event log, diagnostics
            |-- runtime.sip        SipAdapter interfaces
            |   `-- sip.jain       JAIN SIP RI implementation (the only javax.sip user)
            |-- runtime.media      RTP, G.711, DTMF, voice activity
            |   `-- media.sdp      SDP model, parser, offer/answer
            |-- runtime.speech     transcribers and synthesizers
            `-- runtime.config     keys, profiles, secrets
                  |
          softphone-core     Softphone, CallSession, events, state machine (JDK only)
```

## Threading

Each call is confined to one Netty event loop (spec 003). State changes, timers and RTP for that call run there. JAIN SIP callbacks and front-end calls are posted onto it. Speech HTTP calls and event delivery run on virtual threads. Event subscribers have bounded queues; a slow one loses events and is told which (`onLagged`), and can fetch them from history.

## Call flow (outbound)

1. A front end calls `Softphone.startCall`. The runtime creates a session and opens an RTP socket.
2. The JAIN adapter sends INVITE with an SDP offer (PCMU, PCMA, telephone-event), retrying once with credentials on 401 or 407.
3. Provisional responses move the call to RINGING. A 200 OK with an SDP answer moves it to CONNECTED and starts media.
4. Inbound audio goes through voice activity detection to the transcriber, which publishes transcript events. `listen` gathers them until silence.
5. `sendText` synthesises speech and plays it as the outbound frame source. `sendDtmf` queues telephone-events.
6. `hangup` sends BYE (or CANCEL while ringing). The call ends with a recorded `CallEnd` reason.

## Specs

Every design decision above has a numbered spec in `docs/specs/`. See `docs/specs/README.md` for the index and status.
