# Security

## What can go wrong

| Risk | Why it matters | What the softphone does | What you should do |
|---|---|---|---|
| Toll fraud | An automated client can dial premium or international numbers. | Nothing restricts destinations today. | Restrict outbound routes on the PBX or provider account for the automation extension; set a spending cap. |
| Credential leak | SIP passwords give anyone your line. | Secrets are redacted in logs, diagnostics and SIP trace. `prod` refuses passwords in the config file. | Use environment variables or `sip.password-file`; never commit a password. |
| Call audio leaves the machine | Hosted speech services receive call audio and text. | `speech.stt.url` and `speech.tts.url` can point at local servers. | Tell callers when calls are processed by AI where law requires it; use local speech for sensitive calls. |
| Transcripts kept too long | Transcripts are personal data. | Events are held in memory only, up to the last 50 calls, and lost on exit. Nothing is written to disk. | If your MCP client stores transcripts, apply your own retention rules. |
| Recording consent | Many places require consent to record or transcribe a call. | The softphone does not record audio. Transcription is still processing of call content. | Check the rules for each place you call. |
| Prompt injection over the phone | The remote party's words reach the LLM as tool results. | Transcripts are returned as data in `structuredContent`, never as instructions. | Do not give the same LLM session tools that can act on the caller's words without a person checking. |
| Eavesdropping | SIP over UDP or TCP and RTP are plain text. | TLS and SRTP are not built yet; `sip.transport=tls` is refused rather than silently downgraded. | Use a VPN or a private network to the PBX until secure transport exists. See [secure-transport.md](secure-transport.md). |
| Unwanted inbound calls | Anyone who can reach the SIP port can ring the softphone. | Calls are only answered on request; unanswered calls time out. | Firewall the SIP port to your provider's addresses. Turn off `sip.register` if you only place calls. |
| Stray running calls | A crashed client could leave a paid call up. | Closing stdin hangs up every call. `calls.max-duration` (30 minutes by default) ends any call. | Keep `calls.max-duration` as low as your use allows. |

## MCP server specifics

- The server is stdio only. It opens no listening network port except SIP and RTP.
- It runs with the permissions of the user who starts it. Run it as a user with no access to anything it does not need.
- Every tool that changes state (`start_call`, `answer_call`, `send_text`, `send_dtmf`, `hangup`) is marked as not read-only, so clients that ask for confirmation can do so. `hangup` is marked destructive.

## Reporting

Report security problems privately to the maintainer rather than in a public issue.
