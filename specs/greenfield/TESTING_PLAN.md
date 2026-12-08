# Automated test verification suite plan

Mandatory tests and the agent loop for Gate 4. From `backend/`, the suite must pass `mvn clean test` at **100%** and JaCoCo **line coverage >= 80%**. Never use `@Ignore` or `@Disabled`.

Coverage is enforced by the JaCoCo plugin in `TECH_STACK.md`. Do not invent a percentage in `specs/scenarios/01-greenfield.md` or `SDLC_METRICS.json`.

The suite must not call OpenAI. Replace `ChatClient`, `TranscriptionModel`, and `TextToSpeechModel` in the test configuration.

Test sources live under `backend/src/test/java/com/yitinsun/chatbot/`. Product rules are `PRD.md`. Algorithms are `SYSTEM_DESIGN.md`.

## 1. Unit testing matrix

### 1.1 `pipeline/SentenceBufferTest.java`

No Spring context. Feed a `Flux<String>` of tokens.

| Case | Tokens | Expect |
| --- | --- | --- |
| Two sentences | `"Hello"`, `". "`, `"There", "."` | `"Hello."` then `"There."` |
| Newline | `"Line"`, `"\n"`, `"Next"` | `"Line"` then, on complete, `"Next"` |
| No delimiter until end | `"Hello"`, `" there"` | one sentence `"Hello there"` on complete |
| Empty remainder | `"Done."` | `"Done."` and nothing after complete |
| Last delimiter wins | `"A. B?"` as one token | one emit `"A. B?"` |

The scan is the one in `SYSTEM_DESIGN.md` §8. Do not assert that `Mr.` stays attached to the next word.

## 2. WebSocket integration (`ws/VoiceChatWebSocketHandlerIT.java`)

Drive `/ws/chat` with a reactive WebSocket client against the Boot test context. Doubles:

* Chat stream emits tokens `Hello`, a period, a space, `There`, a period
* Transcription of any WAV returns `hello there`
* Speech of any sentence returns the bytes `0x49, 0x44, 0x33` (a stand-in MP3 header is enough; the test checks the bytes, not a decoder)

| Case | Send | Assert |
| --- | --- | --- |
| Text, voice on | `USER_TEXT` with `voiceReply` true and text `Hi` | `AI_TEXT_TOKEN` values concatenate to `Hello. There.`; then two binary frames of those bytes, in order; then `AI_DONE` |
| Text, voice off | `USER_TEXT` with `voiceReply` false | tokens and `AI_DONE`; **zero** binary frames; speech double not called |
| Omitted flag | `USER_TEXT` without `voiceReply` | same as voice on |
| Blank text | `USER_TEXT` with `text` `""` | no token, no `AI_DONE`, speech double not called |
| Interrupt | `USER_TEXT`, then `INTERRUPT` before the double emits | no token or binary frame after `INTERRUPT` |
| Voice turn | one binary WAV payload | `USER_TRANSCRIPT` text `hello there`, then the voice-on reply sequence |
| Blank transcript | transcription double returns `""` | `ERROR` code `TRANSCRIPTION_FAILED`; chat double not called; no `AI_DONE` |
| Speech failure | speech double throws on the second sentence | tokens still complete; one binary frame; `ERROR` code `TTS_FAILED`; then `AI_DONE` |
| Bad JSON | text frame `{` | socket stays open; no `ERROR` required |
| Memory | two `USER_TEXT` turns on the same socket | the second chat request is invoked with the same conversation id |

Do not add a test that needs a real API key. Do not disable a failing row.

## 3. Automated agent workflow cycle

JaCoCo `check` runs as part of `mvn clean test`. Do not skip tests (`-DskipTests`) except inside the Docker **image build** of a jar already verified at Gate 4.

```text
[ Compile ] --> [ mvn clean test (Surefire + JaCoCo 80%) ]
                     |
        +------------+------------+
        |                         |
[ All tests pass + coverage ]  [ Failures or coverage < 80% ]
        |                         |
        v                         v
[ Gate 5: container phase ]   [ Read stack trace ]
        (Stage 6)                 |
                                  v
                         [ Patch failing class ]
                                  |
                                  v
                         [ Retry; max 3 times ]
                                  |
                   exhausted --> [ Safe-Stop / rollback to Gate 2 ]
```
