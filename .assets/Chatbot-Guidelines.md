# Conversational chatbot — guidelines

Brochure for the person on the page and for anyone reviewing the lab.
It states why the chat exists, the rules the design follows, and how to
use the page. It does not add frame types, ports, or model ids. Those
stay in `.assets/SDD-Structure.txt` and `specs/`. The key and Compose
commands are in `README.md`.

## Contents

1. [Business purpose](#1-business-purpose)
2. [Design principles](#2-design-principles)
3. [How one turn is answered](#3-how-one-turn-is-answered)
4. [User manual](#4-user-manual)
5. [What this version does not do](#5-what-this-version-does-not-do)

## 1. Business purpose

One person talks or types with one assistant. The reply streams as text.
When voice reply is on, the assistant also speaks each finished sentence
while the rest of the answer is still arriving. The person can interrupt
by starting to speak.

v1 is one Spring WebFlux service and one React page. There is no account
and no second model vendor. The socket is raw WebSocket `/ws/chat`.

Signed playbooks after Gate 4 keep that socket and add two things the
greenfield PRD left out: MySQL 8 session memory, and two fact tools.
Playbook 03 keeps the chained voice path.

### Who it is for

| Reader | What they use the lab for |
| --- | --- |
| The person on the page | Type, talk, interrupt, and read the streamed reply. |
| Someone running the lab | Start MySQL, the backend, and the page. Set `OPENAI_API_KEY`. |
| Someone reviewing the design | Frames, the chained pipeline, the window of 20, and the two tools. |

### What a turn does

| Turn | What you get |
| --- | --- |
| Typed, Voice reply on | Assistant text as it arrives, plus one MP3 per sentence. |
| Typed, Voice reply off | Assistant text and `AI_DONE` only. No audio. |
| Spoken | One WAV in. One `USER_TRANSCRIPT`. Then the spoken reply path. |
| Interrupt | Local playback stops. The server drops the rest of that reply. |

A blank typed send does nothing. A blank transcript does not call the
chat model and does not end with `AI_DONE`.

## 2. Design principles

1. **One socket.** JSON text and binary audio share `/ws/chat`. No STOMP,
   no Server-Sent Events, no Base64, and no second socket.
2. **A chained pipeline.** Speech-to-text, then a streaming chat model,
   then sentence speech. Native audio-to-audio stays closed until a human
   names a Spring AI release that can stream tokens and ordered audio
   from one voice-turn call.
3. **Sentences in order.** The buffer splits on `.`, `!`, `?`, or a
   newline. A later MP3 waits for the earlier one. `Mr.` may split.
4. **Barge-in is silent.** Playback stops, then the page sends
   `INTERRUPT`. A new typed or spoken turn also cancels the previous one.
5. **Named failures only.** `TRANSCRIPTION_FAILED`, `TTS_FAILED`, and
   `MODEL_FAILED`. Speech failure keeps the text. A transcription failure
   does not send `AI_DONE`. A model failure sends `ERROR`, then `AI_DONE`
   if the socket is still open. The message must not contain the API key.
6. **One conversation per socket.** The conversation id is the WebSocket
   session id. Typed and spoken turns share it.
7. **A window of 20 in MySQL 8.** The model sees the newest 20 events,
   snapped to a turn boundary. Session tables come from Spring AI's
   script. An idle socket closes after 60 seconds.
8. **Two tools, and no tool frame.** `remember_fact` and `list_facts`
   store rows in `chat_fact`. The model does not choose the conversation
   id. Tool text is ordinary assistant tokens.
9. **One page, no account.** The client does not add frame types, a
   push-to-talk button, or a login wall.
10. **Tests do not call OpenAI.** Backend tests use doubles and H2.
    `mvn clean test` from `backend/` is the gate. The client has no
    coverage percentage.

## 3. How one turn is answered

```mermaid
flowchart TD
  input[Typed text or one WAV] --> cancel[Cancel the previous pipeline]
  cancel --> kind{WAV?}
  kind -->|yes| stt[TranscriptionModel]
  stt -->|blank or throw| sttFail[TRANSCRIPTION_FAILED, no AI_DONE]
  stt -->|text| chat[ChatClient stream]
  kind -->|USER_TEXT| chat
  chat -->|stream fails| modelFail[MODEL_FAILED, then AI_DONE]
  chat --> tokens[AI_TEXT_TOKEN]
  tokens --> voice{Voice reply or spoken turn?}
  voice -->|no| done[AI_DONE]
  voice -->|yes| sentence[Sentence buffer]
  sentence --> tts[TextToSpeechModel, one MP3 per sentence]
  tts -->|a sentence fails| ttsFail[TTS_FAILED, text continues, then AI_DONE]
  tts --> done
```

The live models, from `specs/greenfield/TECH_STACK.md`:

| Role | Model id | Property |
| --- | --- | --- |
| Chat | `gpt-4o-mini` | `OPENAI_CHAT_MODEL` |
| Transcription | `whisper-1` | `OPENAI_STT_MODEL` |
| Speech | `gpt-4o-mini-tts`, voice `alloy`, MP3 | `OPENAI_TTS_MODEL`, `OPENAI_TTS_VOICE` |

`gpt-4o-audio-preview` is not the live chat model. Its audio output does
not stream.

| Code | Message the page can show | What else happens |
| --- | --- | --- |
| `TRANSCRIPTION_FAILED` | `Empty transcript.` or `Transcription failed.` | No chat call and no `AI_DONE`. |
| `TTS_FAILED` | `Speech synthesis failed. The text reply continues.` | Later audio stops. Tokens stay. Then `AI_DONE`. |
| `MODEL_FAILED` | `The chat model failed.` | Then `AI_DONE` if the socket is open. |

Malformed JSON and unknown frame types are ignored. The socket stays open.

### Where the pieces sit

```mermaid
flowchart LR
  page[Page :5173] --> vite[Vite proxy /ws]
  vite --> api[chatbot-service :8080]
  api --> openai[OpenAI]
  api --> mysql[(MySQL chatbot_dev :3306)]
```

The page talks to the Vite origin. Vite proxies `/ws` to
`http://localhost:8080`. The backend does not add a CORS filter.

MySQL database `chatbot_dev` is the session store and the `chat_fact`
table. On this machine the host server already listens on port 3306, so
Compose must not start a second database on that port. Java reads
`DB_HOST`, `DB_NAME`, `DB_USER`, and `DB_PASSWORD`. Do not copy the
password into notes, tickets, or the audit log.

## 4. User manual

### 4.1 Before you open the page

Follow `README.md` for the key and for Compose. In short:

1. Set `OPENAI_API_KEY` for your user account, open a new terminal, and
   confirm it is set without printing the value. A process that is
   already running does not see a variable you set afterwards.
2. Do not paste the key into chat, YAML, Java, the audit log, or this
   file. The placeholder in the README is `your-key-here`.
3. Confirm MySQL is listening on port 3306 and database `chatbot_dev`
   exists. Name `DB_PASSWORD`. Do not write the value down here.
4. From `backend/`, start the service with `mvn -B spring-boot:run`.
   The command belongs in `backend/`. The repo root has no Spring Boot
   plugin.
5. From `frontend/`, run `npm install` once, then `npm run dev`.
6. Open `http://localhost:5173`.

The page opens one WebSocket and closes it when you leave. It does not
open a second one if that socket dies. Refresh the tab after the backend
restarts.

Stop the backend and the Vite process with Ctrl+C in their terminals.
Stopping MySQL affects other labs on this machine.

### 4.2 How the screen is organized

One column. No brand palette is specified.

1. A status line: Listening, Thinking, or Speaking. While you are
   speaking it also shows that you are speaking.
2. A transcript that grows downward. Your text is plain. The assistant
   text is Markdown, including code blocks.
3. A composer: a message field, Send, and Voice reply. Voice reply is on
   when the page loads.

An error sits under the current turn in ordinary text. It is not an
assistant bubble. There is no push-to-talk button and no second page.

### 4.3 Status

| Label | When |
| --- | --- |
| Listening | The mic is active, you are not speaking, playback is idle, and the page is not waiting on the first token. |
| Thinking | A text frame or a WAV was sent, and neither the first token nor a terminal error has arrived. |
| Speaking | An audio buffer is playing or scheduled. |

Thinking means the frame left the page. A closed socket does not stay on
Thinking. It shows `Not connected to the chat server. Refresh the page.`
and leaves the draft in the box.

### 4.4 Talking

1. Allow the microphone. Capture starts with the page. Echo cancellation,
   noise suppression, and auto gain stay on so the assistant's own voice
   is less likely to count as an interruption.
2. Speak, then pause. The page sends one WAV for that utterance.
3. Your words appear when `USER_TRANSCRIPT` arrives. There is no interim
   line while you are still talking.
4. If you speak while the assistant is talking, playback stops and the
   server cancels that reply.

### 4.5 Typing

1. Type in Message and press Send.
2. With Voice reply on, read the tokens and hear each sentence.
3. Turn Voice reply off for a silent text reply.
4. A blank message is not sent. The draft stays.

### 4.6 When the page looks stuck

| What you see | What to do |
| --- | --- |
| Your lines and Thinking, and no error, on a tab opened while the backend was down | Refresh after port 8080 is listening. That tab's socket is already closed. |
| `Not connected to the chat server. Refresh the page.` | Start the backend from `backend/`, then refresh. |
| `The chat model failed.` and the status returns to Listening | The server reached OpenAI and the call failed. If the backend log says the account has no credits, add credits and send again. Do not paste the key into the page. |
| `Speech synthesis failed. The text reply continues.` | Read the text. Later sentences are not spoken. |
| `Empty transcript.` or `Transcription failed.` | No assistant reply for that utterance. |
| The socket goes quiet after a minute with no frames | The idle limit is 60 seconds. Refresh. |

### 4.7 Facts the assistant can store

Ask it to remember a short fact, or to list what it has stored. There is
no tool button. The model calls `remember_fact` or `list_facts`. A fact
must be 1 to 512 characters. The list is oldest first, at most 20, and
only for this conversation. A blank fact is refused. Another browser
session does not see these rows.

## 5. What this version does not do

- No login, no accounts, and no Spring Security.
- No STOMP, Server-Sent Events, push-to-talk, interim transcript, Base64
  audio, or a second capture path.
- No ElevenLabs, Gemini, or a second model starter. The live chat model
  stays `gpt-4o-mini`.
- No order-status tool and no orders table.
- No Redis. The Redis chat-memory starter was removed when MySQL session
  memory landed.
- No numeric time-to-first-audio gate. The sentence buffer is the control.
- The container image `chatbot-react-spring-ai-chatbot:latest` was rebuilt
  on 2026-12-08. The container was not started. Stage 7 stays open.

Frame types: `specs/contracts/websocket.md`. Page behavior:
`specs/frontend/PRD.md` and `specs/frontend/DESIGN.md`.
