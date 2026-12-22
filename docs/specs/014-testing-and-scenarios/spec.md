# 014 Testing and Scenarios

- Status: approved
- Spec number: 014
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-33 (with WD-SIP-35)

## Context

Telephony is hard to test against real providers: accounts cost money, networks are flaky, and timing makes failures intermittent.

## Problem

The project needs tests that cover real SIP and RTP behaviour, run offline in seconds, and stay deterministic for timing rules.

## Goals

- end-to-end tests over real UDP on localhost
- deterministic tests for timers
- a scriptable peer for reproducible SIP flows (WD-SIP-35)
- scenario documents that say what each behaviour should look like and which test proves it

## Decision

- Unit tests per module with JUnit 6 and AssertJ.
- `softphone-testkit` provides:
  - `SipTestPeer`: an in-process SIP endpoint on JAIN SIP that can answer, reject with any status, never answer, ring for a while, play audio, echo, stay silent, hang up after a delay, demand digest auth for INVITE and REGISTER, place calls to the softphone, and send and record DTMF. It keeps a message log (`RECV INVITE`, `SEND 180`, `AUTH OK`).
  - `VirtualTimeExecutor` for timer-driven logic.
  - `LoopbackSpeech`, which maps tone-encoded text back to text, so speech round trips need no service.
  - `LoopbackSoftphone`, the `loopback` profile used by tests, demos and CI.
- Test levels: unit (codecs, SDP, config, state machine), virtual-time session tests (listen, text injection), end-to-end runtime tests against the peer, and front-end tests that drive the MCP server and TUI against the loopback line.
- `docs/scenarios/` holds one document per user-visible behaviour, each naming its tests.
- Tests that need real providers are out of the default build.

## Consequences

The whole suite runs in a few minutes on a laptop or CI with no network. Interoperability with real PBXs still needs manual checks, listed in the guidance docs.
