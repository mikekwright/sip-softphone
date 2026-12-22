# 015 Observability and Diagnostics

- Status: approved
- Spec number: 015
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-34

## Context

When a call misbehaves the operator needs to know whether signalling, media or speech is at fault, across the runtime and the MCP boundary.

## Problem

Logs without correlation are hard to follow when several calls run at once, and some failures (one-way audio) leave no error at all.

## Goals

- every log line for a call carries its call id
- every lifecycle change is logged and published as an event
- a snapshot that shows media health without a packet capture
- no secrets in any of it

## Non-goals

- metrics exporters and tracing backends

## Decision

- SLF4J everywhere, Logback at runtime. The MDC key `callId` is set around every call task and JAIN callback. Front ends write logs to stderr.
- INFO logs every state change with its end reason, start and stop, registration, and listen results. WARN covers media, INVITE and transcription failures.
- SIP message trace (`diagnostics.sip-trace`, on by default in dev) goes to logger `sip.trace` with digest credentials redacted.
- `SoftphoneRuntime.diagnostics()` returns `RuntimeDiagnostics`: profile, account, SIP address and port, registration, uptime, and per call `CallDiagnostics` (state, timestamps, end, last event sequence, subscriber count, dropped events, and RTP packets sent, received, lost, discarded, plus DTMF sent and received).
- MCP exposes it as `get_diagnostics`; the TUI as `status`.
- Config values that are secrets are `Secret` objects whose `toString` is redacted.

## Consequences

One-way audio shows up as packets sent but none received. Slow MCP clients show up as dropped events.
