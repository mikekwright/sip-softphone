/**
 * The softphone runtime (spec 003): {@link com.github.mikekwright.sip.softphone.runtime.SoftphoneRuntime}
 * implements the shared API on Netty event loops. Each call session is confined to one loop, which
 * owns its state machine, timers, RTP socket and media clock. Signalling callbacks from the SIP
 * stack and results from speech services are handed to that loop; subscribers receive events on
 * virtual threads with a bounded buffer each.
 */
package com.github.mikekwright.sip.softphone.runtime;
