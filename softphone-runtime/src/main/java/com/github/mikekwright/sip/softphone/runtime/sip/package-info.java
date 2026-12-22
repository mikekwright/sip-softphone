/**
 * The SIP adapter boundary (spec 004). The runtime talks to signalling only through
 * {@link com.github.mikekwright.sip.softphone.runtime.sip.SipAdapter}, using shared core types,
 * strings for SDP bodies, and integers for status codes. No {@code javax.sip} or
 * {@code gov.nist} type may appear in this package or anywhere outside
 * {@code runtime.sip.jain}; a test enforces it.
 */
package com.github.mikekwright.sip.softphone.runtime.sip;
