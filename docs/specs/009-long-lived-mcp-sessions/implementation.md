# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

Call lifetime, paging, waiting, concurrency and cancellation in `softphone-mcp`.

## Steps

1. Run each tool call on a virtual thread and track it by request id.
2. Write cancellation hooks and progress notifications.
3. Write `get_call` paging and `wait_for_call`.
4. Hang up all calls on stdin EOF.

## Verification

- `McpServerTest`: cancelling a listen keeps the call; hangup during a listen ends it; progress notifications carry the token; incoming calls are found and answered; closing stdin hangs up every call.
