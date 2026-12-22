# Implementation

- Status: implemented, merged in mikekwright/sip-softphone#8 (2026-12-22)

## Scope

Logging conventions, `RuntimeDiagnostics`, `CallDiagnostics`, `MediaStats`, the MCP and TUI views.

## Steps

1. Add MDC and lifecycle logging.
2. Add SIP trace with redaction.
3. Add media and event counters and the snapshot.
4. Expose the snapshot in both front ends.

## Verification

- `DiagnosticsTest` checks the snapshot during and after a call.
- `RequestFactoryTest` checks trace redaction.
- `McpServerTest` and `CommandsTest` check the front-end views.
