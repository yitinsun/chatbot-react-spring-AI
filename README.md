# chatbot-react-spring-AI

Frontend (React) + Backend (Spring Boot + Spring AI).

The backend reads the OpenAI key from the environment variable `OPENAI_API_KEY`. `backend/src/main/resources/application.yml` maps `spring.ai.openai.api-key` to `${OPENAI_API_KEY}` and has no default. Do not put the key in YAML, Java, the audit log, or this file.

## Set OPENAI_API_KEY

Create a key at https://platform.openai.com/account/api-keys.

### Windows PowerShell (this machine)

Set it for your Windows user account so new terminals and the Spring Boot process can see it:

```powershell
[Environment]::SetEnvironmentVariable('OPENAI_API_KEY', 'your-key-here', 'User')
```

Close the terminal and open a new one. Confirm the variable is present without printing the key:

```powershell
if ([string]::IsNullOrWhiteSpace($env:OPENAI_API_KEY)) { 'OPENAI_API_KEY unset' } else { 'OPENAI_API_KEY set' }
```

A user-level variable is not visible to processes that are already running. Stop the backend and start it again from `backend/`:

```powershell
mvn -B spring-boot:run
```

For the current PowerShell window only, skip the user-account step and run this before `mvn`:

```powershell
$env:OPENAI_API_KEY = 'your-key-here'
```

### Docker Compose

Root `docker-compose.yml` passes `OPENAI_API_KEY` through from the shell that runs Compose. Set the variable first, then:

```powershell
docker compose up
```

### macOS and Linux

```bash
export OPENAI_API_KEY='your-key-here'
```

Add that line to your shell profile if you want it in later terminals. Restart the backend after exporting it.
