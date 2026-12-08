# Frontend test plan

`npm test` from `frontend/` must pass. There is no coverage percentage for the client. Do not skip a failing test.

Doubles stand in for `AudioContext`, `WebSocket`, and `useMicVAD`. Tests must not open a microphone or a network socket.

## 1. `useAudioQueue`

| Case | Expect |
| --- | --- |
| Two chunks | The second `source.start` time is the first start plus the first buffer duration |
| `flushQueue` | Every active source is stopped, the set is empty, and `nextStartTime` equals `currentTime` |

## 2. `useConversationalBot`

| Case | Expect |
| --- | --- |
| Binary `onmessage` | `enqueueAudioChunk` receives that `ArrayBuffer` |
| `USER_TRANSCRIPT` | A user message with that text is appended |
| `AI_TEXT_TOKEN` on an empty list | A new assistant message with that token |
| Second `AI_TEXT_TOKEN` | The same assistant message text grows |
| `onSpeechStart` | `flushQueue` runs, then the socket sends `{"type":"INTERRUPT"}` |
| `onSpeechEnd` | The socket sends a binary frame |
| `sendTextMessage("Hi")` with the toggle on | Local user bubble, then `USER_TEXT` whose `voiceReply` is true |
| Toggle off | `sendTextMessage` sends `voiceReply` false |

Assert JSON by parsing the sent string. Do not assert a Markdown library snapshot of the whole page.
