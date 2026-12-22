# 004 SIP Adapter Boundary

- Status: approved
- Spec number: 004
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-19 (with WD-SIP-20, WD-SIP-21)

## Context

JAIN SIP RI is the only maintained Java SIP stack the project can use without writing one. Its API leaks `javax.sip` types everywhere, and the legacy code exposed them in public interfaces.

## Problem

If JAIN types reach the call runtime or front ends, replacing or upgrading the stack becomes a rewrite.

## Goals

- JAIN SIP used only behind narrow interfaces
- correct initial INVITE construction (WD-SIP-20)
- a complete SDP model with a parser (WD-SIP-21)

## Non-goals

- writing a new SIP stack
- SIP over TLS (WD-SIP-37)

## Decision

- `runtime.sip` defines `SipAdapter`, `SipCallListener` and `SipAdapterListener` with only strings, `CallId` and `CallEnd`. `runtime.sip.jain.JainSipAdapter` is the only implementation; `ArchitectureTest` fails if `javax.sip` appears outside `runtime.sip.jain`.
- The adapter handles: INVITE with SDP; provisional and final responses; ACK; BYE both ways; CANCEL (deferred until a provisional arrives, and a 200 that crosses a CANCEL is ACKed then BYEd); digest authentication for 401 and 407 with at most two attempts; REGISTER with refresh at min(80% of expiry, expiry minus 30 s), retry after 60 s on failure, and unregister on close; inbound INVITE answered with 180 then 200, declined with 603; inbound CANCEL answered with 487; OPTIONS answered with 200.
- `RequestFactory` builds the INVITE with a From tag, no To tag, a `z9hG4bK` branch, Contact, Allow, User-Agent and the SDP body.
- SDP lives in `runtime.media.sdp`: `SessionDescription` encodes and parses RFC 4566 (v, o, s, c, t, m, a), and `MediaOffer` does offer and answer for audio codecs and telephone-event.
- JAIN's logging goes to SLF4J. SIP message trace is off unless `diagnostics.sip-trace` is set, and it redacts `Authorization` and `Proxy-Authorization`.

## Consequences

The runtime and front ends compile without JAIN on their API surface. The test kit's SIP peer also uses JAIN, but only privately.
