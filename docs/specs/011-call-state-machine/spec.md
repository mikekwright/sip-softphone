# 011 Call State Machine

- Status: approved
- Spec number: 011
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-17

## Context

Outbound and inbound calls go through the same few states, and many triggers (responses, timers, local and remote hangups) can arrive in any order.

## Problem

Without one table of legal transitions, call handling becomes a set of special cases.

## Goals

- one explicit table of states, triggers and transitions
- a recorded reason for every end
- tests that cover every pair

## Decision

- States: CREATED, DIALING, RINGING, CONNECTED, ENDING, ENDED, FAILED. ENDED and FAILED are terminal.
- `CallStateMachine` holds an exported transition table keyed by state and `CallTrigger`. Firing a trigger not in the table throws `IllegalCallTransitionException`; the runtime checks `canFire` first and logs ignored triggers.
- Every terminal transition carries a `CallEnd`: an `EndReason` (LOCAL_HANGUP, REMOTE_HANGUP, CANCELLED, REJECTED, BUSY, NO_ANSWER, AUTH_FAILED, NETWORK_ERROR, MAX_DURATION, ERROR and so on), an optional SIP status and detail. `CallEnd.fromFinalResponse` maps SIP failure codes.
- The end recorded when entering ENDING wins at the terminal transition, so a hangup that is then confirmed by the remote still reads as a local hangup.
- Defaults: a local hangup before answer on an outbound call is CANCELLED; a timeout is NO_ANSWER before answer and MAX_DURATION after.

## Consequences

Behaviour for odd orderings (a 200 crossing a CANCEL, a BYE during teardown) is decided once in the table, and each is tested.
