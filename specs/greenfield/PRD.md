# Product Requirement Document (PRD): Real-time conversational chatbot

## 1. Executive summary

Build a single-user, real-time chatbot. The person can type or speak. The assistant streams text and, when voice reply is on, speaks back sentence by sentence. v1 is one Spring WebFlux service using the chained pipeline (speech-to-text, then a streaming chat model, then sentence-level text-to-speech). The React client is a later pass and is not part of this PRD.

Design inputs are `.assets/chatbot-01.md` and `.assets/chatbot-02.md`. The file map is `.assets/SDD-Structure.txt`. Closed conflicts are in `specs/scenarios/03-ambiguous.md`.

**Out of v1 (re-plan or a signed brownfield playbook if requested later):** native audio-to-audio, STOMP, Server-Sent Events, a second model vendor, Redis, any tool other than `remember_fact` and `list_facts`, interim transcripts, Base64 audio, push-to-talk, accounts, Spring Security.

## 2. Functional requirements

### 2.1 Session

* **Endpoint:** WebSocket `/ws/chat` on port **8080**.
* The socket carries JSON text frames and binary frames on the same connection.
* One browser session has one conversation. The conversation id is the WebSocket session id.
* Idle socket: if no inbound frame arrives for **60 seconds** (`WS_IDLE_TIMEOUT`), cancel the active pipeline and close the session.
* On disconnect, cancel the active pipeline and drop the outbound buffer.

### 2.2 Text turn

* **Client frame:** `{"type":"USER_TEXT","text":"...","voiceReply":true}`
* `voiceReply` may be omitted. Omitted means **true**.
* Blank or missing `text` is ignored. The session stays open.
* The server cancels any in-flight pipeline, then streams the reply.
* Each text fragment is `{"type":"AI_TEXT_TOKEN","token":"..."}`.
* The turn ends with `{"type":"AI_DONE"}`.
* When `voiceReply` is **false**, the server sends tokens and `AI_DONE` only. It does not call the speech model and does not send binary frames.

### 2.3 Voice turn

* The client sends one binary frame per finished utterance. The bytes are a WAV file. The server does not receive silence between utterances.
* The server transcribes that WAV, then sends `{"type":"USER_TRANSCRIPT","text":"..."}` once. v1 has no interim transcript.
* A blank transcript does not call the chat model. The server sends `ERROR` / `TRANSCRIPTION_FAILED` and does not send `AI_DONE`.
* A non-blank transcript starts the same reply pipeline as a text turn with `voiceReply: true`.

### 2.4 Spoken reply

* The server does not wait for the full answer before speech.
* It buffers tokens until `.`, `!`, `?`, or a newline, sends that sentence to the speech model, and sends the resulting audio as one binary frame.
* Sentences are spoken in order. A later sentence must not start a binary frame before the earlier sentence's frame has been sent.
* Audio bytes are MP3. They are not Base64 and not wrapped in JSON.
* Text tokens are still sent as they arrive, including while a sentence is being synthesized.

### 2.5 Barge-in

* **Client frame:** `{"type":"INTERRUPT"}`
* The server disposes the active chat and speech pipeline immediately.
* Tokens and audio from the cancelled pipeline must not be sent after the interrupt.
* A new `USER_TEXT` or a new WAV also cancels the previous pipeline before the new turn starts.
* There is no push-to-talk control in v1.

### 2.6 Failures

| Code | When | What still happens |
| --- | --- | --- |
| `TRANSCRIPTION_FAILED` | Transcription throws, or the transcript is blank | No chat call, no audio, no `AI_DONE` |
| `TTS_FAILED` | A sentence cannot be synthesized | Stop further audio. Keep sending text tokens. Then `AI_DONE` |
| `MODEL_FAILED` | The chat stream fails | Send `ERROR`, then `AI_DONE` if the socket is still open |

Error shape: `{"type":"ERROR","code":"<CODE>","message":"..."}`. `message` is safe to show. It must not contain the API key.

Malformed JSON is ignored. The session stays open. Unknown `type` values are ignored.

### 2.7 Memory

* Text turns and voice turns share one memory for the session.
* The model sees the newest **20** events, snapped to a turn boundary (`CHAT_MEMORY_MAX`, default 20).
* The store is MySQL 8 session memory, as signed in `specs/brownfield/01-chat-memory-store.md`. Session tables come from Spring AI's script. Do not keep an in-process `MessageWindowChatMemory` beside it.
* Two tools, and no others, are signed in `specs/brownfield/02-tool-calling.md`: `remember_fact` and `list_facts` on table `chat_fact`. Tool text is `AI_TEXT_TOKEN`. There is no `TOOL` frame.

## 3. Non-functional requirements

* Voice and text must not be handled by a request-response REST call. The transport is the WebSocket in `specs/contracts/websocket.md`.
* Transcription and speech calls must not run on the Netty event loop. Use a bounded elastic scheduler.
* v1 does not define a numeric time-to-first-audio gate. The sentence buffer is the design control.
* Tests in `TESTING_PLAN.md` must pass without a live model key.

## 4. Technical grounding

* **Runtime:** Java 21.
* **Module:** `backend/` (Maven, Spring Boot 4.2.x, Spring AI 2.1.x, WebFlux).
* **Pipeline:** chained. Native audio is not this PRD.
* **Contract:** `specs/contracts/websocket.md` names the same frame types and codes as this file.
* Do not generate `frontend/` from this PRD.
