# Implementation

- Status: implemented, merged in mikekwright/sip-softphone#8 (2026-12-22)

## Scope

The `softphone-core` module.

## Steps

1. Write the value types (ids, requests, ends, options) as validated records.
2. Write `Softphone`, `CallSession` and the listener interfaces.
3. Write the event records with stable `type()` names.
4. Unit-test validation rules.

## Verification

- `ValueTypesTest` covers validation of ids, requests and options.
- The module has no dependencies; `checkModuleBoundaries` and `ArchitectureTest` keep it that way.
