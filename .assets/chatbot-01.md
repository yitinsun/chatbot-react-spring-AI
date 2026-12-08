# Design chatbot functionalities based on the best industry practices

A real-time chatbot needs one full-duplex socket and a stream the user can
interrupt. Request-response REST is the wrong shape for that. This note
matches the specs. Where an older draft disagreed,
`specs/scenarios/03-ambiguous.md` records the pick.

## 1. Transport

* One raw WebSocket at `/ws/chat` carries JSON text and binary audio together.
* Do not add STOMP, Server-Sent Events, or a second socket.
* Client to server audio is one WAV per finished utterance. Server to client
  audio is one MP3 per sentence. Do not use Base64.
* Frame names stay those in `specs/contracts/websocket.md`.

## 2. Voice and typed turns

* The browser uses `@ricky0123/vad-react` (`useMicVAD`, `utils.encodeWAV`).
  Do not add a second capture graph. There is no push-to-talk button.
* Echo cancellation, noise suppression, and auto gain stay on, or the mic
  treats the assistant's own voice as a barge-in.
* On speech start, flush local playback and send `INTERRUPT`.
* Send one final `USER_TRANSCRIPT`. Do not render an interim transcript.
* `voiceReply` defaults to true. Typed text with `voiceReply` false is silent.
* Buffer tokens until `.`, `!`, `?`, or a newline, then synthesize that
  sentence. Later sentences wait for earlier audio (`concatMap`).

The chained path (transcription, streaming chat, sentence speech) is the
shipping pipeline. `gpt-4o-audio-preview` can accept audio, but its audio
output does not stream. Playbook `03-native-audio.md` therefore keeps the
chain. Do not add ElevenLabs or Gemini.

## 3. Memory and tools

* The model sees the newest 20 events of the WebSocket session, snapped to a
  turn boundary. Playbook `01-chat-memory-store.md` stores that session in
  MySQL 8 through Spring AI's JDBC session repository. The Redis chat-memory
  starter is only the deprecated stand-in already in the tree.
* Two tools, and no others, are named in playbook `02-tool-calling.md`:
  `remember_fact(fact)` and `list_facts()`. Rows live in `chat_fact` on that
  same MySQL 8 database. The model does not choose the conversation id.
* There is no order-status tool and no orders table.
* Tool text is a normal `AI_TEXT_TOKEN` stream. Do not add a tool frame.

## 4. Build order

1. Text tokens and `AI_DONE` on `/ws/chat`, with the session window.
2. Sentence speech as binary MP3, and text-only when voice reply is off.
3. One WAV in, one transcript, then the same reply path.
4. Barge-in, the 60-second idle close, and a text fallback when speech fails.
5. MySQL session memory, then the two fact tools. Do not swap in native
   audio until playbook 03 names a streaming release.
