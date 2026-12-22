# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

The listen operation in `RuntimeCallSession` and its options and result in core.

## Steps

1. Write the options and result types.
2. Write the listen state machine on the call executor.
3. Expose it through MCP `listen` and the TUI `listen` command.

## Verification

- `ListenUntilSilenceTest` (8 cases on virtual time): silence after speech, pauses shorter than the window, no speech, max duration, cancel, call ended, superseded, late transcript grace.
