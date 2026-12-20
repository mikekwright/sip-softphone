# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

`sample-client`: `TuiMain`, `Commands`, `Console`.

## Steps

1. Write `Commands` over the shared API.
2. Write `TuiMain` with JLine.
3. Delete the Kotlin sample.

## Verification

- `CommandsTest` against the loopback line: a whole call with speech, listen, DTMF, status and hangup; an incoming call; error messages.
- Manual run: `softphone-tui --profile loopback`.
