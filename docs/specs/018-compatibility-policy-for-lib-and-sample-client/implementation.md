# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

Removal of `lib`, the new `sample-client`, and the stated policy.

## Steps

1. Port the useful legacy classes.
2. Remove `lib` and the Kotlin sample.
3. State the policy here and in the README.

## Verification

- `settings.gradle` has no `lib`.
- `ArchitectureTest` finds no Kotlin or Scala sources.
