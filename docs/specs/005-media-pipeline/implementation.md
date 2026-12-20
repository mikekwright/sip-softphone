# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

`runtime.media`: `AudioCodec`, `G711`, `RtpPacket`, `TelephoneEvent`, `VoiceActivityDetector`, `Pcm`, `MediaChannel`, `RtpMediaChannel`, `MediaStats`.

## Steps

1. Write the codec, packet and telephone-event encoders.
2. Write the RTP channel and its ticker.
3. Write the voice activity detector.
4. Wire media into `RuntimeCallSession` once SDP is negotiated.

## Verification

- `MediaCodecTest` covers G.711, RTP and telephone-event encoding.
- `MediaAndInboundTest` sends audio and DTMF both ways against the test peer.
- `DiagnosticsTest` checks the counters.
