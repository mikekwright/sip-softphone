# 017 Packaging and Developer Workflow

- Status: approved
- Spec number: 017
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-15 (with WD-SIP-12)

## Context

The 2016 project built with Wercker and uploaded coverage to Codecov. Neither is set up any more.

## Problem

Contributors and CI need one obvious way to build, test and run the two front ends.

## Goals

- one command to build and test everything
- runnable launchers for both front ends
- CI on every pull request

## Non-goals

- publishing to Maven Central (WD-SIP-8 decided against it for now)
- native images and container images

## Decision

- `./gradlew build` compiles, tests and runs the boundary check. `./gradlew verifyAll` runs `check` in every module.
- The Gradle `application` plugin builds launchers: `./gradlew :softphone-mcp:installDist` gives `softphone-mcp/build/install/softphone-mcp/bin/softphone-mcp`; `:sample-client:installDist` gives `softphone-tui`. `distZip` produces archives with the same layout.
- Jars carry `Implementation-Title` and `Implementation-Version`; the MCP server reports the version in `serverInfo`.
- GitHub Actions (`.github/workflows/build.yml`) runs on pull requests and pushes to `master`: Temurin JDK 21, `gradle/actions/setup-gradle` with the cache written only from `master`, `./gradlew build`, an MCP stdio smoke test, and test reports uploaded on failure. Wercker is removed.
- The README carries the run instructions, MCP client set-up and configuration.

## Consequences

Running the MCP server means pointing a client at the installed launcher. A later spec can add release archives on tags.
