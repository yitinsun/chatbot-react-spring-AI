# Agent governance (chatbot-react-spring-AI)

This repo is a gated SDLC. Specs in `specs/greenfield/` are binding for the backend. Do not invent frames, model providers, dependencies, or coverage numbers.

File map: `.assets/SDD-Structure.txt`. Design notes `.assets/chatbot-01.md` and `.assets/chatbot-02.md` are inputs. Where they disagree, `specs/scenarios/03-ambiguous.md` is the v1 pick. Do not implement the discarded option.

Cursor skill loader: `.cursor/skills/chatbot-sdlc/SKILL.md` (opt-in). Scenario files under `specs/scenarios/` are evaluation indexes. They do not generate code.

## Before any work

1. Read `.assets/SDD-Structure.txt`, `specs/greenfield/INSTRUCTIONS.md`, and `specs/greenfield/ORCHESTRATION_MANIFEST.md`.
2. Use the other specs only for their role:
   - Product: `specs/greenfield/PRD.md`
   - Design: `specs/greenfield/SYSTEM_DESIGN.md`
   - Stack: `specs/greenfield/TECH_STACK.md`
   - Tests: `specs/greenfield/TESTING_PLAN.md`
   - Language: `specs/domain/glossary.md`
   - Wire contract: `specs/contracts/websocket.md` (same frame types as `PRD.md`)
   - Decisions already made: `specs/scenarios/03-ambiguous.md`
   - React client: `specs/frontend/PRD.md`, `DESIGN.md`, `TECH_STACK.md`, `TESTING_PLAN.md`
3. Brownfield playbooks in `specs/brownfield/` apply only after Gate 4 is green. One playbook per change.

## Gate 2 lock (Stage 3)

Do not create or edit `backend/pom.xml`, `backend/src/**`, or other functional Java until the workspace root contains `GATE2_APPROVAL.txt` with a line `[APPROVED: HUMAN_ENGINEER_ID]`.

Allowed before approval: `specs/**`, `AGENTS.md`, `.cursor/rules/**`, `.cursor/skills/**`, `.assets/**`, `Dockerfile`, `docker-compose.yml`, `SDLC_AUDIT_LOG.json`, `SDLC_METRICS.json`.

If the approval file is missing, refuse to implement and tell the operator to write it (and optionally `git tag gate2-approved`).

## After approval

- Stage 3, in order, all three before tests:
  - **3A** WebSocket text path (`WebSocketConfig`, `VoiceChatWebSocketHandler` text frames, `ChatClient` stream)
  - **3B** `SentenceBuffer` and TTS binary frames
  - **3C** binary voice turn via `TranscriptionModel`
- Stage 4–5: `TESTING_PLAN.md`. From `backend/`, `mvn clean test`, JaCoCo line coverage ≥ 80%, no `@Disabled` / `@Ignore`. Tests use doubles. They must not call OpenAI. Max **3** repair retries, then Safe-Stop.
- Stage 6–7: container, then measured entries in `SDLC_METRICS.json` and the Outputs section of `specs/scenarios/01-greenfield.md`.
- Log every mutation in `SDLC_AUDIT_LOG.json` (`INSTRUCTIONS.md`). Never write an API key or other secret into that log, `SDLC_METRICS.json`, or scenario Outputs. Name `OPENAI_API_KEY`; do not copy its value.

## High impact — stop and ask

Frame-type changes, `backend/pom.xml` dependencies not listed in `TECH_STACK.md`, swapping the chained pipeline for native audio, adding a `@Tool` method other than `remember_fact` and `list_facts`, or lowering the 80% / mandatory test bar.

## Out of the backend v1

STOMP, SSE, a second provider (ElevenLabs, Gemini), native audio-to-audio, Redis, a tool other than `remember_fact` and `list_facts`, interim transcripts, Base64 audio frames, push-to-talk, Spring Security, actuator, springdoc. MySQL 8 session memory from playbook 01 is in.

## Frontend

Specs in `specs/frontend/` and `.cursor/rules/20-frontend-react.mdc` are binding when building the React client. Node.js 24 is not a backend dependency. Do not generate `frontend/src/**` or `frontend/package.json` during the Java stages. The client speaks only the frames in `specs/contracts/websocket.md`. It does not add frame types.
