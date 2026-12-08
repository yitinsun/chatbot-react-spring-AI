# Frontend PRD: chatbot client

The React app is the human client for the backend in `specs/greenfield/PRD.md`. It types, speaks, barges in, and reads the streamed reply. It does not add frames the socket does not have.

Binding contract: `specs/contracts/websocket.md`. Vocabulary: `specs/domain/glossary.md`. Visual rules: `DESIGN.md`. The file map is `.assets/SDD-Structure.txt`.

Do not generate this client during the Java stages. Start after backend Gate 4.

## 1. What the user can do

1. Type a message and send it.
2. Leave **Voice reply** on (the default) so the assistant speaks, or turn it off for text only.
3. Talk without a push-to-talk button. The mic starts with the page. Speech end sends one WAV frame.
4. Interrupt the assistant by speaking. Playback stops locally and the server receives `INTERRUPT`.
5. Read the assistant reply as it streams, including Markdown and code blocks.

There is no account, no tool button, and no model picker.

## 2. Screens

One route, `/`, is the product.

### 2.1 Transcript

| Shown | Source |
| --- | --- |
| User bubble, plain text | Local append on send, or `USER_TRANSCRIPT` after a voice turn |
| Assistant bubble | `AI_TEXT_TOKEN` appended onto the latest assistant message; a new bubble starts when the last message is not the assistant |
| Error line | `ERROR.message` |

Do not render a second, italic interim transcript. v1 does not receive one.

### 2.2 Composer

| Control | Sends |
| --- | --- |
| Text field, required to send | `USER_TEXT.text` |
| Voice reply toggle, default on | `USER_TEXT.voiceReply` |
| Send | `USER_TEXT` after `flushQueue` |

Blank send does nothing. Do not send an empty `text`.

### 2.3 Microphone

`useMicVAD` from `@ricky0123/vad-react`, `startOnLoad: true`, with `echoCancellation`, `noiseSuppression`, and `autoGainControl` set true.

* `onSpeechStart`: `flushQueue()`, then send `INTERRUPT`.
* `onSpeechEnd`: `utils.encodeWAV` and send that `ArrayBuffer` as a binary frame when the socket is open.

Capture is this library. Do not add a second `AudioWorklet` capture path.

### 2.4 Playback

`useAudioQueue` schedules each binary frame with `decodeAudioData` so chunks play back to back. `flushQueue` stops active sources and resets the timeline to `currentTime`.

### 2.5 Socket

One `WebSocket` per page load, `binaryType` `arraybuffer`, URL from the Vite origin path `/ws/chat`. Close it on unmount.

| Inbound | UI |
| --- | --- |
| `ArrayBuffer` | `enqueueAudioChunk` |
| `USER_TRANSCRIPT` | Append a user message |
| `AI_TEXT_TOKEN` | Extend or start the assistant message |
| `AI_DONE` | Leave the text as-is. Clear Thinking. |
| `ERROR` | Show `message`. `TTS_FAILED` does not delete tokens already shown. |

## 3. State shown to the user

The page shows one of **Listening**, **Thinking**, or **Speaking**, plus whether the user is currently speaking (`userSpeaking`). Definitions are in `specs/domain/glossary.md`.
