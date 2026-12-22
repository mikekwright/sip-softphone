# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

The injection queue in `RuntimeCallSession` and the request and event types in core.

## Steps

1. Write the request, status, mode and handle types.
2. Write the playback queue, interrupt and barge-in.
3. Feed synthesised frames to the media source.

## Verification

- `TextInjectionTest` (8 cases on virtual time): queue order, interrupt, barge-in, synthesis failure, call ending, not connected.
- `MediaAndInboundTest` checks the peer receives voiced audio.
