# Brownfield scenario

**Intent:** change the running backend after Gate 4 without skipping the dependency allow-list or the WebSocket frames. This file is an evaluation index. The playbooks generate the changes.

**Decomposition:** one playbook → impact → code and tests → `mvn clean test` from `backend/`. A new `pom` dependency waits for a human signature.

| Order | Change | Playbook | What stays fixed |
| --- | --- | --- | --- |
| 1 | MySQL 8 session memory | `01-chat-memory-store.md` | Frames in `websocket.md`. Window of 20. |
| 2 | `remember_fact` and `list_facts` | `02-tool-calling.md` | No new frame type. Filler is `AI_TEXT_TOKEN`. |
| 3 | Keep the chained voice path | `03-native-audio.md` | No new starter. Client parser unchanged. |

**Orchestration path:** post–Gate 4, one playbook at a time. Greenfield already specifies `/ws/chat`. Do not reopen that path as a second design.

**Validation:** after each playbook, the greenfield tests still pass, plus the cases named in that playbook. Command remains `mvn clean test`.

**Outputs:**

- Playbook 01 is in the tree. `ChatClientConfig` builds `SessionAdvisors` with `EventFilter.lastN` on `CHAT_MEMORY_MAX` (default 20). The starter is `spring-ai-starter-model-session-jdbc` plus `mysql-connector-j`. The Redis chat-memory starter is gone. Compose runs `mysql:8.0` and passes `DB_HOST`, `DB_NAME`, `DB_USER`, and `DB_PASSWORD`. Tests use H2.
- Playbook 02 is in the tree. `remember_fact` and `list_facts` read the WebSocket session id from the tool context and store rows in `chat_fact`. No new frame type.
- Playbook 03 added no Java and no model starter. Voice turns stay on the chained pipeline.
- `mvn clean test` in `backend/` finished at 2026-12-08T16:02:50Z. Tests run: 19. Failures: 0. Errors: 0. JaCoCo line ratio 0.8906882591093117 (220 covered, 27 missed).
- Image `chatbot-react-spring-ai-chatbot:latest` was rebuilt at 2026-12-08T16:07:30Z from these sources. The container was not started. `OPENAI_API_KEY` is unset in this environment.
- The React client is under `frontend/`. `npm test` finished at 2026-12-08T06:48:28Z with 9 tests, 0 failures. There is no client coverage percentage. The client was not rebuilt for this revision.
