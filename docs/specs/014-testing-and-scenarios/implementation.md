# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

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
