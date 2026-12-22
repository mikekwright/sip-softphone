# Project Structure and Namespaces

Spec 013 is the source of truth; this page summarises it.

## Modules

| Module | Package | Purpose | Allowed project dependencies |
|---|---|---|---|
| `softphone-core` | `...softphone.core` | Shared API: calls, events, transcripts, state machine | none |
| `softphone-runtime` | `...softphone.runtime` | Netty runtime, JAIN SIP adapter, SDP, RTP, speech, config | core |
| `softphone-testkit` | `...softphone.testkit` | SIP test peer, virtual time, loopback speech and softphone, `Softphones` launcher | core, runtime |
| `softphone-mcp` | `...softphone.mcp` | stdio MCP server | core, runtime, testkit |
| `sample-client` | `...softphone.tui` | terminal client `softphone-tui` | core, runtime, testkit |

`...` is `com.github.mikekwright.sip`.

## Enforced rules

- `./gradlew check` runs `checkModuleBoundaries`, which fails on any project dependency outside the table.
- `ArchitectureTest` fails when:
  - `javax.sip`, `javax.sdp` or `gov.nist` is imported outside `runtime.sip.jain` (the test kit is exempt)
  - core imports Netty, Jackson, JLine, or any runtime or front-end package (core has no dependencies, so nothing else is on its classpath anyway)
  - a front end imports `runtime.sip`, `runtime.media` or Netty
  - a Kotlin or Scala source file appears
- The test kit's public API has no JAIN SIP types, so front ends do not need JAIN on their compile classpath.

## What a front end may use

- everything in `softphone-core`
- `SoftphoneRuntime`, `RuntimeDiagnostics`, `CallDiagnostics` and `runtime.config`
- `Softphones` and `LoopbackSoftphone` from the test kit

## Language

Java only. The legacy Kotlin and Scala code was removed (spec 018).
