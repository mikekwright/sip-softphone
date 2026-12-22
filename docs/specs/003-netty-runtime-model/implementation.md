# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

`SessionExecutor`, `NettySessionExecutor`, `EventLog`, `RuntimeCallSession`, `SoftphoneRuntime` in `softphone-runtime`.

## Steps

1. Write the executor abstraction and its Netty implementation.
2. Write the event log with bounded history and drop-and-notify subscribers.
3. Build `RuntimeCallSession` around the state machine from spec 011.
4. Build `SoftphoneRuntime` with a builder so tests can inject SIP, media, speech and executors.

## Verification

- `EventLogTest` covers ordering, history and lag notification.
- `ListenUntilSilenceTest` and `TextInjectionTest` run on virtual time.
- End-to-end tests in `OutboundCallTest` and `MediaAndInboundTest` run on real event loops.
