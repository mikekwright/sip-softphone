# Implementation

- Status: implemented, merged in mikekwright/sip-softphone#8 (2026-12-22)

## Scope

`softphone-testkit`, the test suites, and `docs/scenarios/`.

## Steps

1. Write the SIP test peer and peer behaviours.
2. Write virtual time and loopback speech.
3. Write the end-to-end and front-end tests.
4. Write the scenario documents.

## Verification

- `./gradlew build` runs every level.
- Each scenario document lists the tests that prove it.
