# Last Fly Standing — agent instructions

Read this file before every task. It applies to the entire repository; explicit user instructions take precedence.

## Project and principles

Browser game with private rooms and an authoritative server. Classic is a cooperative top-down bullet hell for 1–10 players. Tower Defense is a separate team defense prototype for 1–12 players.

- Backend: Java 25, Spring Boot 4, WebFlux/Reactor Netty, raw WebSocket and the Gradle wrapper.
- Frontend: TypeScript, React, PixiJS, Zustand, Vite and native WebSocket. Dependency manifests own exact versions.
- One simulation thread owns mutable game state. Netty handlers enqueue bounded commands. Client prediction is presentation only; the server owns gameplay and outcomes.
- Keep one process with in-memory rooms and simulation. Telegram accounts, profiles and sessions use local SQLite; keep database/network I/O off the simulation and Netty event-loop threads. No Redis, microservices, STOMP, SockJS or general-purpose physics engine.
- Prefer simple, performant changes. Add mechanics only when requested. Preserve bounded queues/pools, sparse deltas and lifecycle cleanup.
- UI supports Russian (default) and English under the [localization contract](specs/ui.md#localization). Code, comments and documentation are English; preserve the intentional Russian cutscene dialogue. Match the user's language in chat.

## Required workflow and documentation

1. Read this guide, identify the affected subsystems and read their specifications using the navigation below. Do not load all specifications for an unrelated task.
2. Inspect the relevant implementation, configuration, tests and working-tree state before editing. Preserve unrelated changes and user-owned assets, including untracked files.
3. Implement within the applicable contracts. If implementation and specification disagree, investigate the cause. Do not silently choose either as correct; report the discrepancy if intent cannot be established.
4. Update affected specifications in the same task whenever behavior, architecture, contracts or subsystem rules change. Add a specification and index link when needed; split a document when its subject becomes too broad.
5. Update this file only when global instructions, architectural principles, workflow or navigation change. There is no requirement to edit it for every project update.
6. At the end of each task with player-visible changes, update the [release notes](frontend/src/releaseNotes.mjs) before verification and commit. Write concise player-facing bullets in Russian only. Prepend one entry per release, update that entry for follow-ups to the same open release, preserve older entries and skip internal-only work.
   Use the version the user requests. Otherwise choose the highest applicable change level across the release, increment that part of the last released `MAJOR.MINOR.PATCH` version once and reset all lower parts to zero.
   - **PATCH** for bug fixes and small adjustments (`1.2.3` → `1.2.4`).
   - **MINOR** for substantial features or content updates, such as a new class or boss (`1.2.3` → `1.3.0`).
   - **MAJOR** for game-wide changes, such as a new game mode or a complete progression overhaul (`1.2.3` → `2.0.0`).
7. Check documentation against implementation, run appropriate verification and report what was actually checked and any remaining limits. Documentation maintenance is part of completing the task.

`AGENTS.md` owns agent instructions. `specs/` owns agreed expected behavior and architectural contracts. Source code and configuration own the actual implementation. Specifications describe the current design: replace superseded descriptions instead of appending iterations, task reports or chat history. Clearly mark proposals or unimplemented requirements; never present them as shipped behavior.

Keep each fact in one canonical place and use relative Markdown links elsewhere. Link configurable defaults/ranges to their source instead of copying mutable parameter tables. Do not paste large code blocks. Keep this guide compact and free of detailed mechanics or wire layouts.

Never record deployment addresses, credentials, usernames, machine-specific paths, certificate details or operational environment reports in project documentation. Use generic placeholders; never restore such information from old commits or chat context.

## Read by task

Start with [the specification index](specs/README.md) when ownership is unclear. Read linked contracts only as needed.

| Task | Read |
| --- | --- |
| Tower Defense teams, waves, building, camera and messages | [Tower Defense](specs/tower-defense.md) |
| Round start, restart, outcomes, pause/reset semantics | [Game loop](specs/game-loop.md) |
| Endless waves, boss ordering, wave recovery, registering bosses | [Waves](specs/waves.md) |
| Movement, aiming, dash, stamina, health, death | [Player](specs/player.md) |
| Arena dimensions, walls, viewport, camera | [Arena and camera](specs/arena.md) |
| Shooting, damage, protection, collision | [Combat](specs/combat.md) |
| Selection, abilities, companions, boss slowing | [Classes](specs/classes.md) |
| Boss AI, phases, cutscenes, vulnerability | [Encounters](specs/encounters.md) |
| Flypaper rain, turnstiles, swallowing/absorption | [Arena hazards](specs/hazards.md) |
| Between-wave cards, permanent attempt stat bonuses | [Upgrades](specs/upgrades.md) |
| Arsenal, persistent achievements, class passive branches | [Meta progression](specs/meta-progression.md) |
| Drops, round upgrades, temporary effects, revival | [Items](specs/items.md) |
| Rooms, host, membership, late joins | [Multiplayer](specs/multiplayer.md) |
| Telegram room bot, invitations, message updates, emoji | [Telegram room bot](specs/telegram-bot.md) |
| Telegram login, profiles, roles, sessions, SQLite/migrations | [Authentication](specs/authentication.md) |
| Subsystem boundaries, clocks, settings, resource ownership | [Architecture](specs/architecture.md) |
| Messages, binary frames, snapshots, prediction synchronization | [Networking](specs/networking.md) |
| Layout, controls, HUD, health display, music | [UI](specs/ui.md) |
| Pixi rigs, artwork, VFX, texture/pool lifecycle | [Rendering](specs/rendering.md) |
| Tests, harnesses, performance claims | [Verification](specs/verification.md) |

[README](README.md) owns setup and launch instructions. [Deployment](docs/DEPLOYMENT.md) owns container operations. [Ability art](docs/SKILL_ART.md) records asset prompts; [performance report](docs/PERFORMANCE.md) is historical evidence, not a current specification.

## Commands and verification

Requires JDK 25 and Node.js 22.12+ or 24 LTS. Use the checked-in Gradle wrapper. On Windows replace `./gradlew` with `.\gradlew.bat`; `setup.ps1` can prepare an ignored local JDK.

```sh
npm --prefix frontend ci
npm --prefix frontend run build
./gradlew :backend:bootJar
java -jar backend/build/libs/backend.jar
```

Build the frontend before the JAR: `processResources` embeds `frontend/dist`. Windows: `.\start.ps1` builds/starts; `.\start.ps1 -SkipBuild` uses an existing JAR. Development uses `./gradlew :backend:bootRun` and `npm --prefix frontend run dev` in separate terminals. See [setup](README.md) for proxy/port configuration and launcher constraints.

```sh
./gradlew :backend:test
npm --prefix frontend test
npm --prefix frontend run test:integration
./gradlew :backend:benchmark
npm --prefix frontend run test:load
```

Integration suites run in parallel on their own temporary servers with a faster clock; build the frontend and JAR first and pass suite names after `--` to run only some of them. See the [integration runner](specs/verification.md#integration-runner) instead of writing a fixture script. Load checks require a running application; `GAME_URL` selects it and `LOAD_SECONDS` sets load duration. Use the [verification guide](specs/verification.md) to select relevant checks.

After functionality changes, run relevant tests, add meaningful coverage when needed, build affected components and check the resulting game in the browser. Do not add tests that merely mirror low-impact reversible edits, including documentation changes. Performance claims require measurements; separate simulation, transport and renderer results cannot establish a combined end-to-end workload.

Stop servers started for verification and confirm their ports are free before finishing unless asked to keep them running. Stop only processes started for the task. Stop this project's Vite server before reinstalling locked native dependencies; never terminate unrelated Node processes.

## Git workflow and scope

Deliver every task that changes repository files through this flow unless the user says otherwise:

1. **Sync `master`.** Run `git fetch origin`, switch to `master` and fast-forward it with `git pull --ff-only origin master`. If local `master` has diverged or uncommitted work blocks the switch, stop and ask; never reset, discard or stash user work to get there.
2. **Create a task branch.** Branch from the updated `master` and switch to it: `git switch -c <short-kebab-task-name>`. A follow-up to a task whose branch or pull request is still open continues on that branch.
3. **Implement** under the [required workflow](#required-workflow-and-documentation), including documentation and verification.
4. **Commit and resync.** Commit only task-related files with a concise imperative message. Then run `git fetch origin`; if `origin/master` gained commits, merge them with `git merge origin/master`, resolve conflicts preserving the intent of both sides, re-run the affected verification and commit the merge. Ask the user when the correct resolution is unclear.
5. **Push and open a pull request.** Run `git push -u origin <branch>`, then `gh pr create --base master` with a summary of the change and the verification actually performed. Do not merge the pull request unless asked. If `gh` is unavailable or unauthenticated, push the branch and give the user the compare link.
6. **Direct access.** If the current user may push directly to `master`, skip steps 2 and 5: commit on `master`, resync with `git pull --rebase origin master` (this rebases only unpushed local commits), then `git push origin master`.

Direct access requires `gh repo view --json viewerPermission` to report `WRITE`, `MAINTAIN` or `ADMIN` and no rule blocking the push. `gh api repos/{owner}/{repo}/rules/branches/master` lists active ruleset rules; if it contains `update` or `pull_request`, direct access exists only when each listed ruleset reports `always` from `gh api repos/{owner}/{repo}/rulesets/<id> --jq .current_user_can_bypass`. Treat enabled classic branch protection, an unclear result or a rejected push to `master` as no direct access and use the branch and pull request flow.

Stage only task-related files. Committing and pushing under this flow does not authorize restart or deployment. Do not reset unrelated work, discard files, rewrite history or force-push without explicit authorization. An authorized history rewrite must protect concurrent changes with an explicit force-with-lease expectation. Keep builds, dependencies, caches, local environment files and credentials out of Git.
