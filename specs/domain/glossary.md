# Glossary

Shared names for the backend and the React client. Frame types and error codes are defined in `specs/greenfield/PRD.md` and `specs/contracts/websocket.md`.

| Term | Meaning |
| --- | --- |
| Session | One WebSocket at `/ws/chat`. Conversation id is `session.getId()`. |
| Turn | One user input (typed text or one WAV) and the assistant reply that follows it, until `AI_DONE`, a terminal `ERROR`, or cancel. |
| Voice reply | `voiceReply` on `USER_TEXT`. Default **true**. When false, the reply is text only. A voice turn is always spoken. |
| Chained pipeline | Transcribe audio (if any), stream chat tokens, synthesize each sentence. v1 pipeline. |
| Native audio | A model that accepts audio and returns audio. Not v1. Playbook `03-native-audio.md`. |
| Barge-in | User speech or `INTERRUPT` while a reply is in flight. Client flushes playback. Server disposes the active `Flux`. |
| Sentence | A slice of the token stream ending at `.`, `!`, `?`, or newline, using the scan in `SYSTEM_DESIGN.md`. |
| Interim transcript | A partial user transcript while they are still speaking. Not v1. The server sends one final `USER_TRANSCRIPT`. |
| Listening | Mic VAD is loaded, the user is not speaking, and the assistant is not speaking. |
| Thinking | A turn was sent and the first `AI_TEXT_TOKEN` or terminal `ERROR` has not arrived. |
| Speaking | The playback queue has a current or scheduled buffer. |
| Memory window | The newest **20** events of this WebSocket session, snapped to a turn boundary, in MySQL 8 through the Spring AI JDBC session repository. |
| Design note | `.assets/chatbot-01.md` or `.assets/chatbot-02.md`. Not binding where `specs/scenarios/03-ambiguous.md` picks the other option. |
