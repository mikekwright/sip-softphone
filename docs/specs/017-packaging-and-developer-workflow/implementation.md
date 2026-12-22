# Implementation

- Status: implemented, merged in mikekwright/sip-softphone#8 (2026-12-22)

## Scope

`application` set-up in the front ends, jar manifest, CI workflow, README.

## Steps

1. Configure the launchers.
2. Add the CI workflow and delete `wercker.yml`.
3. Rewrite the README.

## Verification

- CI passes on the pull request.
- Both launchers run with `--profile loopback`.
