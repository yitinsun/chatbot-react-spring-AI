# Greenfield scenario

**Intent:** build the chatbot backend from specs. This file is an evaluation index. It does not generate code. The file map is `.assets/SDD-Structure.txt`.

## Decomposition

1. Requirements → `specs/greenfield/PRD.md` and `specs/contracts/websocket.md` (Gate 1: `/ws/chat`, chained pipeline, Java 21, WebFlux).
2. Architecture → `SYSTEM_DESIGN.md`, `TECH_STACK.md` (Gate 2: a human line `[APPROVED: …]` in `GATE2_APPROVAL.txt`).
3. Implementation in order, after approval (Gate 3 sync):
   - **3A** text frames, `ChatClient` stream, in-memory window (Gate 3 only; playbook 01 replaced that window)
   - **3B** `SentenceBuffer` and MP3 binary frames
   - **3C** WAV in, `TranscriptionModel`, `USER_TRANSCRIPT`
4. Tests / compliance (Gate 4): `mvn clean test` from `backend/`, JaCoCo ≥ 80%, doubles only, no `@Disabled`.

**Orchestration path:** Stages 1→2→HITL→3A→3B→3C→4, as in `specs/greenfield/ORCHESTRATION_MANIFEST.md`.

**Validation (when Stage 4 runs):** `SentenceBufferTest`, `VoiceChatWebSocketHandlerIT`. Command: `mvn clean test` on JDK 21 from `backend/`.

**Outputs present in the workspace:**

- Backend sources: `backend/pom.xml`, `backend/src/main/java/com/yitinsun/chatbot/` (`ChatbotApplication`, `config/WebSocketConfig`, `config/ChatClientConfig`, `config/JsonConfig`, `pipeline/SentenceBuffer`, `ws/VoiceChatWebSocketHandler`), and tests `SentenceBufferTest`, `VoiceChatWebSocketHandlerIT`, `TestDoubles`.
- `mvn clean test` in `backend/` finished at 2026-12-08T04:18:53Z. Tests run: 15. Failures: 0. Errors: 0. JaCoCo line ratio 0.8962264150943396 (190 covered, 22 missed) from `backend/target/site/jacoco/jacoco.csv`. The 0.80 check passed.
- `backend/Dockerfile` and root `docker-compose.yml`. Image `chatbot-react-spring-ai-chatbot:latest` was built at 2026-12-08T04:26:27Z from the Gate 4 sources. Playbook 01 rebuilt that tag; the later build is in `specs/scenarios/02-brownfield.md`. The container was not started. `OPENAI_API_KEY` is unset in this environment. Stage 7 stays open.

Policy: `specs/greenfield/ORCHESTRATION_MANIFEST.md`. Stage 7 is not started.
