# Frontend design

Rules for the single page in `specs/frontend/PRD.md`. Do not add a component library, a second page, or a stock-photo library. The page may use the three local images named below and dialogue bubbles. Do not add frame types.

## 1. Layout

One column on a warm paper background:

1. A wide local scene image, `frontend/src/assets/conversation-scene.jpg`, above the status line. It is decorative.
2. A status line for Listening, Thinking, or Speaking.
3. A transcript of dialogue bubbles that grows downward. The latest turn stays in view.
4. A composer: rounded text field, Send, and a Voice reply toggle that is on when the page loads.

No push-to-talk button. No second page.

User bubbles sit toward the right with `frontend/src/assets/user-portrait.jpg`. Assistant bubbles sit toward the left with `frontend/src/assets/assistant-portrait.jpg`. User text stays plain. Assistant text stays Markdown.

## 2. Transcript

* User text is plain. Do not run it through the Markdown renderer.
* Assistant text is Markdown, including fenced code.
* Streaming tokens update the same assistant bubble until `AI_DONE` or a terminal error that ends the turn.
* `ERROR.message` sits under the current turn in ordinary text. It is not a chat bubble from the assistant.

## 3. Status

| Label | When |
| --- | --- |
| Listening | VAD is active, the user is not speaking, playback is idle, and the client is not waiting on the first token |
| Thinking | A `USER_TEXT` or WAV was sent, and neither the first `AI_TEXT_TOKEN` nor a terminal `ERROR` has arrived |
| Speaking | The audio queue has a playing or scheduled buffer |

`userSpeaking` may be shown in addition to the label. It does not replace Listening / Thinking / Speaking.

A waveform or orb is optional. If present, it may only reflect mic amplitude while the user is speaking and playback activity while Speaking. It must not be a second status vocabulary.

## 4. Motion and sound

Playback uses the scheduled timeline in `useAudioQueue`. Do not start a new `AudioContext` per chunk. Barge-in is silent: stop the buffers, then send `INTERRUPT`. Do not play a cue sound.
