# System design: WebFlux session and chained pipeline

Binding product rules are `PRD.md`. The wire shapes are `specs/contracts/websocket.md`. Stack pins are `TECH_STACK.md`. Design notes `.assets/chatbot-01.md` and `.assets/chatbot-02.md` supply the pipeline. This file is the version that may be implemented. The file map is `.assets/SDD-Structure.txt`.

## 1. Module layout

Package root: `com.yitinsun.chatbot`.

| Path | Role |
| --- | --- |
| `backend/src/main/java/com/yitinsun/chatbot/ChatbotApplication.java` | Boot entry |
| `backend/src/main/java/com/yitinsun/chatbot/config/WebSocketConfig.java` | Maps `/ws/chat` |
| `backend/src/main/java/com/yitinsun/chatbot/config/ChatClientConfig.java` | Session advisors and the two fact tools |
| `backend/src/main/java/com/yitinsun/chatbot/facts/ChatFactTools.java` | `remember_fact` and `list_facts` |
| `backend/src/main/java/com/yitinsun/chatbot/facts/JdbcChatFactRepository.java` | `chat_fact` rows |
| `backend/src/main/java/com/yitinsun/chatbot/ws/VoiceChatWebSocketHandler.java` | Session, turns, cancel |
| `backend/src/main/java/com/yitinsun/chatbot/pipeline/SentenceBuffer.java` | Token flux to sentences |
| `backend/src/main/resources/application.yml` | Key placeholder, model ids, datasource, window, idle timeout |
| `backend/src/main/resources/db/schema.sql` | `chat_fact` only |

MySQL 8 holds the Spring AI session tables and `chat_fact`. There is no JPA module and no second database. Session DDL stays in Spring AI's script.

## 2. Type names from the design note

`.assets/chatbot-02.md` injects `SpeechModel`. That type is removed in Spring AI 2.1. v1 injects `org.springframework.ai.audio.tts.TextToSpeechModel`.

| Design note | v1 type |
| --- | --- |
| `SpeechModel` | `TextToSpeechModel` |
| `TranscriptionModel` | `TranscriptionModel` |
| `ChatClient` | `ChatClient` |
| `MessageChatMemoryAdvisor` + `MessageWindowChatMemory` | Not the store. `ChatClientConfig` uses `SessionAdvisors` and `EventFilter.lastN`. The handler still passes `ChatMemory.CONVERSATION_ID`. |
| `spring-ai-openai` | `spring-ai-starter-model-openai` |

`TextToSpeechModel.call` takes a prompt object and returns a `TextToSpeechResponse`. The handler pulls the audio bytes from that response and writes a binary WebSocket frame. It does not require a `call(String)` method.

Transcription stays the shape in the design note: a `ByteArrayResource` named `speech.wav` inside an `AudioTranscriptionPrompt`, executed with `Mono.fromCallable` on `Schedulers.boundedElastic()`.

## 3. WebSocket registration

`WebSocketConfig` exposes a `SimpleUrlHandlerMapping` of order 1 whose only entry is `/ws/chat` → `VoiceChatWebSocketHandler`, plus a `WebSocketHandlerAdapter` bean. Do not add STOMP or a second mapping.

## 4. Per-connection state

`handle(WebSocketSession)` creates:

* `conversationId = session.getId()`
* `Sinks.Many<WebSocketMessage> outboundSink = Sinks.many().unicast().onBackpressureBuffer()`
* `AtomicReference<Disposable> activePipeline`

Inbound is `session.receive()`. Outbound is `session.send(outboundSink.asFlux())`. Both run together (`Mono.zip`). `doFinally` on inbound calls `cancelActivePipeline`.

Each inbound frame resets the idle clock. When `WS_IDLE_TIMEOUT` elapses with no inbound frame, cancel the pipeline and close the session.

## 5. Inbound dispatch

Binary frame:

1. Copy the payload bytes.
2. `cancelActivePipeline`.
3. `startVoiceTurn`.

Text frame: `handleControlOrTextFrame`.

* `INTERRUPT`: cancel only.
* `USER_TEXT`: cancel, read `text` and `voiceReply` (default **true**), ignore blank text, otherwise `runAiResponsePipeline`.
* Any other `type`, or JSON that does not parse: ignore.

## 6. Voice turn

`startVoiceTurn` transcribes on `boundedElastic`. On success, emit `USER_TRANSCRIPT`, then call `runAiResponsePipeline` with `voiceReply` true. Store the transcription disposable in `activePipeline` until the reply pipeline replaces it.

On failure or a blank transcript, emit `ERROR` / `TRANSCRIPTION_FAILED` and do not start the chat stream.

## 7. Reply pipeline

```text
chatClient.prompt()
    .user(userText)
    .advisors(conversation id = session id)
    .stream()
    .content()
```

The token flux is shared.

* Every token emits `AI_TEXT_TOKEN` while the pipeline is still the active one.
* `voiceReply` false: subscribe to the token flux, then emit `AI_DONE`. No speech call.
* `voiceReply` true: `SentenceBuffer` then `concatMap`. Each sentence calls `TextToSpeechModel` on `boundedElastic`. The audio bytes are wrapped in `session.binaryMessage`. After the last sentence, emit `AI_DONE`.
* Chat failure: emit `ERROR` / `MODEL_FAILED`, then `AI_DONE` if the session is open.
* Speech failure for a sentence: emit `ERROR` / `TTS_FAILED`, do not send further binary frames, let remaining tokens finish, then `AI_DONE`.

`cancelActivePipeline` disposes the current `Disposable` and clears the reference. A disposed pipeline must not emit later tokens or audio.

## 8. Sentence buffer

`SentenceBuffer.sentences(Flux<String> tokens)` implements the scan in `.assets/chatbot-02.md`:

* Append each token to a buffer.
* Scan from the end for `.`, `!`, `?`, or `\n`.
* If one exists at index `boundary`, emit `buffer[0..boundary]` trimmed when non-empty, then delete through `boundary`.
* On complete, emit the trimmed remainder when non-empty.

Abbreviations such as `Mr.` can split a sentence. v1 does not add a special case. See `specs/scenarios/03-ambiguous.md`.

## 9. Memory and tools

`ChatClientConfig` (`@Profile("!test")`) builds `ChatClient` with `SessionAdvisors.builder(sessionService).sessionIdInToolContext(true)` and `EventFilter.lastN` on `app.chat.memory-max-messages` (default **20**), then `defaultTools(chatFactTools)`. Do not also register `MessageWindowChatMemory` or `MessageChatMemoryAdvisor`.

The handler still passes the WebSocket session id on `ChatMemory.CONVERSATION_ID`. That key is the same string the session advisor reads. Voice and text turns use that id. The advisor find-or-creates the session. The handler does not call find-or-create itself.

`remember_fact` and `list_facts` read the conversation id from `SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY`. Rows go to `chat_fact` through `JdbcChatFactRepository`. No other `@Tool` method. No `TOOL` frame. Tool text is `AI_TEXT_TOKEN`.

## 10. JSON emit

`emitJson` writes `objectMapper.writeValueAsString` as a text frame through `sink.tryEmitNext`. A serialization failure is swallowed for that payload only. The session is not closed. Payloads must not include `OPENAI_API_KEY`.

## 11. What this design does not include

A `TOOL` frame, native multimodal audio, Redis, JPA, a second database, and a REST chat API. MySQL 8 session memory and the two fact tools are in. Frame types stay those in `specs/contracts/websocket.md`.
