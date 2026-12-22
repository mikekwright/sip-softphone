# 007 Text Injection

- Status: approved
- Spec number: 007
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-28

## Context

The client talks to the remote party by sending text, which the softphone speaks into the call.

## Problem

Several texts can be sent while one is still playing, the remote may start talking, and the call may end mid-sentence. Each case needs defined behaviour and a visible status.

## Goals

- a handle per text with a final status
- queueing by default, with a way to replace what is playing
- optional barge-in when the remote starts talking
- clean failure when the call ends

## Non-goals

- SSML or voice selection per request (the voice comes from configuration)

## Decision

- `CallSession.sendText(TextInjectionRequest)` returns a `TextInjection` with an `InjectionId`, a current `status` and a `completion` future. Text is 1 to 4000 characters.
- Status moves QUEUED, then PLAYING, then one of COMPLETED, INTERRUPTED or FAILED. Each change is published as a `TextInjectionEvent` (`text_queued`, `text_playing`, `text_completed` and so on).
- `InjectionMode.QUEUE` plays after everything already queued. `InjectionMode.INTERRUPT` marks everything queued and playing as INTERRUPTED and plays the new text next.
- `bargeIn = true` interrupts the text when voice activity starts on the remote side.
- Synthesis runs off the event loop. If the text is interrupted while synthesising, its audio is discarded.
- Sending text on a call that is not connected gives FAILED with the reason in `detail`. Text still queued or playing when the call ends is INTERRUPTED with detail "call ended".

## Consequences

A client can fire several texts and follow them by id, or wait on one. Playback blocks nothing else on the call: listen, DTMF and hangup all work while text plays.
