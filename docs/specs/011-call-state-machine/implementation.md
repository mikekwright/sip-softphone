# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

`CallState`, `CallTrigger`, `CallTransition`, `CallEnd`, `EndReason`, `CallStateMachine` in core.

## Steps

1. Write the table and the machine.
2. Drive `RuntimeCallSession` only through it.

## Verification

- `CallStateMachineTest` checks every state and trigger pair against the table, plus end-reason rules.
