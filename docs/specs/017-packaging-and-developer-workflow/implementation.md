# Implementation

- Status: implemented, merged in mikekwright/sip-softphone#8 (2026-12-22)

## Scope

`application` set-up in the front ends, jar manifest, CI workflow, README.

## Steps

1. Configure the launchers.
2. Add the CI workflow and delete `wercker.yml`.
3. Rewrite the README.
4. WD-SIP-49 amendment: change the workflow trigger to `workflow_dispatch` only, remove the required status checks from `master` branch protection (a repository setting, applied by Mike), and update the README and `docs/architecture/tooling-and-build.md`.

## Verification

- A manual run of `build` passes (originally: CI passes on the pull request).
- After the WD-SIP-49 amendment, a push or pull request starts no workflow run.
- Both launchers run with `--profile loopback`.
