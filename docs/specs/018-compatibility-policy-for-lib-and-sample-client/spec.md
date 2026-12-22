# 018 Compatibility Policy for Lib and Sample Client

- Status: approved
- Spec number: 018
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-14

## Context

The 2016 `lib` module exposed `Softphone`, `Dialog`, `SoftphoneFactory`, `SipStackDetails` and `SipCredentialProvider`, partly in Kotlin. `sample-client` was a Kotlin command-line stub. Neither was ever published to a repository, and neither worked end to end.

## Problem

The restart needs a clear rule on whether the old API must keep working.

## Decision

- No compatibility with the 2016 API. It was never released, has no known users and could not place a call.
- `lib` is removed. What was worth keeping was ported and fixed: the JAIN factories (now `runtime.sip.jain.JainFactories`), the request builder (`RequestFactory`) and the SDP model (`runtime.media.sdp`).
- `sample-client` keeps its directory and Gradle path so links and habits keep working, but now builds the `softphone-tui` launcher from new Java code.
- The project version restarts at `0.1.0-SNAPSHOT`.
- From the first release on, `softphone-core` is the compatibility surface: breaking changes need a spec and a version bump. Runtime internals and test kit classes may change freely until a spec says otherwise.

## Consequences

Anyone with a private copy of the 2016 code must port to `softphone-core`. The git history keeps the old code for reference.
