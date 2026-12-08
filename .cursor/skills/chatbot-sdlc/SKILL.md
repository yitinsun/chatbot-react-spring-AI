---
name: chatbot-sdlc
description: >-
  Runs the gated spec-first Spring Boot and Spring AI SDLC for this repo
  (PRD, WebSocket contract, Gate 2 HITL, JaCoCo, audit log). Use when
  implementing the chatbot backend from specs/greenfield, or when the user
  mentions AGENTS.md, Gate 2, SDD-Structure.txt, or the backend SDLC.
disable-model-invocation: true
---

# Chatbot backend SDLC

Cursor loads this file when the skill is attached. Product behavior lives in `specs/greenfield/`. The file map is `.assets/SDD-Structure.txt`. Do not invent frames, providers, `pom` dependencies, or coverage.

## Instructions

1. Read `AGENTS.md` and `.assets/SDD-Structure.txt`.
2. Read `specs/greenfield/INSTRUCTIONS.md` and `specs/greenfield/ORCHESTRATION_MANIFEST.md`.
3. Read `PRD.md`, `SYSTEM_DESIGN.md`, `TECH_STACK.md`, and `TESTING_PLAN.md` in `specs/greenfield/` for their roles only.
4. Keep `specs/contracts/websocket.md` aligned with `PRD.md`. Closed choices stay as written in `specs/scenarios/03-ambiguous.md`.
5. Honor Gate 2: no `backend/pom.xml` or `backend/src/**` until `GATE2_APPROVAL.txt` contains `[APPROVED: …]`.
6. After approval, run 3A text path, then 3B `SentenceBuffer` plus TTS, then 3C transcription, then `mvn clean test` from `backend/`.
7. Brownfield playbooks in `specs/brownfield/` start only after Gate 4. `specs/scenarios/` records evaluation; it does not generate code.
8. Do not create `frontend/src/**` in this skill. The React specs live in `specs/frontend/` and are a separate pass.
