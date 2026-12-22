# Implementation

- Status: implemented, merged in mikekwright/sip-softphone#8 (2026-12-22)

## Scope

`CallState`, `CallTrigger`, `CallTransition`, `CallEnd`, `EndReason`, `CallStateMachine` in core.

## Steps

1. Write the table and the machine.
2. Drive `RuntimeCallSession` only through it.

## Verification

- `CallStateMachineTest` checks every state and trigger pair against the table, plus end-reason rules.
