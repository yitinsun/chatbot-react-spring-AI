# WebSocket contract: `/ws/chat`

Same frame types and error codes as `specs/greenfield/PRD.md`. Behavior of the session is `specs/greenfield/SYSTEM_DESIGN.md`. Vocabulary is `specs/domain/glossary.md`. The file map is `.assets/SDD-Structure.txt`.

* **URL:** `ws://localhost:8080/ws/chat` (Vite dev server proxies `/ws`).
* **Subprotocol:** none.
* **Text frames:** JSON objects, UTF-8.
* **Binary frames:** raw bytes. Client to server is WAV. Server to client is MP3.

Unknown `type` values and malformed JSON do not close the socket and do not require an `ERROR` frame.

## 1. Client to server

### 1.1 `USER_TEXT`

```json
{
  "type": "USER_TEXT",
  "text": "What is a WebSocket?",
  "voiceReply": true
}
```

`voiceReply` is optional. Absent means `true`. `text` must be a non-empty string or the server ignores the frame.

### 1.2 `INTERRUPT`

```json
{
  "type": "INTERRUPT"
}
```

Cancels the in-flight pipeline. No response frame is required.

### 1.3 Binary utterance

One complete WAV file (`utils.encodeWAV` on the client). Sent only when speech ends. Not a stream of silent PCM frames.

## 2. Server to client

### 2.1 `USER_TRANSCRIPT`

```json
{
  "type": "USER_TRANSCRIPT",
  "text": "What is a WebSocket?"
}
```

Sent once per voice turn, after transcription, before assistant tokens. Not used for typed turns.

### 2.2 `AI_TEXT_TOKEN`

```json
{
  "type": "AI_TEXT_TOKEN",
  "token": "A WebSocket "
}
```

`token` is a fragment, not a full message. The client appends fragments onto the current assistant bubble.

### 2.3 `AI_DONE`

```json
{
  "type": "AI_DONE"
}
```

Ends a chat turn. Not sent after `TRANSCRIPTION_FAILED`.

### 2.4 `ERROR`

```json
{
  "type": "ERROR",
  "code": "TTS_FAILED",
  "message": "Speech synthesis failed. The text reply continues."
}
```

`code` is one of `TRANSCRIPTION_FAILED`, `TTS_FAILED`, `MODEL_FAILED`. No other code is valid in v1.

### 2.5 Binary audio

One MP3 payload per sentence, in sentence order. The client plays them with `decodeAudioData` on a single scheduled timeline.

## 3. Orders that must hold

1. A new `USER_TEXT` or WAV cancels the previous pipeline before new tokens.
2. For a voice turn, `USER_TRANSCRIPT` comes before the first `AI_TEXT_TOKEN`.
3. Binary frames for sentence N are not sent before binary frames for sentence N−1.
4. `voiceReply: false` produces zero binary frames.
5. After `INTERRUPT`, that pipeline produces no further `AI_TEXT_TOKEN` and no further binary audio.
