# 016 Configuration and Runtime Profiles

- Status: approved
- Spec number: 016
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-24

## Context

The same binaries must run offline for demos and tests, against a test PBX during development, and against a provider in production, where secrets must be handled with care.

## Problem

Settings come from several places, and mistakes (a typo in a key, a password in a committed file) should fail loudly at start-up.

## Goals

- one documented set of keys
- predictable precedence
- profiles with safe defaults
- secrets kept out of files and logs in production

## Decision

- Keys are flat dotted names (`sip.user`, `media.rtp.port-min`, `speech.stt.url`, `listen.silence`). `ConfigLoader.KEYS` documents each one, and `--help-config` prints them.
- Sources, later wins: profile defaults, a properties file (`--config` or `SOFTPHONE_CONFIG`), environment variables (`SOFTPHONE_` plus the key upper-cased with `.` and `-` as `_`), then `--set key=value`.
- Profiles:
  - `loopback` (default): binds 127.0.0.1 on a free port, routes every call to the in-process echo peer, fake speech, no registration.
  - `dev`: real network, registration on, SIP trace on, tone speech unless configured.
  - `prod`: like dev, SIP trace off, and secrets (`sip.password`, speech API keys) are refused if they come from the config file.
- `sip.password-file` reads the password from a file, for container secrets.
- Unknown keys, bad values and missing required keys are all collected and reported together in one `ConfigException`.
- `sip.transport=tls` is rejected as not supported yet (WD-SIP-37).

## Consequences

A misconfigured start fails with the whole list of problems. Production secrets live in the environment or a secrets file.
