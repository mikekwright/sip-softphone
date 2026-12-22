# 001 Build Modernization

- Status: approved
- Spec number: 001
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-9 (with WD-SIP-10)

## Context

The 2016 build used a Gradle 3.3 snapshot wrapper that is no longer downloadable, Java 8, Kotlin 1.0.4, ScalaTest and log4j 1.2.17. Nothing built.

## Problem

Every later spec needs a build that runs on a current JDK, pins dependency versions in one place and fails on warnings.

## Goals

- a current stable Gradle wrapper with a checked distribution checksum
- one Java baseline for every module
- every dependency version in one catalog
- no end-of-life logging stack

## Non-goals

- publishing artifacts (see spec 017)
- CI (WD-SIP-12, covered under spec 017)

## Decision

- Gradle 9.9.4 wrapper with `distributionSha256Sum` set.
- Java 21 through a Gradle toolchain. JAIN SIP RI 1.3.0-91 and Netty 4.2 run on it, so the Java 17 fallback the brief allowed is not needed.
- `gradle/libs.versions.toml` holds every version: JAIN SIP RI 1.3.0-91, Netty 4.2.22.Final, SLF4J 2.0.20, Logback 1.5.38, Jackson 2.23.1, JLine 3.30.17, JUnit 6.1.3, AssertJ 3.27.7.
- A `buildSrc` convention plugin, `softphone.java-conventions`, applies to every module: `-Xlint:all -Werror` (minus serial, processing and try), JUnit Platform, JaCoCo reports and the module boundary check from spec 013.
- log4j 1.x is gone. Logging is SLF4J with Logback at runtime only. JAIN SIP's own logging is bridged to SLF4J.

## Alternatives considered

- Java 17: no dependency needs it, and 21 gives virtual threads, records patterns and sequenced collections, which the runtime uses.
- Kotlin DSL build scripts: the Groovy DSL is enough for five modules and keeps the diff small.

## Consequences

Contributors need JDK 21. The wrapper downloads from services.gradle.org; environments that block it must provide Gradle 9.9.4 themselves.
