# Implementation

- Status: implemented, merged in mikekwright/sip-softphone#8 (2026-12-22)

## Scope

The injection queue in `RuntimeCallSession` and the request and event types in core.

## Steps

1. Write the request, status, mode and handle types.
2. Write the playback queue, interrupt and barge-in.
3. Feed synthesised frames to the media source.

## Verification

- `TextInjectionTest` (8 cases on virtual time): queue order, interrupt, barge-in, synthesis failure, call ending, not connected.
- `MediaAndInboundTest` checks the peer receives voiced audio.
