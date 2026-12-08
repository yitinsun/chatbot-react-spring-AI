# Ambiguous requirements — decisions

Intent: `.assets/chatbot-01.md` and `.assets/chatbot-02.md` describe the same product in two ways. This file records the options, the v1 pick, and the risk. It does not assign implementation tasks. New frame types stay halted until a human signature.

Lifecycle: `REQUIREMENTS` / `REPLAN` → append `SDLC_AUDIT_LOG.json`. The file map is `.assets/SDD-Structure.txt`.

---

## Pipeline

**Conflict:** an earlier draft of chatbot-01 recommended native audio-to-audio. chatbot-02 specifies STT, then `ChatClient`, then sentence TTS.

| Option | Risk |
| --- | --- |
| A. Native multimodal model | Lowest latency. The coded design does not implement it. |
| B. Chained pipeline from chatbot-02 | Matches the handler, the hooks, and the phases. Extra model hops. |

**v1 pick: B.** Playbook `03-native-audio.md` keeps that chain. `gpt-4o-audio-preview` audio output does not stream, so it is not the live socket.

---

## Transport

**Conflict:** chatbot-01 allows STOMP or a raw socket, and SSE for text. chatbot-02 is a raw reactive handler on `/ws/chat` for text and binary.

**v1 pick:** one raw WebFlux handler at `/ws/chat`. No STOMP. No SSE. Text-only replies are `voiceReply: false` on that same socket.

---

## Library generation

**Conflict:** the design notes name `SpeechModel`, `MessageChatMemoryAdvisor`, and `spring-ai-openai`. Spring AI 2.1 on Boot 4.2 removes `SpeechModel` and deprecates the chat-memory advisor.

**v1 pick:** Spring Boot **4.2.x**, Spring AI **2.1.x**, artifact `spring-ai-starter-model-openai`. Inject `TextToSpeechModel`. Gate 3 used in-memory `MessageWindowChatMemory` (max **20**). That store is retired. The current store is playbook 01.

---

## Memory store

**Vague phrase:** "Redis or a database" with no schema.

**Gate 3 pick:** in-memory window only. A restart dropped the conversation. No Redis and no JDBC in that gate.

**Current pick:** playbook `01-chat-memory-store.md` is signed and running. The window is MySQL 8 session memory (`spring-ai-starter-model-session-jdbc`). The Redis chat-memory starter is removed. Do not restore `MessageWindowChatMemory`.

---

## User audio on the wire

**Conflict:** an earlier draft of chatbot-01 allowed Base64, PCM, or MP3, and an `AudioWorklet` capture path. chatbot-02 sends a WAV binary frame from `utils.encodeWAV` and plays server audio with `decodeAudioData`.

**v1 pick:** client → server binary WAV, one frame per utterance. Server → client binary MP3, one frame per sentence. Capture is `@ricky0123/vad-react`. Playback is `useAudioQueue`. No Base64. No second capture graph.

---

## Interim transcripts

**Conflict:** an earlier draft of chatbot-01 showed a muted interim user transcript. chatbot-02 emits one `USER_TRANSCRIPT` after transcription returns.

**v1 pick:** one final `USER_TRANSCRIPT`. No interim frame.

---

## `ConversationTurn`

**Vague phrase:** both inputs "normalize into a single ConversationTurn event."

**v1 pick:** there is no `ConversationTurn` JSON type. A typed turn is `USER_TEXT`. A spoken turn is a WAV frame plus the server's `USER_TRANSCRIPT`. Both call `runAiResponsePipeline`.

---

## Errors

**Gap:** chatbot-02 swallows JSON serialization failures and does not name an error frame. chatbot-01 asks for a text-only fallback when TTS fails.

**v1 pick:** `ERROR` codes `TRANSCRIPTION_FAILED`, `TTS_FAILED`, and `MODEL_FAILED`, as in `specs/contracts/websocket.md`. Malformed client JSON stays ignored. TTS failure keeps the text stream.

---

## Idle time and abbreviations

**Gap:** no idle duration. The sentence scan treats `Mr.` as a boundary.

**v1 pick:** idle **60 seconds** (`WS_IDLE_TIMEOUT`). The scan stays the simple delimiter scan. Neither is a reason to add a frame type.

---

## Tools

**Vague phrase:** an older draft named `@Tool` for "order status" with no function signature.

**Gate 3 pick:** no tools. Do not invent an orders table.

**Current pick:** playbook `02-tool-calling.md` is signed and running. The only tools are `remember_fact(fact)` and `list_facts()` on MySQL table `chat_fact`. The conversation id is the WebSocket session id, not a model argument. Do not add a third tool or a `TOOL` frame.

---

## Orchestration runtime

**v1 pick:** Cursor agent + `specs/greenfield/ORCHESTRATION_MANIFEST.md` + `GATE2_APPROVAL.txt` + append-only `SDLC_AUDIT_LOG.json` / `SDLC_METRICS.json`. Not a graph runtime inside the Spring process.

---

## Follow-through not taken

An `AudioWorklet` capture path, SSE text turns, and a `ConversationTurn` frame were considered. They contradict the v1 picks above. Not part of greenfield.
