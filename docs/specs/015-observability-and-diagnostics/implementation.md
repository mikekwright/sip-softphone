# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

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
