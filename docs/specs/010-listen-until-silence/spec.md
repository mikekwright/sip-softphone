# 010 Listen Until Silence

- Status: approved
- Spec number: 010
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-29

## Context

Conversational use needs turn-taking: say something, then wait until the other side has finished answering. The brief asks for completion after 3 seconds of silence.

## Problem

"Silence" has to be defined against both audio and transcripts, and the listen must end sensibly when nobody speaks, when someone talks forever, or when the call ends.

## Goals

- a single `listen` that returns the remote's full answer
- deterministic, testable timing

## Non-goals

- semantic end-of-turn detection

## Decision

- `CallSession.listen(ListenOptions)` returns a `ListenResult`: `outcome`, joined `transcript`, `segments`, `elapsed` and `heardSpeech`.
- Options: `silence` (default 3 s), `noSpeechTimeout` (15 s), `maxDuration` (120 s). Configuration keys `listen.*` set the defaults.
- The silence clock starts only after speech has been heard. It runs while voice activity is off and no transcript is pending, and restarts on new speech or a new transcript segment.
- When silence is reached the listen waits up to 5 s for transcripts still in flight before completing, so the last words are not lost.
- Outcomes: `SILENCE`, `NO_SPEECH`, `MAX_DURATION`, `CANCELLED` (caller cancelled the future), `CALL_ENDED`, `SUPERSEDED` (a newer listen started). Only one listen runs per call.
- Each completed listen is also published as a `ListenCompleted` event.

## Consequences

A client's loop is simply send_text, then listen. The 3 s default suits phone conversations; IVRs that pause mid-menu may need a longer `silence`.
