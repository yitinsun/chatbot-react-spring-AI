# Technology stack profile: Spring Boot chatbot (Java 21, WebFlux, Spring AI)

This document is the **only** allowed backend toolchain for v1. Packages not listed here are high-impact (see `ORCHESTRATION_MANIFEST.md` §5.1). The file map is `.assets/SDD-Structure.txt`.

**Explicitly out of v1 (do not add):** Redis, JPA, Spring Security, springdoc, actuator, STOMP, `spring-boot-starter-web`, ElevenLabs, Gemini, a native audio model starter. JDBC is allowed only through the session starter and the MySQL connector named below.

**Frontend:** Node.js 24 and React are specified in `specs/frontend/TECH_STACK.md`. They are not dependencies of `backend/pom.xml`.

## 1. Core tooling versions

* **Language runtime:** Java 21 LTS
* **Framework:** Spring Boot **4.2.x** (parent POM)
* **AI:** Spring AI **2.1.x** BOM
* **Build:** Apache Maven 3.9+
* **Module root:** `backend/` (`backend/pom.xml`)
* **HTTP stack:** WebFlux (`spring-boot-starter-webflux`). Not servlet MVC.
* **Coverage:** JaCoCo Maven plugin **0.8.12**, **minimum 80% line coverage**. `mvn clean test` fails below that bar.

`.assets/chatbot-01.md` says `spring-ai-openai`. On this BOM the artifact id is `spring-ai-starter-model-openai`. Do not also import the 1.x artifact.

## 2. Application dependency suite (`backend/pom.xml`)

Import `spring-ai-bom` `2.1.0` in `dependencyManagement`. Use `spring-boot-starter-parent` `4.2.x`. Do not pin starter versions separately from those BOMs.

```xml
<properties>
    <java.version>21</java.version>
    <jacoco.version>0.8.12</jacoco.version>
</properties>
```

Dependencies:

* `spring-boot-starter-webflux`
* `spring-ai-starter-model-openai` (`org.springframework.ai`)
* `spring-ai-starter-model-session-jdbc` (`org.springframework.ai`)
* `mysql-connector-j` (`com.mysql`), version from the Boot BOM
* `spring-boot-starter-test` (test scope)
* `h2` (`com.h2database`), test scope only

Configure `jacoco-maven-plugin` so `mvn clean test` runs `prepare-agent` and a `check` rule: **LINE covered ratio ≥ 0.80**. Do not add other plugins without a high-impact signature.

## 3. Configuration (`backend/src/main/resources/application.yml`)

The API key has **no** default. Naming the variable is required. Writing a key value into the file, the audit log, or the metrics file is a violation.

```yaml
spring:
  application:
    name: chatbot-service
  datasource:
    url: jdbc:mysql://${DB_HOST:localhost}:3306/${DB_NAME:chatbot_dev}?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true&characterEncoding=UTF-8&connectionCollation=utf8mb4_unicode_ci
    username: ${DB_USER:root}
    password: ${DB_PASSWORD}
    driver-class-name: com.mysql.cj.jdbc.Driver
  sql:
    init:
      mode: always
      schema-locations: classpath:db/schema.sql
  ai:
    openai:
      api-key: ${OPENAI_API_KEY}
    session:
      repository:
        jdbc:
          initialize-schema: always

server:
  port: 8080

app:
  chat:
    memory-max-messages: ${CHAT_MEMORY_MAX:20}
  ws:
    idle-timeout: ${WS_IDLE_TIMEOUT:60s}
```

Model ids and the speech container, set with the Spring AI 2.1 OpenAI property keys (do not invent a second prefix):

| Setting | v1 value |
| --- | --- |
| Chat model | `gpt-4o-mini` (`OPENAI_CHAT_MODEL`) |
| Transcription model | `whisper-1` (`OPENAI_STT_MODEL`) |
| Speech model | `gpt-4o-mini-tts` (`OPENAI_TTS_MODEL`) |
| Speech voice | `alloy` (`OPENAI_TTS_VOICE`) |
| Speech response format | `mp3` |

`spring.ai.model.audio.speech` and `spring.ai.model.audio.transcription` stay `openai`. Do not set them to `none` in the main profile.

The lab default for `DB_PASSWORD` stays in `application.yml` and playbook 01. Do not copy that value into this file, the audit log, metrics, or scenario Outputs. Java reads `${DB_PASSWORD}` and never a literal.

Tests replace `ChatClient`, `TranscriptionModel`, and `TextToSpeechModel` with doubles. The test profile must not require `OPENAI_API_KEY`. Tests use H2 (`jdbc:h2:mem:chatbot;MODE=MySQL;DB_CLOSE_DELAY=-1`) and must not start MySQL or Redis.

## 4. Containers (Stage 6)

`backend/Dockerfile` runs the Boot jar on Java 21 and listens on **8080**. Root `docker-compose.yml` has `database` (`mysql:8.0`, database `chatbot_dev`) and `chatbot`. It passes `OPENAI_API_KEY` through from the shell, plus `DB_HOST`, `DB_NAME`, `DB_USER`, and `DB_PASSWORD`. It does not embed the API key and it does not run Redis. On a machine where host MySQL already listens on port 3306, do not start a second database. Do not copy the lab password into this file.
