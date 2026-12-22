# 009 Long-Lived MCP Sessions

- Status: approved
- Spec number: 009
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-31

## Context

A phone call lasts minutes. MCP tool calls are request and response, and clients time out long requests.

## Problem

The client must be able to keep a call up across many tool calls, catch up on what happened in between, run a long listen without blocking a hangup, and cancel a wait without dropping the call.

## Goals

- calls that outlive the tool calls that touch them
- resumable event streams
- concurrent tool calls
- cancellation that stops an operation, not the call
- no orphaned calls when the client goes away

## Non-goals

- server-initiated notifications for call events outside a request (clients handle these poorly today; `wait_for_call` covers the need)

## Decision

- Calls live in the runtime and are addressed by `call_id`. Ended calls stay findable for the last 50.
- Every event has a sequence. `get_call` pages events after `after_sequence`, returns `next_sequence` and says when older events are no longer retained. `wait_for_call` blocks until there are events after a sequence, until a target state (`ringing`, `connected`, `ended`) or until a timeout, and returns `wait_outcome` (`met`, `timed_out`, `call_ended`, `cancelled`). Without a `call_id` it waits for an incoming call.
- Every blocking tool has a bounded wait (at most 10 minutes) and reports a timeout as a result, not an error.
- Each `tools/call` runs on its own virtual thread, so `hangup` works while `listen` is running.
- `notifications/cancelled` stops the request's operation: a listen ends with outcome `cancelled`, a wait returns, `start_call` cancels the ringing call. A cancelled request gets no response, as MCP requires.
- `listen` sends `notifications/progress` with partial transcripts and speech activity when the client gives a `progressToken`.
- When stdin closes the server hangs up every call, waits up to 10 seconds, then exits.

## Consequences

A client that loses its place can always recover from `get_call`. Hanging up on stdin close means a crashed client cannot leave a paid call running.
