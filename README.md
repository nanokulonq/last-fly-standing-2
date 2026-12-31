# Last Fly Standing

Choose a game before creating a private room. In Classic, 1–10 players survive [endless waves](specs/waves.md) or fight a [single boss](specs/game-loop.md#states-and-outcomes). In the [Tower Defense prototype](specs/tower-defense.md), 1–12 players defend six team areas with winding enemy routes. Rooms live in memory. [Profiles and sessions](specs/authentication.md) use local SQLite.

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

To edit the [Tower Defense rotation](specs/tower-defense.md#wave-configuration), sign in as an admin and open **Defense settings → Waves** in the lobby or on the results screen. **Save** applies the changes to new matches without a server restart.

Open [the local game](http://localhost:8090/) and select **Sign in as test user**. [Telegram login](#telegram-login-setup) is optional on localhost. Create a room, select a mode and start a match. For controls, see [UI](specs/ui.md) and [game loop](specs/game-loop.md).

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

Set `GAME_PUBLIC_URL=http://localhost:5173` in the backend process, then open [Vite](http://localhost:5173/). It proxies `/ws` and `/api` to the backend. `BACKEND_URL` in `frontend/.env.local` changes that proxy target. Browser sockets always use the current origin and matching `ws`/`wss`. On Windows, the wrapper may use `--gradle-user-home .tools/gradle-home` with a project-local JDK.

For audio discovery, supported formats and playback rules, see [music](specs/ui.md#music). After changing `music/`, rebuild the frontend before rebuilding/restarting the backend so its shared duration catalog matches the audio assets; restart Vite as well when developing. Production playlist changes require rebuilding the client and JAR or Docker image.

## Local network

Use a registered HTTPS origin reachable by all players and set `GAME_PUBLIC_URL` accordingly. HTTP authentication is limited to loopback development. Share invites using the reachable public origin: localhost points to each recipient's own computer. The server binds to all interfaces; permit the required port/proxy. The invite field remains selectable when clipboard access is unavailable.

## Telegram login setup

Configure a bot in BotFather's **Login Widget** section using [Telegram OIDC](https://core.telegram.org/bots/telegram-login). Register the browser origin and exact callback `<public-origin>/api/auth/callback`; keep the default RS256 signing algorithm. Set these backend environment variables:

| Variable | Purpose |
| --- | --- |
| `TELEGRAM_CLIENT_ID` | OIDC Client ID from BotFather. |
| `TELEGRAM_CLIENT_SECRET` | OIDC Client Secret; backend only. |
| `GAME_PUBLIC_URL` | Browser-visible origin without trailing slash; defaults to local HTTP using `PORT`. HTTPS is required outside loopback. |
| `GAME_PROJECT_ROOT` | Optional explicit root when relocating the JAR. See [database location/migrations](specs/authentication.md#persistence-and-migrations). |

Export variables in the parent shell for `start.ps1` or manual Java/Gradle launches; they do not automatically load `.env`. Compose reads ignored root `.env` using [.env.example](.env.example) and derives its HTTPS origin from `PUBLIC_HOST`. Never put credentials into frontend `VITE_*` variables or Git.

For Telegram sign-in through Vite, register the Vite origin and its `/api/auth/callback` in BotFather. Localhost HTTP depends on Telegram allowing the registered development URL; otherwise use a registered HTTPS development origin. API mutations and WebSocket handshakes check the exact public Origin.

Public play requires Telegram credentials. For loopback HTTP development, see the [local test account contract](specs/authentication.md#local-test-account). No real Telegram credentials are needed for the [isolated OIDC test fixture](specs/verification.md#authentication-checks).

## Telegram room bot

The optional [room bot](specs/telegram-bot.md) runs inside the backend JAR. Configure [browser login](#telegram-login-setup) and an HTTPS `GAME_PUBLIC_URL` first. Set `TELEGRAM_BOT_TOKEN` to the BotFather **Bot API token** on the server. This secret is separate from the OIDC credentials. Leaving it empty disables polling without disabling login. Compose passes it through from the ignored root `.env`.

Use one long-polling process per token. An active webhook or another poller conflicts with [getUpdates](https://core.telegram.org/bots/api#getupdates). The game logs a startup warning for an active webhook and never changes it. Give the bot permission to post in the intended chat. Send `/lfs` privately or in a group, or pick it from Telegram's command menu. The bot registers that menu at startup and replaces a default command list set in BotFather. In a group with other bots use `/lfs@<bot>` if [privacy mode](https://core.telegram.org/bots/faq#what-messages-will-my-bot-get) prevents delivery. The author chooses the mode, then anyone with the invitation can join.

### Room emoji

The bot reads the [LastFlyStanding pack](https://t.me/addemoji/LastFlyStanding) at startup. The first column of the [catalog](telegram-bot/src/main/resources/lfs-emoji.tsv) gives one-based upload positions and filenames. Upload missing static PNGs in numeric order through [@Stickers](https://core.telegram.org/stickers#stickers-mini-app). Preserve the existing order. Missing images use ordinary emoji. Custom emoji in these chats require [Telegram's bot eligibility](https://core.telegram.org/bots/api#html-style). Set `TELEGRAM_EMOJI_IDS=off` for standard emoji only.

To keep assignments stable across later reordering, run `node scripts/telegram-emoji-ids.mjs` with the token exported in the shell. It reads the public set through the Bot API, prints the numbered mapping for review and emits a `TELEGRAM_EMOJI_IDS` environment assignment. Verify the positions against the published set, correct any mismatched IDs and save the assignment in the server environment. Explicit comma-separated `KEY=custom_emoji_id` pairs override positions. The helper does not edit the pack or write secrets. The next bot startup reads the updated mapping.

## Checks

```sh
./gradlew :backend:test
npm --prefix frontend test
# Built frontend and JAR required; starts its own servers:
npm --prefix frontend run test:integration
```

See [verification](specs/verification.md) for focused suites, rendering harnesses and simulation/network benchmarks. [Historical performance results](docs/PERFORMANCE.md) do not establish the capacity of the current version or a combined network/render workload.

## Deployment and limits

Use [the container deployment guide](docs/DEPLOYMENT.md) for `./build.sh`, Compose, HTTPS, rollback and persistence. Deployment replaces in-memory rooms; schedule it between matches. Use one game replica.

Keyboard and mouse are required; touch controls are outside the current scope. Room invites require a completed profile. Remote devices, multiple saturated rooms, impaired networks and long-duration heap behavior need separate measurements.
