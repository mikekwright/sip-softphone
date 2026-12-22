# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

`runtime.sip`, `runtime.sip.jain`, `runtime.media.sdp`, and removal of the legacy `lib` module.

## Steps

1. Define the adapter interfaces.
2. Port and fix the legacy JAIN factories and request builder.
3. Write the adapter's outbound, inbound, CANCEL, auth and REGISTER flows.
4. Write the SDP model, encoder, parser and offer/answer.
5. Delete `lib/`.

## Verification

- `RequestFactoryTest` checks INVITE headers and trace redaction.
- `SessionDescriptionTest` round-trips SDP and negotiates codecs.
- `OutboundCallTest`, `RegistrationAndAuthTest` and `MediaAndInboundTest` run the adapter against `SipTestPeer` over UDP.
- `ArchitectureTest` enforces the boundary.
