# 07 Incoming calls and DTMF

## Story

Someone calls the softphone, or the client needs to work an IVR menu.

## Incoming calls

- The softphone answers INVITE with 180 Ringing and announces the call to listeners once it is RINGING.
- MCP: `wait_for_call` without a `call_id` returns the ringing call; `answer_call` answers it with 200 OK and waits for media; `hangup` on a ringing inbound call declines it with 603.
- TUI: prints "Incoming call from ..."; `answer` picks it up.
- If the caller cancels first, the softphone answers 487 and the call ends as `cancelled`.
- If nobody answers within `calls.ring-timeout`, the call ends as `no_answer`.

## DTMF

- `send_dtmf {"digits": "12#"}` sends each digit as RFC 4733 telephone-events (100 ms each, 60 ms apart) and returns when all are sent.
- Digits the remote presses arrive as `dtmf_received` events and show in the TUI as "remote pressed 5".
- DTMF needs the remote to accept telephone-event in SDP; otherwise `send_dtmf` fails with a clear message.

## Proven by

- `MediaAndInboundTest`: `inboundCallRingsAndIsAnswered`, `inboundCallCanBeDeclinedAndCallerCanCancel`, `dtmfBothWays`
- `McpServerTest.incomingCallsAreFoundAnsweredAndHungUp`
- `CommandsTest.incomingCallIsAnnouncedAndAnswered`
- `DiagnosticsTest` (DTMF counters)
