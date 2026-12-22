# 02 Remote hangup

## Story

The other side hangs up while the call is connected, perhaps in the middle of a listen or while text is playing.

## Expected behaviour

- The softphone answers the BYE with 200 OK.
- The call moves CONNECTED to ENDED with `end.reason: remote_hangup`; one `state_changed` event records it.
- A running `listen` completes with `outcome: call_ended` and whatever transcript it had.
- Text that was queued or playing finishes as `interrupted` with `detail: "call ended"`.
- Media stops; the RTP socket is closed.
- MCP `wait_for_call` with `until_state: ended` returns `wait_outcome: met`.
- The TUI prints `call-...: ended (remote hangup)` and the prompt drops back to `softphone>` if it was the current call.

## Proven by

- `OutboundCallTest` (remote hangup case)
- `ListenUntilSilenceTest` (call ends during listen)
- `TextInjectionTest.textOnACallThatIsNotConnectedFails` (text after the call ended)
- `CommandsTest.incomingCallIsAnnouncedAndAnswered` (peer hangs up)
