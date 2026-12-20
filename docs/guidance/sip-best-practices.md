# SIP best practices

## Start offline

Use `--profile loopback` first. It proves the client, MCP set-up and speech wiring with no account and no network. Move to `dev` only when that works.

## Accounts and registration

- Use a dedicated SIP account or extension for automation, never a person's own line.
- Set `sip.user`, `sip.domain` and the password (environment or `sip.password-file`). Set `sip.auth-user` only if the provider's digest user differs from the user part.
- Registration is needed to receive calls and is often needed to place them. The softphone refreshes at 80% of the granted expiry (at least 30 s early) and unregisters on shutdown. Keep `sip.register.expires` at the provider's recommendation, usually 300 to 3600 s.
- If the provider uses an outbound proxy or session border controller, set `sip.outbound-proxy`.

## NAT and addresses

- The softphone advertises `sip.local.address` in Via, Contact and SDP. On a laptop behind home NAT, a provider will often be unable to send media back.
- Best: run it on a host with a public or VPN address, or on the same network as the PBX.
- Static NAT: set `media.public-address` to the public IP so SDP advertises it, and forward the RTP range (`media.rtp.port-min` to `port-max`, 100 ports by default) and the SIP port.
- STUN, ICE and symmetric-RTP latching are not implemented. If calls connect but `get_diagnostics` shows `packets_received: 0`, it is almost always NAT.
- Prefer `sip.transport=tcp` when SIP messages are large or UDP is filtered.

## Codecs and audio

- Only G.711 (PCMU, PCMA) is offered. Every PBX and carrier supports it. Put PCMA first (`media.codecs=PCMA,PCMU`) for European carriers.
- G.711 needs about 87 kbit/s each way including headers.
- Speech recognition on narrowband audio works well for conversational English; set `speech.stt.language` for other languages.

## DTMF

- Digits go as RFC 4733 telephone-events, which nearly every modern system accepts. SIP INFO and in-band tones are not sent.
- If a remote system ignores digits, check that its SDP answer includes `telephone-event`; `send_dtmf` reports an error when it does not.

## Turn-taking

- The default 3 s silence window suits people. IVR menus often pause longer between options: use `silence_seconds` 4 to 5 when navigating menus.
- Use `barge_in: true` for long prompts so the remote can interrupt.

## Manual interop checklist

Run these against each new PBX or provider and record the result:

1. Register, then check `get_diagnostics` shows `registered`.
2. Outbound call to a test number that answers; talk and listen both ways.
3. Outbound call to a busy number; expect `busy`.
4. Call and hang up while ringing; expect `cancelled` and no stray call on the remote side.
5. Call into the softphone; answer with `answer_call`; hang up from each side.
6. Navigate an IVR with `send_dtmf`.
7. Leave a call up for 10 minutes; check that registration refreshes and the call stays up.

Tested so far: the in-process `SipTestPeer` only. Results against real systems are welcome in this file.
