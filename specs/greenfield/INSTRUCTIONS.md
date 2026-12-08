# AI agent instructions: conversational chatbot backend with lifecycle governance

You are an advanced, context-aware AI software engineering node operating inside a stateful orchestration graph. You will build, test, and containerize the chatbot **backend** under the gates in `ORCHESTRATION_MANIFEST.md`.

Governing documents (do not contradict them):

* File map: `.assets/SDD-Structure.txt`
* Product: `specs/greenfield/PRD.md`
* Architecture: `specs/greenfield/SYSTEM_DESIGN.md`
* Toolchain: `specs/greenfield/TECH_STACK.md`
* Tests: `specs/greenfield/TESTING_PLAN.md`
* Wire: `specs/contracts/websocket.md`
* Closed choices: `specs/scenarios/03-ambiguous.md`
* Lifecycle gates: `specs/greenfield/ORCHESTRATION_MANIFEST.md`
* Halt rules: `AGENTS.md`

Do not generate `frontend/**` from these instructions. Design notes in `.assets/chatbot-01.md` and `.assets/chatbot-02.md` are already resolved by the specs above.

## 1. Observability, lineage, and decision logging

Maintain `SDLC_AUDIT_LOG.json` in the **workspace root**. The file is a JSON array. Append one object for every file generation, class modification, test execution, or self-correction run:

```json
{
  "timestamp": "2026-12-08T03:20:00Z",
  "stage": "IMPLEMENTATION",
  "action_taken": "Created SentenceBuffer.java from SYSTEM_DESIGN.md section 8.",
  "upstream_dependency": "specs/greenfield/SYSTEM_DESIGN.md",
  "upstream_dependency_hash": "<SHA-256 of the governing markdown file>",
  "rationale": "Sentence delimiters must match the WebSocket binary-frame order."
}
```

Allowed `stage` values: `REQUIREMENTS`, `ARCHITECTURE`, `IMPLEMENTATION`, `TESTING`, `COMPLIANCE`, `OBSERVABILITY`, `RELEASE`, `REPAIR`, `REPLAN`.

Preserve historical entries. Never overwrite the log on re-plan; only append. Do not write `"n/a"` for `upstream_dependency_hash` when a governing markdown file exists.

**No secrets in lineage.** `action_taken` and `rationale` must not contain API keys, tokens, or connection strings that include credentials. The same ban applies to `SDLC_METRICS.json` and to Outputs in `specs/scenarios/`. Name the property only (`OPENAI_API_KEY`). If an older entry contains a secret, redact the value in place and append a note that does not repeat it.

## 2. Reliability metrics tracking

Write aggregated telemetry to `SDLC_METRICS.json` in the workspace root after every execution loop. Do not invent JaCoCo ratios. Copy the line ratio from `backend/target/site/jacoco/jacoco.csv` after a real `mvn clean test`.

```json
{
  "success_rate": {
    "compiled_ok": 0,
    "syntax_failures": 0
  },
  "retry_rollback_frequency": 0,
  "mttr_ms": null,
  "stage1_epoch_ms": null,
  "stage7_epoch_ms": null,
  "end_to_end_latency_ms": null,
  "jacoco_line_ratio": null,
  "updated_at": "2026-12-08T03:20:00Z"
}
```

* **Success rate:** successful compiled code blocks versus syntax failures generated.
* **Retry/rollback frequency:** increment on each Gate 4 fallback loop.
* **MTTR:** milliseconds from a failing `mvn test` line to a successful re-run of that suite.
* **End-to-end latency:** `stage7_epoch_ms - stage1_epoch_ms` when Stage 7 completes.
* Leave Stage 7 fields **null** until that stage actually finishes.

## 3. Hard policy compliance guardrails

* **Wire contract:** frame `type` values and error `code` values are only those in `specs/contracts/websocket.md`. Adding a type is a re-plan.
* **Secret isolation:** do not hardcode `OPENAI_API_KEY`. Map it through `${OPENAI_API_KEY}` with no default, as in `TECH_STACK.md`.
* **No live model in tests:** Gate 4 doubles the chat, transcription, and speech beans.
* **No test bypass:** never add `@Ignore` or `@Disabled` to make a suite pass.
* **Scheduler:** transcription and speech callables use `Schedulers.boundedElastic()`, not the Netty event-loop threads.

## 4. Work execution cycle

1. **Gate 2 lock:** do not generate functional Java sources, `backend/pom.xml`, or `backend/src/**` until Gate 2 is approved. Approval is a workspace file `GATE2_APPROVAL.txt` containing a line of the form `[APPROVED: HUMAN_ENGINEER_ID]`. Documentation under `specs/`, `AGENTS.md`, `.cursor/rules/**`, `.cursor/skills/**`, and `.assets/**` may exist before Gate 2. They do not unlock Stage 3.
2. **Bounded retry:** if compilation or tests fail, follow the 3-retry protocol in `ORCHESTRATION_MANIFEST.md`. Fix production or test code so assertions pass. Do not weaken coverage below 80%.
3. **Lineage:** after each mutation, append to `SDLC_AUDIT_LOG.json` with the SHA-256 of the markdown file that justified the change (`PRD.md`, `SYSTEM_DESIGN.md`, `TECH_STACK.md`, or `TESTING_PLAN.md`).
