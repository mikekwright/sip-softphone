# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

Root and buildSrc build files, the wrapper, the version catalog, and the removal of the legacy build.

## Steps

1. Regenerate the wrapper for Gradle 9.9.4 and record the checksum.
2. Add the version catalog and the convention plugin in buildSrc.
3. Replace the root build with a minimal one that only adds `verifyAll`.
4. Drop log4j, Kotlin, Scala and Maven-era plugins.

## Verification

- `./gradlew build` passes on JDK 21 with `-Werror`.
- `./gradlew dependencies` shows no log4j 1.x.
- CI runs the same command (`.github/workflows/build.yml`).
