# 04 Listen until silence

## Story

After the client speaks, it waits for the full answer. The listen ends 3 seconds after the remote party stops talking.

## Rules

- The silence clock starts only after speech has been heard.
- Silence means voice activity is off and no transcript segment arrived. A pause shorter than the window does not end the listen.
- When the window is reached, transcripts still in flight get up to 5 s to arrive.
- If nobody speaks within `no_speech_timeout` (15 s), the outcome is `no_speech`.
- After `max_duration` (120 s) the outcome is `max_duration`.
- Cancelling the listen (MCP `notifications/cancelled`, or cancelling the future) gives `cancelled`; the call stays up.
- A new listen on the same call ends the old one with `superseded`.
- The call ending gives `call_ended`.

## Example

Remote says "hello" (0.0 to 0.8 s), pauses 1.5 s, says "how can I help" (2.3 to 3.4 s), then is quiet. With the default 3 s window, the listen completes at about 6.4 s with transcript "hello how can I help" and `outcome: silence`.

## Proven by

- `ListenUntilSilenceTest`, all on virtual time, so timings are exact
- `McpServerTest.cancellingListenStopsListeningButKeepsTheCall`
