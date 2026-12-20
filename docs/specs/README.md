# Specs

This folder contains the numbered implementation specs for the SIP softphone restart.

## Folder Format

Each spec lives in:

```text
docs/specs/NNN-short-name/
  spec.md
  implementation.md
  approval.md
```

## Rules

- each spec covers one clear change
- `spec.md` follows an ADR-style structure
- `implementation.md` translates the spec into execution steps
- `approval.md` records who approved the work and when
- specs should move through `draft`, `proposed`, `approved`, and `superseded` as needed

## Ownership

- all agents may read specs
- only the architect may edit specs
- implementation agents should treat specs as the source of truth for approved work

## Numbering

- numbering starts at `001`
- assign the next unused number for a new spec
- keep the folder name short and descriptive

## Relationship to Scenarios

- specs define the change to make
- scenarios define how behavior is validated

## Index

Status as of 2026-12-20. Every spec was written up and implemented together on branch `claude/project-thread-9l2jvy` so the design can be reviewed in one pull request. None is approved yet: approving that pull request approves them, and the approval date then goes in each `approval.md`.

| Spec | Title | Spec status | Implementation | Tracker |
|---|---|---|---|---|
| [001](001-build-modernization/spec.md) | Build Modernization | proposed | implemented | WD-SIP-9 (with WD-SIP-10) |
| [002](002-shared-call-control-api/spec.md) | Shared Call Control API | proposed | implemented | WD-SIP-16 |
| [003](003-netty-runtime-model/spec.md) | Netty Runtime Model | proposed | implemented | WD-SIP-18 |
| [004](004-sip-adapter-boundary/spec.md) | SIP Adapter Boundary | proposed | implemented | WD-SIP-19 (with WD-SIP-20, WD-SIP-21) |
| [005](005-media-pipeline/spec.md) | Media Pipeline | proposed | implemented | WD-SIP-26 |
| [006](006-transcription-event-model/spec.md) | Transcription Event Model | proposed | implemented | WD-SIP-27 |
| [007](007-text-injection/spec.md) | Text Injection | proposed | implemented | WD-SIP-28 |
| [008](008-mcp-stdio-server/spec.md) | MCP Stdio Server | proposed | implemented | WD-SIP-30 |
| [009](009-long-lived-mcp-sessions/spec.md) | Long-Lived MCP Sessions | proposed | implemented | WD-SIP-31 |
| [010](010-listen-until-silence/spec.md) | Listen Until Silence | proposed | implemented | WD-SIP-29 |
| [011](011-call-state-machine/spec.md) | Call State Machine | proposed | implemented | WD-SIP-17 |
| [012](012-tui-application/spec.md) | TUI Application | proposed | implemented | WD-SIP-32 |
| [013](013-project-structure-and-namespaces/spec.md) | Project Structure and Namespaces | proposed | implemented | WD-SIP-13 |
| [014](014-testing-and-scenarios/spec.md) | Testing and Scenarios | proposed | implemented | WD-SIP-33 (with WD-SIP-35) |
| [015](015-observability-and-diagnostics/spec.md) | Observability and Diagnostics | proposed | implemented | WD-SIP-34 |
| [016](016-configuration-and-runtime-profiles/spec.md) | Configuration and Runtime Profiles | proposed | implemented | WD-SIP-24 |
| [017](017-packaging-and-developer-workflow/spec.md) | Packaging and Developer Workflow | proposed | implemented | WD-SIP-15 (with WD-SIP-12) |
| [018](018-compatibility-policy-for-lib-and-sample-client/spec.md) | Compatibility Policy for Lib and Sample Client | proposed | implemented | WD-SIP-14 |
