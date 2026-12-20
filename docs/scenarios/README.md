# Scenarios

Scenario documents describe user-visible behaviour end to end and name the automated tests that prove it. They are not specs: specs (in `../specs/`) decide what to build; scenarios check that it behaves as promised. The testing strategy is spec 014.

| Scenario | Behaviour | Main tests |
|---|---|---|
| [01 Happy path](01-happy-path-call.md) | Call, talk, listen, hang up | `OutboundCallTest`, `McpServerTest.aWholeConversationOverTheLoopbackLine` |
| [02 Remote hangup](02-remote-hangup.md) | The other side ends the call | `OutboundCallTest`, `CommandsTest.incomingCallIsAnnouncedAndAnswered` |
| [03 Failures](03-call-failures.md) | Busy, rejected, no answer, bad credentials, cancel | `OutboundCallTest`, `RegistrationAndAuthTest`, `MediaAndInboundTest` |
| [04 Listen until silence](04-listen-until-silence.md) | Listening ends 3 s after the remote stops | `ListenUntilSilenceTest` |
| [05 Long-lived MCP session](05-long-lived-mcp-session.md) | Calls across many tool calls, cancel, disconnect | `McpServerTest` |
| [06 Text injection](06-text-injection.md) | Speaking text, queueing and interrupting | `TextInjectionTest`, `MediaAndInboundTest` |
| [07 Incoming calls and DTMF](07-incoming-calls-and-dtmf.md) | Answer, decline, keypad digits | `MediaAndInboundTest`, `McpServerTest.incomingCallsAreFoundAnsweredAndHungUp` |

## How to run

```bash
./gradlew build                         # all of them
./gradlew :softphone-runtime:test       # runtime scenarios
./gradlew :softphone-mcp:test           # MCP scenarios
```

Everything runs offline against the in-process SIP peer or the loopback line. Checks against a real PBX or provider are manual and listed in `../guidance/sip-best-practices.md`.
