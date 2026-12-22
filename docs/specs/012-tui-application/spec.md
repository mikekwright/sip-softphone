# 012 TUI Application

- Status: approved
- Spec number: 012
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-32

## Context

People need a way to try calls by hand and to check what the MCP server would do. The legacy `sample-client` was a Kotlin stub.

## Problem

The TUI must be useful without becoming a second call stack.

## Goals

- every workflow the MCP server offers, from a terminal
- call events shown live without breaking the line being typed
- command handling testable without a terminal

## Non-goals

- a full-screen interface; a line editor is enough

## Decision

- `sample-client` builds the `softphone-tui` launcher (main class `...tui.TuiMain`). It keeps the module name for continuity (spec 018).
- JLine 3 line editor with tab completion of command names. Events print above the prompt with `printAbove`. The prompt shows the current call and its state.
- Commands: `call <destination> [ring-seconds]`, `calls`, `use <id|number>`, `answer [id]`, `say <text>`, `interrupt <text>`, `listen [silence-seconds]`, `dtmf <digits>`, `hangup [id]`, `status`, `help`, `quit`. Nothing blocks the prompt: listen results and DTMF completion are printed as events.
- `Commands` holds all logic and writes to a `Console` interface; `TuiMain` only wires JLine. Ctrl-C prints a hint; Ctrl-D or `quit` hangs up all calls and exits.
- Logs go to stderr at WARN unless `SOFTPHONE_LOG_LEVEL` is set.

## Consequences

The TUI exercises exactly the API the MCP server uses, so a bug found by hand is a bug in the shared code.
