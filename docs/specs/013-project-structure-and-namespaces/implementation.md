# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

Module layout, `settings.gradle`, the boundary check and `ArchitectureTest`.

## Steps

1. Create the five modules.
2. Add `checkModuleBoundaries` to the convention plugin.
3. Add `ArchitectureTest`.
4. Remove `lib` and the Kotlin sample.

## Verification

- `./gradlew check` runs the boundary check.
- `ArchitectureTest` passes.
