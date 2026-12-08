# 01 — Durable chat memory

Brownfield playbook. Gate 4 is already green. `[APPROVED: yitin]` names the next store: **MySQL 8** session memory. The Redis chat-memory starter now in the tree is the deprecated Spring AI 2.1 `ChatMemory` path. Spring AI 2.1.0 ships `MysqlJdbcSessionRepositoryDialect` and does not ship a Redis session store.

**Behavior that must survive:** the conversation id is the WebSocket session id. Text and voice turns share it. The model sees the newest **20** events, snapped to a turn boundary (`CHAT_MEMORY_MAX`, default 20). Frame types in `specs/contracts/websocket.md` do not change.

## 1. Required change

Replace `spring-ai-starter-model-chat-memory-repository-redis` and `MessageWindowChatMemory`. Do not keep both stores.

* Add `spring-ai-starter-model-session-jdbc` and `com.mysql:mysql-connector-j` (version from the Boot BOM). Add `spring-ai-session-advisor` only if `SessionAdvisors` is not already on that starter.
* Build `ChatClient` with `SessionAdvisors.builder(sessionService).memory(m -> m.eventFilter(EventFilter.lastN(max))).build()`.
* Keep passing the WebSocket session id on `ChatMemory.CONVERSATION_ID`. That key still reaches the session advisors. Create the session with find-or-create before the first turn.
* Datasource, lab defaults only, same shape as the url-shortener app:

```yaml
spring:
  datasource:
    url: jdbc:mysql://${DB_HOST:localhost}:3306/${DB_NAME:chatbot_dev}?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true&characterEncoding=UTF-8&connectionCollation=utf8mb4_unicode_ci
    username: ${DB_USER:root}
    password: ${DB_PASSWORD:Tiger}
    driver-class-name: com.mysql.cj.jdbc.Driver
  ai:
    session:
      repository:
        jdbc:
          initialize-schema: always
```

Java reads `${DB_PASSWORD}` and never a literal. Do not write the lab default into `SDLC_AUDIT_LOG.json` or `SDLC_METRICS.json`.

* Root `docker-compose.yml` runs `mysql:8.0` and drops the Redis service. Pass `DB_HOST`, `DB_NAME`, `DB_USER`, and `DB_PASSWORD`. Compose may set the lab password in `environment:`. No Redis password remains.
* Tests use H2 in MySQL mode (`jdbc:h2:mem:chatbot;MODE=MySQL;DB_CLOSE_DELAY=-1`). They must not start MySQL or Redis. `mvn clean test` from `backend/` stays the gate.

Session tables (`AI_SESSION`, `AI_SESSION_INDEX`, `AI_SESSION_EVENT`) come from Spring AI's MySQL script. Do not hand-write a second copy of that DDL.

## 2. Not in this playbook

`@Tool` methods, native audio, a new frame type, or a REST history API.

## 3. Tests

`VoiceChatWebSocketHandlerIT` still shows two turns on one socket share a conversation id. A session test on H2 reads back both turns for that id and drops events past the window of 20. No `@Disabled`. No call to OpenAI.
