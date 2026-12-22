# 01 Happy path call

## Story

A client calls a number, hears the greeting, says something, hears the answer and hangs up.

## Steps and expected behaviour

1. `start_call {"destination": "echo"}` returns with `state: connected` and `answered: true`. Events so far: `state_changed` to dialing, ringing, connected, then `media_started` with the codec.
2. `listen {"call_id": ..., "silence_seconds": 1}` returns `outcome: silence` and the greeting as `transcript`.
3. `send_text {"text": "testing one two"}` returns `status: completed` once playback finishes.
4. `listen` returns `transcript: "testing one two"` (the loopback line echoes).
5. `hangup` returns `state: ended`, `end.reason: local_hangup`. The peer receives BYE and answers 200.
6. `list_calls` shows the call under `recently_ended`.

## Variations

- Via the TUI: `call echo`, `listen`, `say ...`, `listen`, `hangup`.
- Via the runtime directly: `Softphone.startCall`, `connected().get()`, `hangup().get()`.

## Proven by

- `OutboundCallTest.callRingsConnectsAndHangsUp` (runtime, against `SipTestPeer`)
- `MediaAndInboundTest.injectedTextReachesThePeerAndEchoComesBackAsTranscript`
- `McpServerTest.aWholeConversationOverTheLoopbackLine`
- `CommandsTest.callSpeakListenPressDigitsAndHangUp`
