# Last Fly Standing — contributor guide

Read this project handoff before changing the repository. It applies to all folders; explicit user instructions take precedence.

## Mandatory maintenance

**Every project update must also update `AGENTS.md` in the same commit.** Refresh sections affected by behavior, architecture, commands, constraints or working preferences. If they remain accurate, update Recent changes with the change and its verification status. Keep this guide current and concise rather than accumulating a transcript. Updating this guide itself satisfies the requirement.

Do not record deployment addresses, credentials, usernames, machine-specific paths, certificate details or operational environment reports in this file or other project documentation. Use generic placeholders where needed. Never restore such information from old commits or chat context.

## Product and scope

- Cooperative top-down browser bullet hell for 1–8 players: **Last Fly Standing**.
- Players are flies fighting one boss in a shared 1920 × 1080 logical world.
- Private rooms have six-character invite codes. Nicknames contain 2–20 characters.
- No accounts, database, Redis, microservices, STOMP, SockJS or general-purpose physics engine.
- Prefer simple, performant changes within the existing stack; add mechanics only when requested.
- UI text, code, comments and documentation are English. Match the user's language in chat.

## Stack and repository map

- Backend: Java **25**, Spring Boot **4.0.0**, WebFlux/Reactor Netty, raw WebSocket, Gradle **9.2.1** wrapper.
- Frontend: TypeScript, React **19**, PixiJS **8**, Zustand, Vite, CSS and native WebSocket.
- `backend/src/main/java/game/Application.java`: application entry point.
- `backend/src/main/java/game/Engine.java`: room rules and authoritative fixed-step simulation.
- `backend/src/main/java/game/Settings.java`: defaults and server-side settings validation.
- `backend/src/main/java/game/GameServer.java`: connections, rooms, command queue, loop and broadcasts.
- `frontend/src/main.tsx`: entry page, lobby, settings, match HUD and results.
- `frontend/src/Arena.tsx`: Pixi rendering, input, interpolation, prediction and sprite pooling.
- `frontend/src/store.ts`: Zustand UI state, mutable render state, sockets and metrics.
- `frontend/src/protocol.mjs`: binary decoder and normalized movement helper, shared with tests.
- `frontend/src/style.css`: menus and match layout. Later scoped rules override earlier compact base styles; review the full cascade when editing selectors.
- `frontend/src/Art.tsx`: menu artwork.
- `frontend/public/assets/`: `player.png`, `boss.png`, `projectile.png`.
- `scripts/generate-assets.ps1`: procedural PNG generation; missing textures also have runtime fallbacks.
- `backend/src/test/java/game/`: JUnit mechanics tests and simulation benchmark.
- `frontend/tests/`: protocol/input tests, integration/load clients and development-only renderer harness.
- `README.md`: setup and gameplay documentation. `docs/PERFORMANCE.md`: historical benchmark methods, results and limits.

## Current presentation — preserve these decisions

- Matches fill **the entire browser content area**, both width and height. Hide the normal page header/footer during play and results.
- **No black bars, letterboxing, cropping or fixed 16:9 CSS constraint.** Scale the complete logical world independently to the available width and height.
- Map mouse coordinates through the canvas's actual bounding rectangle back to the logical world; aiming must stay aligned after resizing.
- The boss HUD contains **only its name, numeric current/maximum HP and health bar**. No timer, status dot, panel, top-area background or extra decoration.
- Float HUD elements over the arena. Non-interactive elements must not intercept aiming/shooting; buttons remain clickable.
- Player health, surviving-player count, controls and F3 diagnostics are overlays. Match duration can appear on results.
- Returning to the lobby restores the ordinary layout. Keep Leave room available during matches and on results, including for non-host players.
- Preserve dark UI, readable cartoon graphics and bright projectiles: yellow for player shots, red for boss shots.

## Rules and server authority

- The server alone determines positions, shots, hits, HP, deaths, settings and outcomes. Client prediction affects presentation only.
- States: `LOBBY`, `PLAYING`, `VICTORY`, `DEFEAT`. Only the host can configure, start, restart or return the room to the lobby.
- Lock settings during play. Every player shares one player settings record. Validate values on the server, independently of UI bounds.
- Reject missing/full rooms and active-match joins. Transfer the host role on disconnect; delete empty rooms.
- Start with full HP, a centered boss and players distributed on a radius-400 circle. Restart preserves the room/players while resetting combat completely.
- WASD moves, mouse aims, holding left click fires, F3 toggles diagnostics. Normalize diagonal movement, clear input on focus loss and retain the server's stale-input timeout.
- Boss behavior: pursue a living target, shoot toward it, switch periodically, and immediately replace dead/disconnected targets. Contact causes no damage.
- No friendly fire or projectile/projectile collisions. Dead players cannot act and remain spectators. Swept segment/circle collision prevents tunneling.
- Preserve bounds, projectile expiry and the 10,000-active-projectile cap. Rate limits: 100 shots/s per player, 1000 shots/s for the boss.

## Networking, performance and cleanup

- One simulation thread owns mutable room/game state; Netty handlers enqueue bounded commands.
- Simulation: 60 Hz. Actor/projectile-delta broadcasts: 20 Hz. Client inputs: approximately 30 Hz.
- Lobby/control messages are JSON. Combat frames are little-endian binary actor snapshots plus projectile creation/removal deltas.
- When changing frame layout, update `Engine.frame()`, `protocol.mjs`, client types and protocol tests together.
- Retain projectile extrapolation, remote actor interpolation and immediate local prediction with authoritative reconciliation.
- Restart increments the epoch. Reject stale epochs/sequences; keep client input sequences monotonic across restarts.
- Recycle removed projectile objects only after their pending delta frame has been encoded. Retain sprite pooling and swap-and-pop removal.
- Restarts, lobby transitions and disconnects must not leak timers, listeners, subscriptions, sprites or WebGL contexts. Shared cached PNG textures must survive arena remounts.
- Keep queues, outbound buffering, connections, rooms and incoming message rates bounded. Do not broadcast full projectile snapshots each tick.
- Performance claims require measurements. Historical simulation, network and renderer tests are separate scenarios, not proof of a newly tested combined end-to-end workload.

## Local commands — reference only

Requirements: JDK 25 and Node.js 22.12+ or 24 LTS. Use the Gradle wrapper. Windows helpers can select an ignored project-local JDK from `.tools/`.

```sh
npm --prefix frontend ci
npm --prefix frontend run build
./gradlew :backend:bootJar
java -jar backend/build/libs/backend.jar
```

Build the frontend **before** the JAR: `processResources` embeds `frontend/dist`. Windows uses `gradlew.bat`; `start.ps1` builds/starts the app, `start.ps1 -SkipBuild` uses an existing JAR, and `setup.ps1` can prepare the JDK.

Development uses two processes: `./gradlew :backend:bootRun` and `npm --prefix frontend run dev`. Backend local port: 8090. Vite local port: 5173, proxying `/ws` and `/api`. `BACKEND_URL` configures the development proxy. Browser sockets always use the current origin with `ws` or `wss` matching its protocol.

Available verification commands, **only when requested**:

```sh
./gradlew :backend:test
npm --prefix frontend test
npm --prefix frontend run test:integration
./gradlew :backend:benchmark
npm --prefix frontend run test:load
```

Integration/load checks require a running application. `GAME_URL` selects its address; `LOAD_SECONDS` sets load duration. `frontend/tests/render.html` exercises the production Arena with 10,000 moving projectiles and is excluded from the production build.

## Working preferences and Git

- The user currently requests **no local verification**. Do not run local builds, tests, preview servers or browser checks unless requested or this preference changes. State honestly when checks were not run.
- Do not add tests that merely mirror low-impact reversible edits, including documentation changes.
- Inspect working-tree state first. Preserve unrelated changes and user-owned assets, including untracked files. Stage only task-related files.
- Commit and push when requested. This does not by itself request an application restart or deployment.
- Do not reset unrelated work, rewrite history, force-push or discard files unless explicitly authorized. For an authorized history rewrite, protect concurrent changes with an explicit force-with-lease expectation.
- Keep generated builds, dependencies, caches, local environment files and credentials out of Git.

## Recent changes

- Added this handoff and the requirement to maintain it with every project update; made documentation environment-independent and removed operational details from recorded history at the user's request. No application verification was run for these documentation edits.
- Boss HUD now has only name, numeric HP and health bar, without a background or timer. Arena fills both viewport axes without black bars. These presentation edits were committed without local verification at the user's request.
