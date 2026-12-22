# Project TODO

## Done (waiting for review)

- [x] Establish the `docs/specs/` workflow and ownership rules
- [x] Document the project restart, architecture direction and tooling baseline
- [x] Decide the direction: MCP and TUI first, over a clean shared core, no library publishing yet (WD-SIP-8)
- [x] Write specs 001 to 018 as proposed
- [x] Modernize the build: Gradle 9.9.4, Java 21, version catalog, convention plugin (spec 001)
- [x] Shared call-control, event and transcript API, and the call state machine (specs 002, 011)
- [x] Netty runtime model and SIP adapter boundary over JAIN SIP (specs 003, 004)
- [x] Media, transcription and text injection (specs 005, 006, 007)
- [x] stdio MCP server with long-lived call sessions (specs 008, 009)
- [x] Listen until silence (spec 010)
- [x] `sample-client` as the functional TUI (spec 012)
- [x] Module structure and boundary checks (spec 013)
- [x] Test kit, end-to-end tests and scenario documents (spec 014)
- [x] Configuration profiles, observability, packaging and CI (specs 015, 016, 017)
- [x] Inbound calls, registration and digest authentication
- [x] SIP guidance and security notes

## Next

- [ ] Review and approve specs 001 to 018 (merge of the restart pull request)
- [ ] Run the manual interop checklist in `guidance/sip-best-practices.md` against a real PBX or provider
- [ ] Try the MCP server from a real MCP client and tune tool descriptions
- [ ] Decide whether to restrict outbound destinations in the softphone itself (toll fraud, see `guidance/security.md`)

## Later

- [ ] SIP over TLS, then SRTP (WD-SIP-37, `guidance/secure-transport.md`)
- [ ] NAT help: symmetric RTP latching, STUN
- [ ] Wideband audio (Opus or G.722)
- [ ] Streaming speech recognition for lower latency
- [ ] Release archives on tags; decide on Maven Central for `softphone-core`
- [ ] Video stays an idea (WD-SIP-38, `guidance/video.md`)
