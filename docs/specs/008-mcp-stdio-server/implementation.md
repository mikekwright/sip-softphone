# Implementation

- Status: implemented, merged in mikekwright/sip-softphone#8 (2026-12-22)

## Scope

`softphone-mcp`: `McpMain`, `McpServer`, `CallTools`, `Tool`, `Schema`, `Args`, `Views`.

## Steps

1. Write the line transport and JSON-RPC dispatch.
2. Write initialize, ping, tools/list and tools/call.
3. Write each tool over the shared API.
4. Write `McpMain` with configuration loading and stderr-only logging.

## Verification

- `McpServerTest` drives the server over pipes against the loopback line: version negotiation, tool listing, protocol and tool errors, a whole conversation, stdout cleanliness.
- CI smoke-tests the installed launcher over real stdio.
