# Last Fly Standing

Cooperative top-down browser bullet hell for 1–8 players. Create a private room, share its invite link and survive endless shuffled boss waves together, or choose Timur, Kirill or IT Mentor for a single boss battle. See [match modes](specs/game-loop.md#states-and-outcomes) and [wave progression](specs/waves.md). Rooms live in memory; no accounts or database are required.

## Documentation

- [Specifications](specs/README.md): current gameplay, UI and architectural contracts, organized by subsystem.
- [Agent instructions](AGENTS.md): required development and documentation workflow.
- [Verification](specs/verification.md): automated checks, browser harnesses and measurement scope.
- [Deployment](docs/DEPLOYMENT.md): container build/update and HTTPS operations.

## Quick start on Windows

Requires **JDK 25**, **Node.js 22.12+ or 24 LTS**, and internet access for initial dependency downloads. Gradle is provided by the wrapper.

```powershell
# Optional: prepare an ignored project-local JDK.
.\setup.ps1

# Install dependencies when needed, build and launch.
.\start.ps1
```

Content parameter records and client controls are generated from [canonical definitions](specs/content-settings.md) automatically by Gradle and npm builds. Node.js is required for server builds too.

Open [the local game](http://localhost:8090/), enter a nickname and create a room. Share the invite link; the host configures settings and starts the match. For controls and match behavior, see [UI](specs/ui.md) and [game loop](specs/game-loop.md).

If a JAR has already been built, `.\start.ps1 -SkipBuild` launches it. Rebuild after source changes. Use `Ctrl+C` to stop; `.\start.ps1 -Port 9000` selects another port. If script policy blocks launch, use `powershell -ExecutionPolicy Bypass -File .\start.ps1` for that process.

The launcher reuses dependencies only when SHA-256 hashes of both frontend manifests match a successful-install stamp in ignored `node_modules`, npm's hidden lockfile exists and TypeScript/Vite commands exist. Otherwise it runs `npm ci`, writing the stamp only on success. Stop the project's Vite/dev server before a needed reinstall: Windows locks loaded native modules. After a native-module `EPERM`, stop Vite and retry; an existing JAR can still run with `-SkipBuild`. Do not stop unrelated Node processes.

Java's version probe uses `ProcessStartInfo` to capture stdout/stderr and check the exit code. Preserve this approach: Windows PowerShell 5.1 can treat successful Java stderr as a terminating error with a `2>&1` pipeline.

The Windows launcher reserves a free drive letter as a temporary alias for the project during the server build. [The compiler path helper](gradle/windows-classpath.gradle) uses that alias for classpath entries inside the project, avoiding Java path-resolution failures through restricted profile directories. Gradle still compiles the current sources and reports compilation errors normally. Its single-use daemon exits and the alias is removed before the game starts, including after a failed build. `-SkipBuild` does not create an alias.

## Manual build

Set `JAVA_HOME` to JDK 25 and use a supported Node.js version.

```sh
npm --prefix frontend ci
npm --prefix frontend run build
./gradlew :backend:test :backend:bootJar
java -jar backend/build/libs/backend.jar
```

On Windows use `.\gradlew.bat`; on Unix make `gradlew` executable if necessary. Build the frontend before the JAR because Gradle embeds `frontend/dist`. The JAR serves the client and WebSocket endpoint together. `PORT` overrides the backend's default local port, 8090.

## Development

Run in separate terminals:

```sh
./gradlew :backend:bootRun
npm --prefix frontend run dev
```

Open [Vite](http://localhost:5173/). It proxies `/ws` and `/api` to the backend. `BACKEND_URL` in `frontend/.env.local` changes that proxy target. Browser sockets always use the current origin and matching `ws`/`wss`. On Windows, the wrapper may use `--gradle-user-home .tools/gradle-home` with a project-local JDK.

For audio discovery, supported formats and playback rules, see [music](specs/ui.md#music). Restart Vite after changing `music/`; production playlist changes require rebuilding the client and JAR or Docker image.

## Local network

Run the server on the host computer and open `http://<lan-host>:<port>/` from each client. Create and share the invite using that reachable address: a localhost invite points to the recipient's own computer. The server binds to all interfaces; allow its port on the private network when needed. On non-HTTPS LAN pages the clipboard may be restricted, so the invite field remains selectable for copying.

## Checks

```sh
./gradlew :backend:test
npm --prefix frontend test
# Running application required:
npm --prefix frontend run test:integration
```

See [verification](specs/verification.md) for focused suites, rendering harnesses and simulation/network benchmarks. [Historical performance results](docs/PERFORMANCE.md) do not establish the capacity of the current version or a combined network/render workload.

## Deployment and limits

Use [the container deployment guide](docs/DEPLOYMENT.md) for `./build.sh`, Compose, HTTPS, rollback and persistence. Deployment replaces in-memory rooms; schedule it between matches. Use one game replica.

Keyboard and mouse are required; touch controls are outside the current scope. Room invites do not provide authenticated identities. Remote devices, multiple saturated rooms, impaired networks and long-duration heap behavior need separate measurements.
