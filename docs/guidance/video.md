# Video calls

Status: idea (WD-SIP-38). Not planned.

## Recommendation

Keep video out of scope. The project's purpose is voice conversations driven by text: an LLM listens and speaks. Video adds no value to that loop today, and it costs more than everything built so far.

## What it would take

- SDP offer and answer for a second media line (`m=video`) with H.264 or VP8.
- An RTP video pipeline: packetisation (RFC 6184 for H.264), jitter buffer, key-frame requests (RTCP PLI and FIR), bandwidth adaptation.
- A video codec. Java has none built in, so this means a native library (for example FFmpeg through JavaCPP), which breaks the pure-Java build.
- Something for an MCP client to do with frames: periodic still images as MCP image content is the only practical shape.
- Much more bandwidth (0.5 to 2 Mbit/s) and NAT trouble.

## If it comes back

Start with receive-only video that hands an occasional key frame to the client as an image. Write a spec first; it touches specs 002, 004 and 005.
