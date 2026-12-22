# 013 Project Structure and Namespaces

- Status: approved
- Spec number: 013
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-13

## Context

The legacy repo had `lib` and `sample-client` with mixed Java, Kotlin and Scala, and no rule about what could depend on what.

## Problem

The shared API only stays shared if front ends cannot reach into runtime internals and the API cannot grow runtime dependencies.

## Goals

- modules that match the layers
- dependency rules the build enforces
- one package root

## Decision

- Package root `com.github.mikekwright.sip.softphone`, then the module: `.core`, `.runtime`, `.testkit`, `.mcp`, `.tui`.
- Modules and allowed project dependencies:
  - `softphone-core`: none
  - `softphone-runtime`: core
  - `softphone-testkit`: core, runtime
  - `softphone-mcp`: core, runtime, testkit
  - `sample-client`: core, runtime, testkit
- The convention plugin's `checkModuleBoundaries` task (part of `check`) fails on any other project dependency.
- `ArchitectureTest` (runtime tests) scans sources: no `javax.sip` outside `runtime.sip.jain`; core imports no Netty, Jackson, JLine, runtime or front-end types (and has no dependencies to import); front ends do not import `runtime.sip`, `runtime.media` or Netty; no Kotlin or Scala sources.
- Front ends depend on the test kit for one reason: the loopback profile and the `Softphones` launcher live there. Production code paths in the test kit are limited to those two.
- Java only, from now on.

## Alternatives considered

- Putting the loopback softphone in runtime: it needs the SIP test peer, which is test code, so it stays in the test kit.
- JPMS modules: possible later; the boundary check gives the same protection today with less friction for JAIN SIP, which has no module descriptor.

## Consequences

A front end that needs something new must get it through core or the runtime's public facade (`SoftphoneRuntime`, `RuntimeDiagnostics`, config).
