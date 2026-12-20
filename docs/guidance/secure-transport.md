# Secure transport: SIP over TLS and SRTP

Status: design notes for WD-SIP-37. Not implemented. Needs its own spec before work starts.

## Why

SIP over UDP and TCP sends credentials digests, numbers and SDP in clear text. RTP sends audio in clear text. Many providers now offer or require TLS on port 5061 and SRTP.

## Proposed approach

### SIP over TLS

- JAIN SIP RI supports a TLS listening point. Add `sip.transport=tls` with a TLS client context built from the JDK trust store, plus optional `sip.tls.trust-store` and `sip.tls.client-certificate`.
- Verify the server certificate against the registrar's host name; refuse to fall back to TCP or UDP.
- Use `sips:` URIs only if the provider requires them; most accept `sip:` with `transport=tls`.
- Test with `SipTestPeer` on a TLS listening point with a self-signed certificate.

### SRTP

- Offer `RTP/SAVP` with SDES keys (`a=crypto`, RFC 4568) over TLS signalling only, since SDES keys travel in SDP. Suite `AES_CM_128_HMAC_SHA1_80`.
- Implement SRTP (RFC 3711) in `runtime.media`: AES counter mode and HMAC-SHA1 are in the JDK, so no new native dependency.
- DTLS-SRTP is what WebRTC uses; leave it for later unless a provider needs it.
- `media.srtp=required|optional|off`, defaulting to `required` when transport is TLS.

### Diagnostics

Add transport, TLS version, cipher and SRTP suite to `CallDiagnostics`.

## Effort

About two to three weeks: TLS signalling is mostly configuration; SRTP and its tests are most of the work.

## Recommendation

Do TLS first (smaller, protects credentials and numbers), then SRTP. Until then, use a VPN or private link to the PBX.
