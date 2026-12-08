# Agentic orchestration and lifecycle governance manifest

This manifest defines the stateful execution graph, gate criteria, and governance constraints for the backend chatbot SDLC. The Java module is `backend/`. Frontend work is outside this graph. The file map is `.assets/SDD-Structure.txt`.

## 1. Lifecycle state machine

```text
[1. REQUIREMENTS] --(Gate 1)--> [2. ARCHITECTURE] --(Gate 2: HITL)--> [3. IMPLEMENTATION]
       ^                                    |                              |
       |                                    |                         (Gate 3: sync)
       |                                    v                              v
       |                         [FALLBACK & REPAIR] <-- (Gate 4 fail)-- [4 & 5. TEST & COMPLIANCE]
       |                                                                   |
       |                                                              (Gate 4 pass)
       |                                                                   v
[7. RELEASE READY] <--(Gate 6)-- [6. OBSERVABILITY / CONTAINERS] <--(Gate 5)--
       ^
       +-- (Dynamic re-plan trigger: return to Stage 1)
```

Stage 3 is ordered, not parallel. 3B needs the text path. 3C needs the session handler. Gate 3 still waits until all three exist.

## 2. Stage specifications and gates

### Stage 1: Requirements (`specs/greenfield/PRD.md`)

* **Agent context:** Product manager agent.
* **Exit Gate 1 (automated):** Every functional requirement maps to a frame in `PRD.md` and `specs/contracts/websocket.md`. Core constraints (Java 21, WebFlux, chained pipeline, `/ws/chat`) are explicit in `PRD.md`. `specs/scenarios/03-ambiguous.md` has a v1 pick for every conflict named there.

### Stage 2: Architecture (`SYSTEM_DESIGN.md` / `TECH_STACK.md`)

* **Agent context:** System architect agent.
* **Dependencies:** Wait until Gate 1 passes.
* **Exit Gate 2 (critical — human-in-the-loop):**
  * Halt Stage 3. Emit a structural delta of classes and the `backend/pom.xml` dependency footprint versus the previous approved baseline.
  * A human writes `GATE2_APPROVAL.txt` in the workspace root with `[APPROVED: HUMAN_ENGINEER_ID]`.
  * On approval, record a **Gate 2 snapshot** (git tag `gate2-approved` or a documented workspace snapshot) as the Safe-Stop rollback point. Then unlock Stage 3.

### Stage 3: Implementation (ordered)

* **Agent context:** Software engineer agent.
  * *Sub-path 3A:* `WebSocketConfig`, `VoiceChatWebSocketHandler` text frames, in-memory chat memory, `AI_TEXT_TOKEN` and `AI_DONE`.
  * *Sub-path 3B:* `SentenceBuffer` and MP3 binary frames via `TextToSpeechModel`.
  * *Sub-path 3C:* binary WAV in, `TranscriptionModel`, `USER_TRANSCRIPT`.
* **Exit Gate 3 (synchronization barrier):** 3A, 3B, and 3C are all present before Stage 4. A handler that only echoes text does not pass Gate 3. The in-memory window named in 3A was the Gate 3 store. Signed playbook 01 replaced it with MySQL 8 session memory. Do not restore `MessageWindowChatMemory` when re-reading this stage.

### Stage 4 and 5: Testing and compliance (`TESTING_PLAN.md`)

* **Agent context:** QA agent and compliance agent.
* **Exit Gate 4 (automated):**
  * Check 4A: `mvn clean test` in `backend/` completes with **100%** test success (zero failures, zero `@Disabled` / `@Ignore`).
  * Check 4B: JaCoCo fails the build unless **line coverage >= 80%**.
  * Check 4C: no API key literal in Java or `application.yml`; tests do not open a socket to the model host; speech and transcription run off the Netty event loop in production code.

### Stage 6: Observability and containers

* **Agent context:** Release / platform agent.
* **Exit Gate 5 (automated):**
  * `SDLC_AUDIT_LOG.json` and `SDLC_METRICS.json` exist and contain Stage 3–5 entries.
  * `backend/Dockerfile` builds with Java 21.
  * Root `docker-compose.yml` passes `OPENAI_API_KEY` from the environment and does not start a database.
  * The process listens on **8080**.

### Stage 7: Release ready

* **Agent context:** Orchestrator and human operator.
* **Exit Gate 6:** `SDLC_METRICS.json` and the Outputs section of `specs/scenarios/01-greenfield.md` match **actual** artifacts and measured coverage. Gate 6 fails if either claims files, Docker, or percentages that are not in the workspace. This tree has no separate engineering-summary file.

## 3. Resilience and Safe-Stop

### Bounded retries

* **Scope:** compilation or test failures in Stage 4.
* **Maximum loop count:** **3 retries**.
* **Self-correction:** on failure, use the Maven log to patch the failing class, append `SDLC_AUDIT_LOG.json`, increment `retry_rollback_frequency`, and record MTTR when the suite passes.

### Safe-Stop

* **Trigger:** three retries exhausted without a green `mvn clean test`.
* **Rollback:**
  1. Halt code writes.
  2. Reset the workspace to the **Gate 2 snapshot**. Do not reset `specs/greenfield/` unless those specs changed mid-run.
  3. Enter **Safe-Stop:** freeze further implementation, append a high-severity audit entry, and emit the error trace. Do not start Stage 6.

## 4. Dynamic re-plan

* **Trigger:** an upstream spec changes during a run (for example `PRD.md` adds native audio or a new frame type). That is a re-plan, not a silent patch.
* **Behavior:** invalidate downstream hashes recorded in `SDLC_AUDIT_LOG.json`, halt generation, keep the historical log, and restart at **Stage 1**.

## 5. Controlled autonomy

### 5.1 High-impact (human signature required)

* Frame types or error codes in `specs/contracts/websocket.md`.
* Dependencies in `backend/pom.xml` outside `TECH_STACK.md`.
* Starting `specs/brownfield/` before Gate 4.
* Lowering coverage below 80% or deleting a mandatory case in `TESTING_PLAN.md`.

### 5.2 Low-impact (log and continue)

* Refactoring method bodies to fix compile or test failures without changing frames.
* Adding tests **above** the mandatory matrix.
* Log lines that do not include secrets and do not change the contract.

## 6. After Gate 4

Brownfield changes are separate playbooks, in order:

1. `specs/brownfield/01-chat-memory-store.md`
2. `specs/brownfield/02-tool-calling.md`
3. `specs/brownfield/03-native-audio.md`

Each playbook is high-impact and needs a new human signature. Do not start them during Stage 3. The React client is specified in `specs/frontend/` and starts only after Gate 4. It is not one of these three playbooks.
