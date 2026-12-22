# 008 MCP Stdio Server

- Status: approved
- Spec number: 008
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-30

## Context

The primary automation client is an LLM through the Model Context Protocol. The project brief limits the server to stdio.

## Problem

The server must map MCP tools onto the shared API without letting MCP shapes leak into it, and must not corrupt the protocol stream.

## Goals

- a stdio MCP server that current clients can use
- tools that cover every call workflow in the shared API
- clear errors a model can act on

## Non-goals

- HTTP or SSE transports
- MCP resources and prompts (listed as empty)

## Decision

- `softphone-mcp` hand-writes JSON-RPC 2.0 over newline-delimited JSON with Jackson rather than using an SDK. The protocol surface needed is small, and this keeps control over threading and cancellation.
- Protocol versions 2025-11-25, 2025-06-18, 2025-03-26 and 2024-11-05. The server answers with the client's version if it supports it, otherwise the newest. It advertises only the `tools` capability and gives usage `instructions`.
- stdout carries only protocol messages. `McpMain` points `System.out` at stderr before anything else runs, and Logback writes to stderr.
- Tools: `start_call`, `answer_call`, `get_call`, `wait_for_call`, `listen`, `send_text`, `send_dtmf`, `hangup`, `list_calls`, `get_diagnostics`. Arguments are snake_case JSON with `additionalProperties: false`; unknown arguments are rejected so typos do not fall back to defaults. Results carry `structuredContent` and the same JSON as text for older clients.
- Unknown tools are protocol errors (-32602). Bad arguments and failed actions are tool results with `isError: true` and a message that says what to do next.
- Configuration comes from `--profile`, `--config`, `--set` and `SOFTPHONE_*` (spec 016). The loopback profile needs no account.

## Consequences

The server can be added to any MCP client as a command. Supporting a new protocol revision means checking the changelog and adding the version string, unless the revision changes framing.
