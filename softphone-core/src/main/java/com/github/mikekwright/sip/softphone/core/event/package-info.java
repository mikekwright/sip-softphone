/**
 * Streamed call events (spec 002). Every event carries the call id, a per-call sequence number
 * that starts at 1 and increases by one, and a timestamp. Subscribers see events of one call in
 * sequence order; gaps only occur when a subscriber lags and is told so through
 * {@link com.github.mikekwright.sip.softphone.core.event.CallEventListener#onLagged}.
 */
package com.github.mikekwright.sip.softphone.core.event;
