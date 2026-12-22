/**
 * Hand-written SDP model, parser and offer/answer helpers (RFC 8866, RFC 3264). Decision in
 * WD-SIP-21: keep a small, immutable model of our own instead of the JAIN SDP implementation, so
 * the SIP adapter boundary carries plain strings and the media pipeline owns negotiation.
 */
package com.github.mikekwright.sip.softphone.runtime.media.sdp;
