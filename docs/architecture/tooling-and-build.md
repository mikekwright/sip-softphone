# Tooling and Build

Specs 001 and 017 are the source of truth; this page summarises them.

## Baseline

- Java 21 through a Gradle toolchain
- Gradle 9.9.4 wrapper with a pinned checksum
- every dependency version in `gradle/libs.versions.toml`
- the `softphone.java-conventions` plugin in `buildSrc` applies to every module: `-Xlint:all -Werror`, JUnit Platform, JaCoCo, the module boundary check and jar manifest versions

## Main libraries

| Library | Use |
|---|---|
| JAIN SIP RI 1.3.0-91 | SIP stack, only inside `runtime.sip.jain` and the test peer |
| Netty 4.2 | event loops, timers, UDP for RTP |
| Jackson 2.23 | MCP JSON-RPC and speech API JSON |
| JLine 3.30 | terminal line editing |
| SLF4J 2 and Logback 1.5 | logging; Logback only at runtime |
| JUnit 6 and AssertJ 3.27 | tests |

## Commands

```bash
./gradlew build                                   # compile, test, boundary check
./gradlew verifyAll                               # check in every module
./gradlew :softphone-runtime:test --tests '*Outbound*'
./gradlew :softphone-mcp:installDist :sample-client:installDist
TEST_LOG_LEVEL=DEBUG ./gradlew :softphone-runtime:test
```

## CI

`.github/workflows/build.yml` runs only on demand (`workflow_dispatch`), from the Actions tab or `gh workflow run build --ref <branch>`: JDK 21, Gradle cache (written only by runs from `master`), `./gradlew build`, an MCP stdio smoke test, test reports on failure. Pushes and pull requests trigger nothing, and `master` requires no status checks, so contributors run `./gradlew build` locally before opening a pull request.

## Out of scope for now

- Maven Central publishing
- GUI clients
- network-exposed MCP transports
