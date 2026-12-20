# 05 Long-lived MCP session

## Story

An LLM client keeps a call up for minutes, across dozens of tool calls, possibly losing track of events in between.

## Expected behaviour

- `call_id` stays valid for the whole call and for the last 50 ended calls.
- `get_call` with `after_sequence` returns only newer events, plus `next_sequence` to continue from. If older events were dropped from the bounded history, the result says so.
- `wait_for_call` blocks until new events, a target state or a timeout; a timeout is `timed_out: true`, not an error.
- Tool calls run concurrently: `hangup` returns promptly while a `listen` is running, and the listen then returns `call_ended`.
- `notifications/cancelled` for a `listen` stops the listen, sends no response for that request, and leaves the call connected.
- `listen` with a `progressToken` sends `notifications/progress` such as "remote is speaking" and "heard: ...".
- Closing stdin hangs up every call before the process exits.
- stdout carries only JSON-RPC lines.

## Proven by

`McpServerTest`: `cancellingListenStopsListeningButKeepsTheCall`, `hangupDuringALongListenEndsTheListenAndProgressIsReported`, `closingStdinHangsUpEveryCall`, `stdoutCarriesOnlyJsonRpc`, `aWholeConversationOverTheLoopbackLine` (paging with `after_sequence`).
