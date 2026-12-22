# 03 Call failures

## Story

Calls that never connect must end quickly with a reason the client can act on.

| Situation | SIP | Final state | `end.reason` |
|---|---|---|---|
| Callee busy | 486 | failed | `busy` |
| Callee rejects | 603 or other 4xx-6xx | failed | `rejected` with `sip_status` |
| Nobody answers before the ring timeout | (we send CANCEL) | failed | `no_answer` |
| Client hangs up while ringing | CANCEL, then 487 | ended | `cancelled` |
| Wrong password | 401 or 407 twice | failed | `auth_failed` |
| No route to the proxy, or no response | transaction timeout | failed | `network_error` |
| Answer arrives just as we cancel | 200 crosses CANCEL | ended | `cancelled` (we ACK then BYE) |

## Expected behaviour

- `start_call` with `wait_for_answer` returns as soon as the call fails, with `answered: false` and the `end` object. It is a normal result, not a tool error.
- The RTP socket is released.
- Registration failures do not end calls; they show in `registration.state` and `get_diagnostics`, and registration is retried after 60 s.

## Proven by

- `OutboundCallTest` (`busyIsReported`, `ringTimeoutCancels`, `cancelBeforeAnswer`)
- `RegistrationAndAuthTest` (digest for REGISTER and INVITE, wrong password gives `auth_failed`, unregister on close)
- `MediaAndInboundTest.inboundCallCanBeDeclinedAndCallerCanCancel`
