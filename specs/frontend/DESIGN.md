# Frontend design

Rules for the single page in `specs/frontend/PRD.md`. The design notes do not name a palette, a typeface, or illustrations. Do not add a visual brand, a component library, or stock art during v1.

## 1. Layout

One column:

1. A status line for Listening, Thinking, or Speaking.
2. A transcript that grows downward. The latest turn stays in view.
3. A composer: text field, Send, and a Voice reply toggle that is on when the page loads.

No push-to-talk button. No second page.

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
