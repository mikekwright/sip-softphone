# SIP Softphone

A Java 21 SIP softphone with two front ends over one shared call API:

- **`softphone-mcp`**: a stdio-only [Model Context Protocol](https://modelcontextprotocol.io) server, so an LLM client can place a call, speak text into it, listen until the other side goes quiet, press keypad digits and hang up.
- **`softphone-tui`**: a line-oriented terminal client for people, built on the same API.

Both work offline against a built-in **loopback** line, so you can try everything without a SIP account.

## Status

Restarted in 2026 from a 2016 library prototype. The shared API, SIP runtime, media pipeline, speech integration, MCP server and terminal client are implemented and tested end to end against an in-process SIP peer. The specs under `docs/specs/` were approved on 2026-12-22. See [docs/TODO.md](docs/TODO.md) for what is left.

Supported today: outbound and inbound calls over UDP or TCP, REGISTER and INVITE digest authentication, G.711 (PCMU and PCMA) audio, RFC 4733 DTMF both ways, speech-to-text and text-to-speech through any OpenAI-compatible endpoint (including local servers such as whisper.cpp or Speaches), and listen-until-silence.

Not yet: SIP over TLS and SRTP (see [docs/guidance/secure-transport.md](docs/guidance/secure-transport.md)), video, NAT traversal beyond a static public address, and Maven Central publishing.

## Quick start

You need JDK 21. The Gradle wrapper fetches everything else.

```bash
./gradlew build                              # compile, test, check module boundaries
./gradlew :sample-client:installDist :softphone-mcp:installDist
```

Try the terminal client on the loopback line:

```bash
sample-client/build/install/softphone-tui/bin/softphone-tui --profile loopback
softphone> call echo
softphone> listen
softphone> say hello there
softphone> listen
softphone> hangup
softphone> quit
```

The loopback line answers, plays a greeting, then repeats whatever you say.

## Using the MCP server

Point your MCP client at the installed launcher. For example, in a client that reads an `mcpServers` map:

```json
{
  "mcpServers": {
    "softphone": {
      "command": "/path/to/sip-softphone/softphone-mcp/build/install/softphone-mcp/bin/softphone-mcp",
      "args": ["--profile", "dev", "--config", "/path/to/softphone.properties"],
      "env": { "SOFTPHONE_SIP_PASSWORD": "..." }
    }
  }
}
```

Use `"args": ["--profile", "loopback"]` to try it with no account.

| Tool | What it does |
|---|---|
| `start_call` | Places a call and, by default, waits until it is answered or fails. Returns the `call_id`. |
| `answer_call` | Answers an incoming call found with `wait_for_call`. |
| `listen` | Transcribes the remote side and returns once they have been quiet for 3 seconds (configurable). Sends progress notifications with partial results. |
| `send_text` | Speaks text into the call. Can queue or interrupt. |
| `send_dtmf` | Presses keypad digits. |
| `get_call` | Returns call state and events after a sequence number. |
| `wait_for_call` | Waits for new events on a call, a target state, or a new incoming call. |
| `hangup` | Ends, cancels or declines a call. |
| `list_calls` | Lists active and recently ended calls. |
| `get_diagnostics` | Shows registration, per-call state and RTP counters. Contains no secrets. |

Calls outlive the tool calls that touch them. Every event has a sequence number, so a client can pick up where it left off. Cancelling a `listen` or a wait stops that operation, not the call. When stdin closes, the server hangs up every call and exits. Logs go to stderr only; stdout carries nothing but JSON-RPC.

## Configuration

Settings come from four places. Later ones win:

1. profile defaults (`loopback`, `dev` or `prod`)
2. a properties file (`--config FILE` or `SOFTPHONE_CONFIG`)
3. environment variables: `SOFTPHONE_` plus the key in upper case, with `.` and `-` as `_` (`sip.password` becomes `SOFTPHONE_SIP_PASSWORD`)
4. `--set key=value` arguments

Run either launcher with `--help-config` to list every key. A minimal account file:

```properties
profile=dev
sip.user=alice
sip.domain=sip.example.com
sip.password-file=/run/secrets/sip-password
speech.stt=openai
speech.tts=openai
```

Unknown keys are errors. All problems are reported at once. In the `prod` profile a password stored in the config file is refused; use the environment, `--set` or `sip.password-file`. Secrets never appear in logs or diagnostics, and SIP trace redacts `Authorization` headers.

To use OpenAI's hosted speech, set `speech.stt.api-key` and `speech.tts.api-key` (or `SOFTPHONE_SPEECH_STT_API_KEY` and `SOFTPHONE_SPEECH_TTS_API_KEY`). To keep audio on your own machine, point `speech.stt.url` and `speech.tts.url` at a local OpenAI-compatible server.

## Modules

| Module | Role | May depend on |
|---|---|---|
| `softphone-core` | Pure Java API: calls, state machine, events, transcripts, text injection | nothing |
| `softphone-runtime` | Netty event loops, JAIN SIP adapter, SDP, RTP media, speech clients, configuration | core |
| `softphone-testkit` | In-process SIP test peer, virtual time, fake speech, the loopback softphone | core, runtime |
| `softphone-mcp` | The stdio MCP server | core, runtime, testkit |
| `sample-client` | The terminal client (`softphone-tui`) | core, runtime, testkit |

`./gradlew check` enforces these edges, and architecture tests keep JAIN SIP inside `runtime.sip.jain` and keep media and SIP internals out of the front ends. The package root is `com.github.mikekwright.sip.softphone`.

## Development

```bash
./gradlew build                     # everything
./gradlew :softphone-runtime:test   # one module
./gradlew verifyAll                 # check in every module
TEST_LOG_LEVEL=DEBUG ./gradlew :softphone-runtime:test --tests '*OutboundCallTest'
```

CI runs only when started by hand: open the `build` workflow in the Actions tab and choose Run workflow, or run `gh workflow run build --ref <branch>`. It runs `./gradlew build` on JDK 21 (`.github/workflows/build.yml`), then smoke-tests the MCP server over real stdio. Pushes and pull requests start nothing and no check is required to merge, so run `./gradlew build` locally before opening a pull request.

## Documentation

- [docs/architecture/overview.md](docs/architecture/overview.md): what the system is and how it fits together
- [docs/architecture/project-structure-and-namespaces.md](docs/architecture/project-structure-and-namespaces.md): modules and package rules
- [docs/architecture/tooling-and-build.md](docs/architecture/tooling-and-build.md): Java, Gradle and test tooling
- [docs/specs/](docs/specs/README.md): numbered specs. Each has `spec.md`, `implementation.md` and `approval.md`. Only the architect edits specs, and implementation follows approved specs.
- [docs/scenarios/](docs/scenarios/README.md): end-to-end behaviours and how each is validated
- [docs/guidance/](docs/guidance/README.md): SIP best practices, security, secure transport and video notes
- [docs/TODO.md](docs/TODO.md): what is left

## License

See [LICENSE](LICENSE).
