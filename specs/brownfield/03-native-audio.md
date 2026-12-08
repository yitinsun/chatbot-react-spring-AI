# 03 — Native audio-to-audio

Brownfield playbook. Run only after playbook 02. `[APPROVED: yitin]` asks for current practice. The decision is to **keep the chained pipeline**.

Spring AI 2.1.0's OpenAI chat model can send WAV or MP3 into `gpt-4o-audio-preview` and can request audio output. That audio output is not supported on the streaming chat API. This product streams `AI_TEXT_TOKEN` and one MP3 frame per sentence, and barge-in cancels that stream. A non-streaming audio reply would drop both behaviors. A second provider (Gemini Live, ElevenLabs, or a raw Realtime socket) would also change `specs/contracts/websocket.md` or add a dependency that is outside the OpenAI starter.

## 1. What stays

* Voice turns stay `TranscriptionModel`, then `ChatClient`, then `TextToSpeechModel` on `Schedulers.boundedElastic()`.
* Typed `USER_TEXT` stays on `ChatClient`.
* The client still sends one WAV and still receives `USER_TRANSCRIPT`, `AI_TEXT_TOKEN`, ordered binary audio, and `AI_DONE`.
* No new model starter. Do not set `spring.ai.openai.chat.options.model` to `gpt-4o-audio-preview` for the live socket.

## 2. When this playbook may be reopened

Reopen only after a human signature names a Spring AI release whose existing `spring-ai-starter-model-openai` streams text tokens and ordered audio frames from one voice-turn call, with no new frame type and no second vendor. Until that release is named, this playbook adds no Java and no `pom` dependency.

## 3. Tests

No new test. The voice-turn row in `VoiceChatWebSocketHandlerIT` remains the guard: `USER_TRANSCRIPT`, then assistant tokens, then ordered binary frames. `mvn clean test` from `backend/` stays the gate.
