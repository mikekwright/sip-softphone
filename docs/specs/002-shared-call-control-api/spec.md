# 002 Shared Call Control API

- Status: approved
- Spec number: 002
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-16

## Context

The MCP server and the TUI must drive calls the same way. The legacy `Softphone` and `Dialog` interfaces were stubs tied to JAIN SIP types.

## Problem

Without one API, each front end would grow its own call stack and the two would drift.

## Goals

- one small Java API for placing, answering, observing and ending calls
- no SIP, SDP, RTP or Netty types in it
- asynchronous by default, with results as `CompletableFuture`
- events that a remote client can page through and resume after a disconnect

## Non-goals

- the transport-specific shapes of MCP or TUI commands
- media and speech internals

## Decision

`softphone-core` (package `...softphone.core`) holds the API and depends on nothing.

- `Softphone`: `startCall(CallRequest)`, `findCall`, `activeCalls`, `registration`, `register`, `subscribe(SoftphoneListener)` for incoming calls and registration changes, `close`.
- `CallSession`: `id`, `direction`, `remoteParty`, `state`, `end`, `connected()`, `ended()`, `answer()`, `hangup()`, `listen(ListenOptions)`, `sendText(TextInjectionRequest)`, `sendDtmf(digits)`, `subscribe(CallEventListener)`, `history(afterSequence)`, `lastSequence()`.
- `CallId` values look like `call-` plus 10 hex characters. Call ids are not SIP Call-IDs.
- Events implement `CallEvent` (`callId`, `sequence`, `timestamp`, `type`): `CallStateChanged`, `MediaStarted`, `SpeechActivity`, `TranscriptEvent`, `DtmfReceived`, `TextInjectionEvent`, `ListenCompleted`. Sequences start at 1 and increase by one per call.
- `CallEventListener.onLagged(from, to)` tells a slow subscriber which sequences it missed, so it can fetch them with `history`.
- Calling an action on a call that cannot take it fails the future with `CallNotActiveException`; it never throws on the caller's thread for state reasons.

## Consequences

Front ends stay thin. Any new capability needs an API change here first, which keeps both front ends in step.
