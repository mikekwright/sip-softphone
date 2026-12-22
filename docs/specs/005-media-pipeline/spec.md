# 005 Media Pipeline

- Status: approved
- Spec number: 005
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-26

## Context

Speech in and out of a call needs RTP audio, and IVR menus need DTMF. The legacy code had no media at all.

## Problem

The project needs a media path that is simple, testable and good enough for speech recognition.

## Goals

- send and receive G.711 audio over RTP
- send and receive DTMF as RFC 4733 telephone-events
- detect when the remote is speaking
- expose counters for troubleshooting

## Non-goals

- wideband codecs (Opus, G.722), jitter buffers beyond reordering drops, echo cancellation
- SRTP (WD-SIP-37)

## Decision

- `RtpMediaChannel` binds a UDP socket from the configured port range on the call's event loop and runs a 20 ms ticker. Each tick sends one 160-sample frame from the current `FrameSource`, or silence.
- Codecs: PCMU and PCMA, in the order of `media.codecs`. telephone-event is offered as payload type 101.
- DTMF digits are queued and each is sent as 100 ms of events with three end packets, then a 60 ms gap. Received events are reported once per event timestamp.
- Inbound audio is decoded to 8 kHz 16-bit PCM and passed to the voice activity detector (-40 dBFS, 3 frames to start, 15 to stop) and the transcriber.
- Late or duplicate packets are dropped. Sequence gaps are counted as loss. Counters (sent, received, lost, discarded, DTMF) are exposed through spec 015's diagnostics.
- `Pcm` provides resampling and WAV reading and writing for speech backends.

## Consequences

Audio quality matches a narrowband phone. It is fine for speech recognition. Adding Opus later means adding a codec and an SDP mapping, not changing the pipeline.
