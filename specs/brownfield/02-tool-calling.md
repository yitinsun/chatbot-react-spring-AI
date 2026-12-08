# 02 — Tool calling

Brownfield playbook. Run only after the MySQL session revision in `01-chat-memory-store.md`. `[APPROVED: yitin]` names the tools below. There is no orders table. "Check order status" in older design notes is withdrawn.

The 20-event window forgets older turns. These tools are the durable facts the user explicitly asks the bot to remember. The model must not choose the conversation id.

## 1. Tools

Both methods live on one Spring bean and use `org.springframework.ai.tool.annotation.Tool`. Register them on the same `ChatClient` that already has the session advisors. The conversation id comes from the current WebSocket session, not from a tool argument.

| Tool | Arguments | Effect |
| --- | --- | --- |
| `remember_fact` | `fact` (String, required, trimmed, 1–512 characters) | Insert one row for this conversation id |
| `list_facts` | none | Return this conversation's facts, oldest first, at most 20 |

A blank `fact` stores nothing and returns a short refusal string to the model. SQL uses bind parameters. Do not concatenate the fact into SQL.

Table `chat_fact`, applied from `backend/src/main/resources/db/schema.sql` on the same MySQL 8 datasource as playbook 01:

```sql
CREATE TABLE IF NOT EXISTS chat_fact (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id VARCHAR(64) NOT NULL,
  fact VARCHAR(512) NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_chat_fact_conversation (conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

No new `pom` dependency beyond playbook 01. Use `JdbcClient` or `JdbcTemplate` from the JDBC starter that the session starter already brings.

## 2. Wire rule

Tool progress is ordinary `AI_TEXT_TOKEN` text. The spoken filler is those same tokens, then the normal sentence buffer. Do not add a `TOOL` frame. `specs/contracts/websocket.md` stays as written.

## 3. Tests

`VoiceChatWebSocketHandlerIT` runs a tool double with voice reply off: the reply still ends with `AI_DONE`, and the double records the conversation id. A repository test on H2 inserts with `remember_fact` and reads the same rows back with `list_facts`. Another conversation id sees none of those rows. No live OpenAI and no live MySQL. `mvn clean test` from `backend/` stays the gate.
