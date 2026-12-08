# Frontend technology stack

This is the only allowed toolchain for `frontend/`. It is not part of `backend/pom.xml`. The file map is `.assets/SDD-Structure.txt`.

## 1. Versions

* **Runtime:** Node.js **24**
* **UI:** React 19, TypeScript 5
* **Build:** Vite 6
* **Tests:** Vitest and React Testing Library

Module root: `frontend/` (`frontend/package.json`).

## 2. Dependency allow-list

Runtime and build:

* `react`, `react-dom`
* `vite`, `@vitejs/plugin-react`, `typescript`
* `@ricky0123/vad-react` (must export `useMicVAD` and `utils.encodeWAV`)
* `react-markdown` (assistant bubbles only)

Test only:

* `vitest`, `jsdom`
* `@testing-library/react`, `@testing-library/user-event`, `@testing-library/jest-dom`
* `@types/react`, `@types/react-dom`

Do not add a component library, CSS framework, chart package, analytics SDK, socket.io, or an STOMP client. The socket is the browser `WebSocket`.

## 3. Source files

| File | Role |
| --- | --- |
| `frontend/src/hooks/useAudioQueue.ts` | Scheduled playback and `flushQueue` |
| `frontend/src/hooks/useConversationalBot.ts` | Socket, VAD, transcript state |
| `frontend/src/App.tsx` | The one page in `DESIGN.md` |
| `frontend/vite.config.ts` | Dev server and `/ws` proxy |

Hook behavior matches the sketches in `.assets/chatbot-02.md`, plus the frame rules in `specs/contracts/websocket.md`.

## 4. Dev server and the API

`frontend/vite.config.ts`:

* Dev server port **5173**.
* Proxy `/ws` to `http://localhost:8080` with WebSocket upgrade enabled.

The browser talks to the Vite origin. Do not add a CORS filter to `backend/` for this client.

There is no frontend coverage percentage. `npm test` must pass the cases in `TESTING_PLAN.md`.
