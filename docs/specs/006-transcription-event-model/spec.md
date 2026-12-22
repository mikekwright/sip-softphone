# 006 Transcription Event Model

- Status: approved
- Spec number: 006
- Date: 2026-05-26 (drafted), 2026-12-20 (proposed), 2026-12-22 (approved)
- Tracker: WD-SIP-27

## Context

An LLM client needs to know what the remote party said. Speech-to-text and text-to-speech are external services with very different latency and cost.

## Problem

The runtime needs one way to turn inbound audio into transcript events and outbound text into audio, without tying the project to one vendor.

## Goals

- transcript events with stable segment ids, final or partial, and timings
- pluggable speech-to-text and text-to-speech
- a fully offline option for tests and demos

## Non-goals

- streaming recognition over WebSocket APIs (possible later behind the same interface)
- speaker diarisation

## Decision

- `Transcriber` opens a `TranscriptionStream` per call and reports to a `TranscriptSink`. `UtteranceTranscriber` segments audio with the voice activity detector (with 200 ms pre-roll and a 30 s cap) and sends each utterance to a backend in order.
- `SpeechSynthesizer` turns text into 8 kHz PCM.
- Backends: `OpenAiTranscriber` and `OpenAiSynthesizer` call the OpenAI-compatible `/audio/transcriptions` and `/audio/speech` endpoints. The base URL is configurable, so local servers (whisper.cpp, Speaches) keep audio on the machine. `ToneSynthesizer` turns text into tones when no speech service is set up. The test kit's `LoopbackSpeech` maps tones back to the original text for offline tests.
- Each utterance produces a `TranscriptEvent` with `segmentId`, `text`, `isFinal`, `start`, `end` and optional `confidence`. Failures are logged and reported as an empty segment; they do not end the call.

## Consequences

Transcripts arrive per utterance, a second or two after the speaker pauses. That is enough for turn-taking, which is the main use. Hosted speech sends call audio to a third party; the guidance docs say so.
