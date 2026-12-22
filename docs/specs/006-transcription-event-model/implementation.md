# Implementation

- Status: implemented on branch `claude/project-thread-9l2jvy`, waiting for spec approval

## Scope

`runtime.speech` and the speech wiring in `RuntimeCallSession`.

## Steps

1. Define the transcriber and synthesizer interfaces.
2. Write `UtteranceTranscriber`.
3. Write the OpenAI-compatible HTTP client and both backends.
4. Write the tone synthesizer and the test kit's loopback speech.

## Verification

- `MediaAndInboundTest` sends text through tones and the echo peer and gets the same transcript back.
- `ListenUntilSilenceTest` covers transcript timing on virtual time.
