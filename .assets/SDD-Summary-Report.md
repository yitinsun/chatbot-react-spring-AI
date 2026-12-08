# SDD summary — chatbot-react-spring-AI

Written 2026-12-08 from the specs and the build that followed them.

This report does not generate code.

## Contents

1. [What Spec-Driven Development meant on this project](#1-what-spec-driven-development-meant-on-this-project)
2. [Every markdown file — key points](#2-every-markdown-file--key-points)
3. [Important considerations](#3-important-considerations)
4. [Naming conventions](#4-naming-conventions-here-and-how-other-projects-name-the-same-ideas)
5. [Common issues and what to do](#5-common-issues-and-what-to-do)
6. [Short reading order](#6-short-reading-order)

## 1. What Spec-Driven Development meant on this project

Spec-Driven Development (SDD) here means `.assets/SDD-Structure.txt` plus
the markdown under `specs/` are the source of behavior. Code is a later
reading of those files. An agent does not invent a frame type, a model
provider, a Maven dependency, or a coverage number that the specs do not
already name.

The experience of this repo split SDD into four kinds of document:

| Kind | Where | Role |
| --- | --- | --- |
| Generator specs | `specs/greenfield/` and `specs/frontend/` | These files are allowed to cause code, at their gates. |
| Change playbooks | `specs/brownfield/` | One signed change after Gate 4. They override the greenfield stack only for the artifacts they name. |
| Evaluation indexes | `specs/scenarios/` | They record what should be true. They do not create tasks or code. |
| Agent controls | `AGENTS.md`, `INSTRUCTIONS.md`, `ORCHESTRATION_MANIFEST.md`, `.cursor/rules/*.mdc`, `.cursor/skills/chatbot-sdlc/SKILL.md` | These tell the agent when to stop. They are not the product. |

Design notes `.assets/chatbot-01.md` and `.assets/chatbot-02.md` supplied
the domain. Where they disagreed, `specs/scenarios/03-ambiguous.md` is the
v1 pick.

### What worked

- Gate 2 was a file. `backend/pom.xml` and `backend/src/**` stayed locked
  until `GATE2_APPROVAL.txt` contained `[APPROVED: yitin]`.
- Product, design, stack, tests, the wire contract, and the closed
  choices were separate files. Frame types exist in both `PRD.md` and
  `specs/contracts/websocket.md`, and they match.
- The first build stayed the chained pipeline: one WebFlux handler,
  `SentenceBuffer`, doubles instead of OpenAI, and a React page that
  speaks only those frames.
- After Gate 4, three signed playbooks ran in order. MySQL 8 session
  memory replaced the Redis chat-memory starter. `remember_fact` and
  `list_facts` landed on `chat_fact`. Native audio was refused in writing.
- Lineage was append-only JSON. Coverage was copied after `mvn clean test`.
  The greenfield run on 2026-12-08T04:18:53Z was 15 tests, 0 failures,
  line ratio 0.8962264150943396 (190 covered, 22 missed). The playbook
  run on 2026-12-08T16:02:50Z was 19 tests, 0 failures, 0 errors, line
  ratio 0.8906882591093117 (220 covered, 27 missed). The client plan has
  no coverage percentage, so none was invented. `stage7_epoch_ms` stayed
  null because the container was not started.

### Tendency

SDD in this form tends toward small, named artifacts and hard stops.

- One behavior, one file role. A design note that mentions STOMP, Redis,
  an orders tool, or native audio stays context until a signed playbook
  names the replacement.
- High-impact moves (a new frame type, a `pom` dependency outside
  `TECH_STACK.md`, lowering the 80% bar) wait for a human signature.
- Ambiguity is a written pick: the chained pipeline, raw `/ws/chat`, WAV
  in and MP3 out, one final transcript. It is not implemented as a second
  transport.
- The agent is governed by files it must re-read (`AGENTS.md`, rules),
  not by chat memory.
- The risk that grows with SDD is drift. On 2026-12-08 the greenfield
  PRD, system design, tech stack, glossary, backend rule, and `AGENTS.md`
  were aligned with signed playbooks 01 and 02: MySQL 8 session memory
  and the two fact tools. Frame types did not change. Gate 3 history in
  the manifest and scenario 01 still names the in-memory window as the
  store that existed at that gate. Do not restore it.

### Technology the specs actually bound

**Backend.** Java 21, Spring Boot parent 4.2.0, Spring AI BOM 2.1.0,
Maven 3.9+, artifact `chatbot-service` 0.1.0, package
`com.yitinsun.chatbot`. WebFlux, not servlet MVC. JaCoCo 0.8.12 line
coverage at least 0.80. Greenfield allow-list: `spring-boot-starter-webflux`,
`spring-ai-starter-model-openai`, and `spring-boot-starter-test`. No
Spring Security, springdoc, actuator, STOMP, or JPA. Playbook 01 adds
`spring-ai-starter-model-session-jdbc` and `mysql-connector-j`, and
removes the Redis chat-memory starter. Playbook 02 adds no further
dependency. Tests use H2 in MySQL mode and must not start MySQL or call
OpenAI.

**Models.** Chat `gpt-4o-mini`, transcription `whisper-1`, speech
`gpt-4o-mini-tts` with voice `alloy` and MP3. `OPENAI_API_KEY` has no
default. The test profile uses a stand-in key and sets the chat, speech,
and transcription model flags to `none`.

**Data.** Database `chatbot_dev` on MySQL 8. Session tables
`AI_SESSION`, `AI_SESSION_INDEX`, and `AI_SESSION_EVENT` come from Spring
AI's script. `chat_fact` is the only hand-written table. Redis is gone.

**Contract.** `specs/contracts/websocket.md` matches the PRD. Client
frames are `USER_TEXT`, `INTERRUPT`, and one WAV. Server frames are
`USER_TRANSCRIPT`, `AI_TEXT_TOKEN`, `AI_DONE`, `ERROR`, and one MP3 per
sentence. Error codes are only `TRANSCRIPTION_FAILED`, `TTS_FAILED`, and
`MODEL_FAILED`.

**Frontend.** Node.js 24 (`engines.node` `>=24`). `frontend/package.json`
pins React 19.2.0, TypeScript 5.9.3, Vite 6.4.1, Vitest 3.2.4,
`@ricky0123/vad-react` 0.0.37, and `react-markdown` 10.1.0. Port 5173.
Proxy `/ws` to `http://localhost:8080` with the WebSocket upgrade. The
socket is the browser `WebSocket`. No component kit and no CORS filter.

**Evidence files (not markdown).** `GATE2_APPROVAL.txt`,
`SDLC_AUDIT_LOG.json`, `SDLC_METRICS.json`,
`backend/target/site/jacoco/jacoco.csv`.

## 2. Every markdown file — key points

### Root

#### `README.md`

How to set `OPENAI_API_KEY` without writing the value into YAML, Java,
the audit log, or the README. PowerShell user scope, a session-only
assignment, Compose, and a bash `export`. The backend restart command is
`mvn -B spring-boot:run` from `backend/`.

**Consideration.** A user-level variable is invisible to a process that
is already running. The shell that starts Maven must see the variable.
Do not start that command from the repo root.

#### `AGENTS.md`

The halt document the agent reads first. Lists which spec has which role.
Gate 2 lock. After approval: 3A text, 3B sentence speech, 3C
transcription, then `mvn clean test`. High-impact stop. Out of the
backend: STOMP, SSE, a second provider, native audio, Redis, a tool
other than `remember_fact` and `list_facts`, interim transcripts, Base64,
push-to-talk, Spring Security, actuator, and springdoc. MySQL 8 session
memory is in. The React client starts from `specs/frontend/` and does
not add frame types.

**Consideration.** A third tool, a new frame, or a second vendor is still
a stop. Do not read the Gate 3 history as permission to delete the
session store.

### `.assets/`

#### `chatbot-01.md`

Short design note: one raw socket, WAV in and MP3 out, the chained
pipeline, MySQL session memory, and the two fact tools. It matches the
specs. Older drafts that disagreed are recorded in
`specs/scenarios/03-ambiguous.md`.

**Consideration.** This note is an input. The playbook and the wire
contract win if a sentence here drifts.

#### `chatbot-02.md`

The long sketch of the WebFlux handler, `SentenceBuffer`, and the React
hooks. The running code uses `TextToSpeechModel`. The handler sketch
takes the `ChatClient` bean from `ChatClientConfig` and does not build
`MessageChatMemoryAdvisor`. It still passes `ChatMemory.CONVERSATION_ID`.

**Consideration.** Do not copy a type name out of the sketch when the
spec has already replaced it. Many lines inside the code fences are
longer than 80 columns. That was left as a sketch, not a spec.

#### `SDD-Structure.txt`

The file map. Specs win when a design note disagrees.

**Consideration.** A new generator file belongs in this map and in
`AGENTS.md` together. A brochure does not.

#### `Chatbot-Guidelines.md`

Brochure for the person on the page: why the lab exists, the ten design
principles, the turn diagram, and the page manual. It does not add
frames. Start and stop stay in `README.md`.

**Consideration.** If a frame, a model id, or a status rule changes, edit
the contract or the frontend PRD first, then this brochure. Do not let
the brochure become a second contract.

### `specs/greenfield/`

These files generate the first backend.

#### `PRD.md`

Single-user real-time chat. `/ws/chat` on port 8080. Typed turns, one WAV
per utterance, sentence MP3, barge-in, and the three error codes. Idle
close is 60 seconds. Memory is the newest 20 events in MySQL 8, plus
`remember_fact` and `list_facts`. The React client is declared out of
this PRD.

**Consideration.** Section 1 no longer lists JDBC session memory or those
two tools as out of v1. A third tool, Redis, and native audio stay out.

#### `SYSTEM_DESIGN.md`

Package `com.yitinsun.chatbot`. `WebSocketConfig`,
`VoiceChatWebSocketHandler`, `SentenceBuffer`, and the reply pipeline.
Sentence scan is from the end of the buffer. `concatMap` orders the MP3
frames. Transcription and speech run on `Schedulers.boundedElastic()`.
Section 9 is `SessionAdvisors` and the two fact tools. Section 11 allows
MySQL 8 for the session tables and `chat_fact` only.

**Consideration.** Do not put `MessageWindowChatMemory` back beside the
session advisors. Cancel, epoch, and sentence rules are unchanged.

#### `TECH_STACK.md`

The backend allow-list and the model table. `OPENAI_API_KEY` has no
default. JaCoCo 0.8.12, line ratio at least 0.80. The allow-list
includes the session JDBC starter, `mysql-connector-j`, and H2 for tests.
Section 4 runs `mysql:8.0` and does not run Redis. `DB_PASSWORD` is named
and its lab value is not copied into this summary.

**Consideration.** A dependency that is not on this list is high impact,
unless a signed playbook names it. Playbook 01 names the session JDBC
starter and the MySQL connector. Do not add a second database driver
beside that.

#### `TESTING_PLAN.md`

`mvn clean test` from `backend/`. Zero failures, no `@Disabled` or
`@Ignore`. Sentence buffer cases include the last-delimiter win and do
not require `Mr.` to stay attached. The WebSocket cases cover voice on,
voice off, omitted flag, blank text, interrupt, a voice turn, a blank
transcript, speech failure, bad JSON, and a shared conversation id.
Three failed repairs, then Safe-Stop. The suite must not call OpenAI.

**Consideration.** Playbook tests were added on top of this matrix. Do
not delete a row from this file to make a new store easier to test.

#### `INSTRUCTIONS.md`

Stage order and the audit record. Append one JSON object per mutation.
Hash the upstream markdown. Never store `OPENAI_API_KEY` or a database
password. Coverage fields stay null until JaCoCo has run. Do not generate
`frontend/**` from these backend instructions.

**Consideration.** Do not rewrite `SDLC_AUDIT_LOG.json` with a tool that
reorders history. Append.

#### `ORCHESTRATION_MANIFEST.md`

Stages 1 through 7. Gate 2 is the human line in `GATE2_APPROVAL.txt`.
Gate 3 is 3A, then 3B, then 3C, all present before tests. Gate 4 is the
Maven bar. Stage 7 sets `stage7_epoch_ms` only when that stage finishes.
Section 6 names the three playbooks and says the React client starts
after Gate 4.

**Consideration.** The opening paragraph says frontend work is outside
this graph. Section 6 and `AGENTS.md` still require the client after
Gate 4, on the WebSocket contract. The build followed that later rule.
The optional git tag `gate2-approved` was not created. The approval file
was.

### `specs/domain/`

#### `glossary.md`

Session, turn, voice reply, chained pipeline, native audio, barge-in,
sentence, interim transcript, Listening, Thinking, Speaking, and the
memory window. Design notes are not binding where
`03-ambiguous.md` picks the other option.

**Consideration.** The memory-window row is the MySQL 8 session window.
Do not invent a second word for the WebSocket session id.

### `specs/contracts/`

#### `websocket.md`

The wire contract. Same frame types and codes as the PRD. `voiceReply`
defaults to true. `voiceReply: false` produces zero binary frames.
`USER_TRANSCRIPT` comes before the first assistant token on a voice turn.
Binary frames stay in sentence order. `INTERRUPT` produces no further
tokens or audio from that pipeline. The TTS example message is
`Speech synthesis failed. The text reply continues.`

**Consideration.** Adding a type or a code is a re-plan, not a client
convenience.

### `specs/brownfield/`

#### `01-chat-memory-store.md`

Signed. Replaces the Redis chat-memory starter and
`MessageWindowChatMemory` with `SessionAdvisors` and
`EventFilter.lastN`. MySQL 8. Session tables come from Spring AI.
`ChatMemory.CONVERSATION_ID` still carries the WebSocket session id.
Tests use H2 and must not start MySQL. No tools in this playbook.

**Consideration.** The lab default for `DB_PASSWORD` lives in YAML and
Compose only. Do not copy it into the audit log, metrics, scenario
Outputs, or a brochure.

#### `02-tool-calling.md`

Signed. Runs after playbook 01. Tools are `remember_fact(fact)` and
`list_facts()`. Table `chat_fact`. The conversation id comes from the
tool context. No `TOOL` frame. No new `pom` dependency. No orders table.

**Consideration.** Filler text the model speaks is still
`AI_TEXT_TOKEN`. Do not add a frame to show "calling a tool."

#### `03-native-audio.md`

Signed decision: keep the chain. No Java and no new starter.
`gpt-4o-audio-preview` is not the live chat model. Reopen only when a
human names a Spring AI release whose existing OpenAI starter streams
text tokens and ordered audio from one voice-turn call.

**Consideration.** A demo that sets the chat model to the audio-preview
id fails this playbook even if the socket stays up.

### `specs/scenarios/`

Evaluation indexes. They do not generate code.

#### `01-greenfield.md`

The from-scratch path. Outputs record the Gate 4 run at
2026-12-08T04:18:53Z (15 tests, ratio 0.8962264150943396) and an image
built at 2026-12-08T04:26:27Z. The container was not started. Stage 7
stays open. The later image rebuild is recorded in scenario 02.

**Consideration.** Do not paste the playbook ratio over the Gate 4
ratio. They are two measurements.

#### `02-brownfield.md`

Three rows: MySQL 8 session memory, the two fact tools, and the decision
to keep the chained voice path. Outputs record the 19-test run at
2026-12-08T16:02:50Z, ratio 0.8906882591093117 (220 covered, 27 missed),
and the image rebuild at 2026-12-08T16:07:30Z. The container was not
started. The client line still records `npm test` at
2026-12-08T06:48:28Z with 9 tests. A later `npm test` on 2026-12-08
passed 10 tests, 0 failures, after the closed-socket case. That later
count is not yet in this Outputs section. There is still no client
coverage percentage.

**Consideration.** Update Outputs only after a command was actually run.
Do not invent the 10-test count into a coverage ratio.

#### `03-ambiguous.md`

Written picks: chained pipeline, raw `/ws/chat`, Spring AI 2.1 types,
WAV in and MP3 out, one final transcript, no `ConversationTurn` frame,
the three error codes, a 60-second idle close, and the simple sentence
scan. The Gate 3 pick had no tools and an in-memory window. The current
pick is MySQL session memory and the two named tools.

**Consideration.** An option table without a v1 pick will be implemented
as whichever option the agent prefers. This file has a pick.

### `specs/frontend/`

#### `specs/frontend/PRD.md`

One route, `/`. Type, speak, barge-in, and a Voice reply toggle that
defaults on. One `WebSocket` per page load, `binaryType` `arraybuffer`,
closed on unmount. Capture is `@ricky0123/vad-react`. Playback is
`useAudioQueue`. No account, no tool button, and no model picker.

**Consideration.** The client must not add a frame. A local sentence for
a closed socket is not a new frame type. The PRD still does not require
a reconnect.

#### `DESIGN.md`

One column: status, transcript, composer. User text is plain. Assistant
text is Markdown. `ERROR.message` sits under the turn. Thinking means a
`USER_TEXT` or WAV was sent. No brand, no component library, and no
push-to-talk button.

**Consideration.** A marketing page or a component kit breaks this file
even if the socket still works.

#### `specs/frontend/TECH_STACK.md`

Node.js 24, React 19, TypeScript 5, Vite 6, Vitest, and the allow-list.
Dev server port 5173. Proxy `/ws` to `http://localhost:8080`. No frontend
coverage percentage.

**Consideration.** Do not add socket.io, a CSS framework, or an auth
library. Exact pins live in `frontend/package.json`.

#### `specs/frontend/TESTING_PLAN.md`

`npm test` from `frontend/`. Doubles for `AudioContext`, `WebSocket`, and
`useMicVAD`. No microphone and no network. The listed cases cover both
audio-queue rows and the bot rows through voice reply on and off.

**Consideration.** Do not invent a frontend coverage gate to mirror
JaCoCo. The closed-socket test is extra. It does not replace a listed
row.

### `.cursor/rules/`

Markdown with YAML frontmatter. The extension is `.mdc`.

#### `00-lifecycle.mdc`

`alwaysApply`. Short form of `AGENTS.md`: Gate 2, stage order, three
retries, no invented coverage, no secrets in lineage. The client does
not change the WebSocket contract.

**Consideration.** This file is in force on every chat. A playbook
cannot quietly add a frame type.

#### `10-backend-java.mdc`

Applies to `backend/**`. Restates Boot 4.2.x, the session JDBC starter,
`SessionAdvisors`, and the two fact tools. It forbids restoring
`MessageWindowChatMemory`.

**Consideration.** A frontend edit does not load this contract.
`AGENTS.md` still blocks a new frame at the repo root.

#### `20-frontend-react.mdc`

Applies to frontend TypeScript. The client uses one browser `WebSocket`
and does not add frame types. Capture and playback rules match the
frontend PRD.

**Consideration.** The rule is a pointer. Versions and layout live in
the frontend specs.

### Skill

#### `.cursor/skills/chatbot-sdlc/SKILL.md`

Opt-in checklist (`disable-model-invocation`). When attached, the agent
re-reads `AGENTS.md`, the file map, and the greenfield instructions, then
obeys Gate 2. It does not create `frontend/src/**`.

**Consideration.** The skill is not a second product spec. If it and
`PRD.md` diverge, `PRD.md` wins and the skill should be corrected.

## 3. Important considerations

1. Separate files that generate code from files that only judge it.
2. Put the human gate in a file the agent can read, with the line
   `[APPROVED: …]`, before functional Java.
3. One public contract. The page does not invent a frame, and a playbook
   does not add one to show tool progress.
4. Name dependencies. An unlisted library is a stop, unless the signed
   playbook already names it.
5. Record ambiguous phrases as a pick. Do not emit a Redis client "for
   later."
6. Keep native audio closed until a human names a streaming release.
   Playbook 03 is a decision, not a backlog item to implement anyway.
7. Copy measurements. Do not estimate coverage or claim the container
   was started.
8. Keep secrets in the property placeholder. Lineage names
   `OPENAI_API_KEY` and `DB_PASSWORD`. It does not copy their values.
9. Keep agent instructions shorter than the product spec, and point at it.
10. When `PRD.md` or `SYSTEM_DESIGN.md` changes mid-run, go back to
    Stage 1.
11. Do not start a second MySQL. Host port 3306 is already taken on this
    machine. Database name is `chatbot_dev`.
12. Start the backend from `backend/`, in a shell that already has
    `OPENAI_API_KEY`. Refresh the page after that process restarts. The
    page keeps one socket per load.

## 4. Naming conventions here, and how other projects name the same ideas

This repo uses role names in `ALL_CAPS` for the first build, and numbered
kebab-case when order matters.

| File | What it holds |
| --- | --- |
| `PRD.md` | What the user and the socket do |
| `SYSTEM_DESIGN.md` | Handler, sentence buffer, and the pipeline |
| `TECH_STACK.md` | Versions and the dependency allow-list |
| `TESTING_PLAN.md` | Cases and the command |
| `INSTRUCTIONS.md` | How the agent logs and what it must not do |
| `ORCHESTRATION_MANIFEST.md` | Stages and gates |
| `DESIGN.md` | Visual spec for the one page |
| `glossary.md` | Shared language |
| `websocket.md` | Frame types and error codes |
| `01-chat-memory-store.md` | The signed MySQL session store |
| `02-tool-calling.md` | The two named tools |
| `03-native-audio.md` | The decision to keep the chain |
| `01-greenfield.md` | The scenario, not a task list |
| `03-ambiguous.md` | Options, the v1 pick, and the halt |
| `00-lifecycle.mdc` | The agent rule that loads on every chat |
| `AGENTS.md` | Entry point at the repo root |
| `SKILL.md` | Entry point inside one skill folder |
| `SDD-Structure.txt` | The control tree. It wins until a human edits it |

Variations used by other documentation practices. These are naming habits,
not a requirement to rename this repo.

### GitHub Spec Kit

`specs/<feature>/spec.md`, `plan.md`, `tasks.md`, sometimes
`constitution.md`. This repo splits that trio into `PRD`,
`SYSTEM_DESIGN`, `TECH_STACK`, and the manifest. It does not keep a
`tasks.md`. A playbook is the closest thing to a task, and it still
needs a signature before code.

### AWS Kiro-style specs

`.kiro/specs/<feature>/requirements.md`, `design.md`, `tasks.md`.
`requirements.md` corresponds to `PRD.md`. `design.md` folds together
what this repo keeps apart as `SYSTEM_DESIGN.md` and `TECH_STACK.md`.

### BMAD and similar agile agent kits

`prd.md`, `architecture.md`, and one file per user story. Names are
lowercase. This repo uses a numbered playbook per change instead of a
story file.

### arc42

Numbered sections in one book, from goals through glossary. This repo
numbers the playbooks and the scenarios. Quality goals live in the PRD
and the manifest.

### Architecture Decision Records

`docs/adr/0001-short-title.md`. Each file is one decision. This repo's
`03-ambiguous.md` and playbook 03 are the decision logs.
`GATE2_APPROVAL.txt` is a signature, not an ADR.

### Diátaxis

Tutorials, how-to, reference, explanation. `README.md` is the how-to for
the key and Compose. `TECH_STACK.md` and `websocket.md` are reference.
`SYSTEM_DESIGN.md` is explanation plus reference. `Chatbot-Guidelines.md`
is the operator explanation. There is no tutorial folder.

### C4

Context, container, component, code. The container picture is
`SYSTEM_DESIGN.md` plus the ports in `TECH_STACK.md`: the page on 5173,
the service on 8080, and MySQL on 3306. A larger estate would split those
levels into their own files.

### Contract-first WebSocket

The frame list is the spec and a long design note is optional. This repo
is dual: `PRD.md` and `websocket.md` must match. Idempotency of barge-in,
the sentence scan, and the idle close do not fit a JSON schema cleanly,
which is why `SYSTEM_DESIGN.md` exists.

### Agent entrypoints

`AGENTS.md` at the root and `SKILL.md` in `.cursor/skills/chatbot-sdlc/`.
Cursor rules use `.mdc` and YAML frontmatter (`description`, `globs`,
`alwaysApply`). `.md` is for humans and generators. `.mdc` is for the
editor to load on a glob.

### What to keep stable in this repo

Do not rename `PRD.md` or `websocket.md` without a re-plan. The gates cite
these paths. A new playbook should be the next number and a kebab-case
verb phrase, and it needs a human signature before code. A new decision
that is not a task belongs in `specs/scenarios/`, not in a new `tasks.md`.

## 5. Common issues and what to do

| Issue | What to do |
| --- | --- |
| The agent starts writing Java before anyone has approved the design. | Refuse until `GATE2_APPROVAL.txt` has a line `[APPROVED: …]`. Specs, rules, and Docker files may exist before that line. |
| A new library is small and not on the allow-list. | Stop, unless a signed playbook already names that artifact. Do not add the dependency first. |
| Someone asks for Redis, ElevenLabs, Gemini, or native audio. | Record the refusal. The v1 pick is MySQL session memory, the OpenAI starter, and the chained pipeline. |
| Someone asks for an orders tool or a `TOOL` frame. | Refuse. The only tools are `remember_fact` and `list_facts`. Tool text stays on `AI_TEXT_TOKEN`. |
| Scenario Outputs or the README quote a coverage ratio that JaCoCo did not produce. | Copy `LINE_COVERED` and `LINE_MISSED` from `backend/target/site/jacoco/jacoco.csv` after `mvn clean test`. The 2026-12-08T16:02:50Z sum is 220 and 27. If the csv is missing, run the tests. Do not invent the ratio. |
| The audit log contains an API key or a database password. | Redact the value. Name `OPENAI_API_KEY` or `DB_PASSWORD` only. Append a note that does not repeat the value. |
| Rewriting `SDLC_AUDIT_LOG.json` reorders keys. | Append with a precise edit before the closing bracket. |
| `mvn clean test` fails. | Fix the code. Do not add `@Disabled` or `@Ignore`. Stop after three failed repairs. Do not lower the 0.80 bar. |
| `mvn -B spring-boot:run` says no plugin has the prefix `spring-boot`. | Run it from `backend/`. The repo root has no Spring Boot plugin. |
| The backend starts and every turn returns `The chat model failed.` | The process did not receive a usable `OPENAI_API_KEY`, or the account cannot complete the call. Set the variable in that shell, restart from `backend/`, and do not print the key. A 429 in the log means the account has no credits. |
| The page stays on Thinking and shows your lines with no error. | That tab's socket is closed. The page does not reconnect. Refresh after port 8080 is listening. |
| Compose tries to publish port 3306 and the bind fails. | Use the host MySQL that already listens there. Database `chatbot_dev`. Do not start a second server. |
| A later edit puts the window back in process memory. | The current store is playbook 01. Gate 3 history may still name the old window. Do not restore `MessageWindowChatMemory`. |
| The frontend adds a frame type during a Java stage. | Stop. Frames come from `websocket.md`. Do not generate `frontend/src/**` during the Java stages. |
| The container is described as running. | The image was rebuilt at 2026-12-08T16:07:30Z. The container was not started. `stage7_epoch_ms` stays null until Stage 7 is actually run and recorded. |
| Two specs disagree on a frame or an error code. | Re-plan to Stage 1 if `PRD.md` or `SYSTEM_DESIGN.md` changed. Otherwise treat `websocket.md` and the PRD as the contract and fix the drift before more code. |

## 6. Short reading order

| If you want | Read |
| --- | --- |
| A first look | `AGENTS.md`, then `README.md`, then this file |
| How to set the key and start Compose | `README.md` |
| How to use the page | `.assets/Chatbot-Guidelines.md` |
| Why the socket is shaped this way | `specs/greenfield/PRD.md` and `specs/contracts/websocket.md` |
| Why the pipeline is shaped this way | `specs/greenfield/SYSTEM_DESIGN.md` |
| What may be installed | `specs/greenfield/TECH_STACK.md` and `specs/frontend/TECH_STACK.md` |
| What "done" means | The two `TESTING_PLAN.md` files and `ORCHESTRATION_MANIFEST.md` |
| What was refused | `specs/scenarios/03-ambiguous.md` and `specs/brownfield/03-native-audio.md` |
| What changed after Gate 4 | `specs/brownfield/01-chat-memory-store.md` and `02-tool-calling.md` |
| What the agent must log | `specs/greenfield/INSTRUCTIONS.md` |
