# 06 Text injection

## Story

The client speaks into the call, sometimes several sentences in a row, sometimes changing its mind.

## Expected behaviour

- Each `send_text` gets an `injection_id`. Status goes `queued`, `playing`, then `completed`, `interrupted` or `failed`, each as an event.
- `mode: queue` (default) plays texts in order.
- `mode: interrupt` interrupts what is playing and everything queued, then plays the new text.
- `barge_in: true` interrupts the text when the remote starts talking.
- If synthesis fails, the text is `failed` with the error in `detail` and the next one plays.
- Text sent to a call that is not connected fails at once.
- `wait: false` returns right after queueing; progress shows in `get_call` events.

## Proven by

- `TextInjectionTest` (virtual time): order, interrupt, barge-in, synthesis failure, not connected
- `MediaAndInboundTest`: the peer receives voiced audio and the echo comes back as the same transcript
