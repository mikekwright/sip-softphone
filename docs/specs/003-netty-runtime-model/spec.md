# 003 Netty Runtime Model

- Status: approved
- Spec number: 003
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-18

## Context

A call has timers (ring timeout, maximum duration, listen silence), a 20 ms media clock, SIP callbacks from JAIN's own threads and requests from front-end threads. The legacy code had no threading model.

## Problem

Without one rule for which thread touches call state, races between a hangup, a final response and a timer are inevitable.

## Goals

- one thread at a time touches a call's state
- timers and media share that thread
- slow event consumers cannot stall a call
- tests can run timers on virtual time

## Non-goals

- a Netty-based SIP stack (JAIN SIP RI keeps its own transport, see spec 004)

## Decision

- Each call is confined to one `SessionExecutor`, backed by a Netty `EventLoop` from a shared `MultiThreadIoEventLoopGroup` (`NioIoHandler`). All state changes, timers and RTP for that call run there.
- JAIN SIP callbacks are marshalled onto the call's executor before they touch state.
- Public methods on `CallSession` are safe from any thread: they post work to the executor and return futures.
- Each call has an `EventLog`: a bounded history (for `history(after)`) and per-subscriber bounded queues, drained on virtual threads. A full queue drops events and later calls `onLagged`, so the call never waits on a consumer.
- `SoftphoneRuntime` owns the loop group, the SIP adapter, the speech backends and the call registry. It keeps the last 50 ended calls for lookups.
- Tests swap in `VirtualTimeExecutor` (test kit) to drive timers deterministically.

## Consequences

Call logic is single-threaded and simple to reason about. Blocking work (HTTP speech calls) must never run on an event loop; it runs on virtual threads and posts results back.
