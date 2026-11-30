# Last Fly Standing — contributor guide

Read this project handoff before changing the repository. It applies to all folders; explicit user instructions take precedence.

## Mandatory maintenance

**Every project update must also update `AGENTS.md` in the same commit.** Refresh sections affected by behavior, architecture, commands, constraints or working preferences. If they remain accurate, update Recent changes with the change and its verification status. Keep this guide current and concise rather than accumulating a transcript. Updating this guide itself satisfies the requirement.

Do not record deployment addresses, credentials, usernames, machine-specific paths, certificate details or operational environment reports in this file or other project documentation. Use generic placeholders where needed. Never restore such information from old commits or chat context.

## Product and scope

- Cooperative top-down browser bullet hell for 1–8 players: **Last Fly Standing**.
- Players are flies fighting Timur and his summoned second phase, Bruno, in a shared 1920 × 1080 logical world.
- Private rooms have six-character invite codes. Nicknames contain 2–20 characters.
- No accounts, database, Redis, microservices, STOMP, SockJS or general-purpose physics engine.
- Prefer simple, performant changes within the existing stack; add mechanics only when requested.
- UI text, code, comments and documentation are English. Match the user's language in chat.

## Stack and repository map

- Backend: Java **25**, Spring Boot **4.0.0**, WebFlux/Reactor Netty, raw WebSocket, Gradle **9.2.1** wrapper.
- Frontend: TypeScript, React **19**, PixiJS **8**, Zustand, Vite, CSS and native WebSocket.
- `backend/src/main/java/game/Application.java`: application entry point.
- `backend/src/main/java/game/Engine.java`: room rules and authoritative fixed-step simulation.
- `backend/src/main/java/game/Bruno.java`: second-phase state machine, swept gem hitbox and twin lasers.
- `backend/src/main/java/game/Classes.java`: personal class selection, exclusive Cryofly, skill timers, companions, Inertia and per-boss Frost/time scaling.
- `backend/src/main/java/game/ArrowRain.java`: independent background arrow spawning, swept collisions, mouth capture, swallowing and pooled deltas.
- `backend/src/main/java/game/Turnstiles.java`: rotating gate hazards, swept bar collisions, absorption and pooled deltas.
- `backend/src/main/java/game/Settings.java`: defaults and server-side settings validation.
- `backend/src/main/java/game/GameServer.java`: connections, rooms, command queue, loop and broadcasts.
- `frontend/src/main.tsx`: entry page, lobby, settings, match HUD and results.
- `frontend/src/useBackgroundMusic.ts`, `music.mjs`: app-wide playlist discovery and shuffled playback from the root `music/` folder.
- `frontend/src/Arena.tsx`: Pixi rendering, input, interpolation, prediction and sprite pooling.
- `frontend/src/Classes.tsx`, `ClassVfx.ts`: class picker/descriptions, passive/Q/E HUD, reusable companion rigs, mist, stacks and freeze effects. Generated ability icons are in `frontend/public/assets/skills/`; prompts are in `docs/SKILL_ART.md`.
- `frontend/src/Fly.ts`, `flyMotion.mjs`: shared SVG fly textures, three-sprite flight rig and reference motion timing.
- `frontend/src/HealthHearts.tsx`, `PlayerHealth.ts`, `healthDisplay.mjs`: shared heart-based health rules, HUD SVGs and cached Pixi heart atlas.
- `frontend/src/ArrowRain.ts`: cached flypaper texture, pooled straight sprites and fixed-topology bending meshes.
- `frontend/src/Turnstiles.ts`: pooled gate sprites with one cached SVG texture and interpolation during absorption.
- `frontend/src/CombatVfx.ts`, `EnergyTextures.ts`, `energyMotion.mjs`: reusable player energy effects, shared raster atlas, timing and bounded effect pools.
- `frontend/src/Timur.ts`, `timurCostume.mjs`: cached SVG poses, HP-based costume selection, procedural curved tongue, warning marker, hit sparks and speed-driven Waddle animation.
- `frontend/src/Bruno.ts`: cached `bruno_blue_gem.svg`, warning marker and twin beams rendered to the arena bounds. Timur's writing props live in `Timur.ts`.
- `frontend/src/store.ts`: Zustand UI state, mutable render state, sockets and metrics.
- `frontend/src/protocol.mjs`: binary decoder and normalized movement helper, shared with tests.
- `frontend/src/style.css`: menus and match layout. Later scoped rules override earlier compact base styles; review the full cascade when editing selectors.
- `frontend/src/Art.tsx`: menu artwork.
- `frontend/public/assets/`: `fly/fly_body.svg`, `fly/fly_wing.svg`, `flypaper.svg`, `turnstile.svg` for settings and its overhead `turnstile-arena.svg` variant for combat, legacy `player.png`, `projectile.png` and `timur/character_idle.svg`, `timur/character_attack.svg`. Original Timur references remain in `timur/`.
- `scripts/generate-assets.ps1`: procedural PNG generation; missing textures also have runtime fallbacks.
- `backend/src/test/java/game/`: JUnit mechanics tests and simulation benchmark.
- `frontend/tests/`: protocol/input tests, integration/load clients and development-only renderer harness.
- `README.md`: setup and gameplay documentation. `docs/PERFORMANCE.md`: historical benchmark methods, results and limits.

## Current presentation — preserve these decisions

- Matches fill **the entire browser content area**, both width and height. Hide the normal page header/footer during play and results.
- **No black bars, letterboxing, cropping or fixed 16:9 CSS constraint.** Scale the complete logical world independently to the available width and height.
- Map mouse coordinates through the canvas's actual bounding rectangle back to the logical world; aiming must stay aligned after resizing.
- Each boss HUD entry contains the name, numeric current/maximum HP and health bar. Show Timur during `bruno_intro`, Bruno from first spawn through `bruno_outro`, then Timur through absorption. Show both bars from revival through the final fight. Keep the Russian cutscene subtitles and speaker attribution.
- Float HUD elements over the arena. Non-interactive elements must not intercept aiming/shooting; buttons remain clickable.
- The bottom match HUD contains the local player's HP, a green stamina bar, centered passive/Q/E ability slots with generated icons, cooldown/active timers and tooltips, and an unlabeled accessible music slider. Keep all controls inside narrow viewports. Spectator status sits below the boss HUD; F3 toggles diagnostics. Show class descriptions when choosing a class in the lobby or after defeat.
- Player health in the HUD and above flies uses 2 HP per heart (1 HP is half a heart), at most five hearts including empty slots. When configured maximum HP exceeds 10, always show one heart and current/maximum HP instead, even if current HP later drops below 10. Keep fractional HP truthful, health labels accessible and boss health unchanged. Keep the tongue warning's target label above the name/heart rows, or below the target near the top boundary. Reuse the Pixi atlas across remounts; only update clipped sprite UVs/text when HP/max HP changes, and destroy owned crop textures without destroying the shared source.
- Returning to the lobby restores the ordinary layout. Keep Leave room available in the lobby and on results, including for non-host players.
- Settings headings in the lobby and on results use small icons based on the menu fly, Timur's portrait, Bruno's gem, flypaper and the tripod turnstile artwork.
- Occupied lobby player slots use the menu fly icon on the existing colored backgrounds. Empty slots show a plus.
- The header pairs the game title with the angled fly emblem in `frontend/public/assets/last-fly-mark.svg`.
- Keep interface copy factual and concise: no marketing slogans, decorative captions or promotional footer. Use a dark brown arena background (`#160e0a`) with subtle warm grid and boundary marks.
- Background music plays in shuffled cycles only during a connected active match. Pause in menus and on results. Keep the playlist between rounds, rewinding the current track on defeat and preserving its position on victory. Retry on interaction if the browser blocks playback. The per-tab volume defaults to 5% and can be set to 0–100% at the top of the lobby, on results or in the arena. Skip unreadable files and stay silent when `music/` contains no tracks.
- Preserve dark UI, readable cartoon graphics, cyan/blue player energy bolts with pale cores and Timur's pink tongue with its dark outline and golden impact sparks.
- Timur starts each round clean. Four dirt levels begin at 80%, 60%, 40% and 20% of configured maximum HP, inclusive, using authoritative combat HP. Keep the same stains in the closed- and open-mouth poses, including when swallowing arrows. Cache both poses per level and swap the texture on the existing sprite. Late spectators see the boss after its first combat snapshot.
- Players use a Container with exactly three Sprites: supplied body and mirrored wings over the thorax. Keep reference wing hinges (108,12), body-space attachments (±13,−5), flap `.55 + sin(time * 6 * 2π) * .57`, bob `sin(time / .11) * 2.5` and immediate facing toward mouse aim. Body scale is .34 (about 82 logical units tall); WASD moves without steering the fly. Load SVG textures once across players/remounts; animate transforms only. Bob, recoil and tongue-hit kick move the visual child, never the actor center, labels or collision body; muzzle VFX follow that visual offset.
- Player energy VFX retain the supplied reference paths, normal alpha blending, 170 ms charge (80 ms ramp), 140 ms recoil and 400 ms impact with ten radial shards and actual damage numbers. Charge is cosmetic and can overlap flight: do not delay authoritative firing or replace configured projectile velocity with the reference demo's 250 ms flight.
- Generate the energy atlas once and retain it across arena remounts. Animate pooled sprites only; expanding rings and damage glyphs are prebaked. Default caps are 96 impact bursts and 32 muzzle effects; coalesce overlapping muzzle charges per player and drop decoration on saturation. Energy hit shake/torso flash compose with Timur's current Idle/Waddle/Attack pose without moving the tongue origin or collision body.

## Rules and server authority

- The server alone determines positions, shots, hits, HP, deaths, settings and outcomes. Client prediction affects presentation only.
- States: `LOBBY`, `PLAYING`, `VICTORY`, `DEFEAT`. Only the host can configure, start, restart or return the room to the lobby.
- Lock settings during play. Every player shares one player settings record. Validate values on the server, independently of UI bounds.
- Players independently choose ACE (default), QUEEN or CRYO in LOBBY or DEFEAT; reject selection during play and victory. At most one connected member may reserve CRYO, including waiting members. Server command serialization resolves simultaneous choices; changing class or leaving releases the reservation. Preserve choices between rounds. All HP settings, actual damage and HP mutations round to one decimal; display one decimal in HP/damage numbers.
- Q/E are immediate casts toward the last arena cursor point, available through keyboard and HUD. The server rejects dead/waiting actors, stale epochs, cooldowns and cutscenes. Class timers, buffs, companion growth, frost melt and zones use the paused motion clock. Reset all transient class state on restart/lobby/end. Each boss scales movement and attack timers independently across Frost, mist and Deep Freeze. Moving-player collision checks still run on partially slowed steps, while full freeze pauses attack contact damage. Rain and turnstiles keep their own speeds.
- ACE Inertia: vulnerable-boss hits grant +8% rate/+4% projectile damage per stack (max 10), expiring after 90 motion ticks without a hit; a successful dash adds/refreshes one. Q: 4 s, movement ×1.6, dash cost ×0.5, stamina regeneration ×1.5, 12 s cooldown. E: 4 s of ×3 rate and pinned 10 stacks; hits extend by 12 ticks to at most 8 s from casting, 20 s cooldown. Retain the 100 shots/s emitter limit.
- QUEEN Brood: one companion at round start; +1 every 180 undamaged motion ticks, max 3; actual damage removes one and resets growth. Mini flies orbit at radius 65 and copy the owner's cadence/speed at ×0.5 damage. Q: 6 s, perpendicular aim formation and companion damage ×2, 12 s cooldown. E requires a companion; 3 charges each (max 9), up to 15 s, 40 s cooldown. Companions stop firing and sweep-intercept whole flypaper arrows within radius 85, spending one charge per arrow before player damage; tongue, lasers and synthetic enemy shots pass through. Growth/damage do not alter already granted charges.
- CRYO Frost: icy vulnerable-boss hits add up to 10 per-boss stacks, each slowing movement/attacks 3%. Melt one every 60 motion ticks without new hits. Q creates a cursor-centered radius-155 mist for 6 s, slowing touching bosses 50%, 12 s cooldown. E selects the vulnerable boss with stacks closest to the cursor, consumes its stacks, deals 1% maximum HP per stack and slows 10% per stack for 5 s (10 stacks completely freeze), 25 s cooldown. Reject without cooldown when no target has stacks. Ice uses separate cached textures and bounded VFX pools based on the supplied reference, with cosmetic charge and authoritative projectile flight.
- Reject missing/full rooms. Late joins reserve one of eight places. During play they spectate without a combat actor, inputs, targeting or impact on the surviving-player count. During results they see the authoritative outcome and duration. The next start includes all connected members. Transfer the host role on disconnect, including to waiting members, and delete empty rooms.
- Start with full HP, a centered boss and players distributed on a radius-400 circle. Restart preserves the room/players while resetting combat completely.
- New-room defaults: player HP 10, damage 1, fire rate 2/s, movement 400 u/s, projectile speed 500 u/s; boss HP 150, movement 150 u/s, tongue damage 1, cooldown 3 s, lunge .1 s and chase 480 u/s. `tongueChaseSpeed` is absolute (server/UI bounds 1–5000 u/s), independent of player speed; do not restore the former multiplier field.
- WASD moves, mouse aims, holding left click fires, Shift dashes, F3 toggles diagnostics. Normalize diagonal movement, clear input on focus loss and retain the server's stale-input timeout.
- Dash locks movement direction at each fresh Shift press, falling back to mouse aim when stationary. It lasts 30 motion ticks (0.5 s), with immunity to every damage source for 60 motion ticks from its start. Defaults: 200 maximum stamina, 50 per dash, continuous 10/s regeneration and absolute 800 u/s dash speed. Host settings validate maximum 1–1,000,000, cost 0–1,000,000, regeneration 0–100,000/s and speed 1–5000 u/s. Insufficient stamina or an active dash rejects the press without queueing a later dash. Holding Shift cannot repeat. Cost above capacity disables dashing. Bounds still clamp movement. Cutscenes pause dash, immunity and regeneration; rounds reset all dash state and full stamina. Client prediction is cosmetic; damage gates and stamina remain authoritative.
- Timur only attacks with his tongue. Choose the nearest living connected fly to the mouth; keep that target throughout the attack. Warning lasts 0.6 s and follows the fly until its strike point locks for the final 0.18 s. Extend in 0.1 s by default (host-configurable 0.05–2 s), chase for 0.65 s at 480 u/s by default (host-configurable 1–5000 u/s, independent of player speed), retract harmlessly in 0.25 s. Fixed-step phase transitions are quantized to 60 Hz.
- Timur pursues the nearest fly during cooldown and stands still throughout the attack. The configured cooldown starts at the beginning of every round and after each full retraction. A lost/dead target cancels into retraction without transferring the attack. Tongue damage defaults to 1 HP, cooldown to 3 s; both have server-validated settings. Each fly can take damage once per attack from the swept curved shaft or tip. Contact causes no damage.
- No friendly fire or projectile/projectile collisions. Dead players cannot act and remain spectators. Swept segment/circle collision prevents tunneling.
- Background flypaper rain runs outside cutscenes independently of the tongue and lasers. Spawn fully offscreen on a compatible random edge in one of eight directions, with a safe approach corridor near living flies. Default start/final interval is .42/.16 s, speed 450/900, ramp 120 s, damage 1. All six settings are server-validated; final interval must be no greater than start, final speed no lower. Use cubic ease-out and ±10% jitter capped at final intensity. Each arrow retains its birth speed and direction until boss contact, pierces players and damages each fly once. Sweep the whole shaft against moving players.
- Any shaft/tail contact with Timur's upright body rectangle captures the arrow. Its head curves toward the mouth at unchanged speed, then the entire tail is swallowed; predict contact .28 s ahead to open the mouth, and retain the open pose through swallowing. Tongue behavior continues independently. Arrows do not hurt Timur; no defense mechanic yet. Free arrows remain until their entire tail exits the arena.
- The first hit that lowers Timur to 50% HP or less starts the 180-tick Bruno intro. If an opening hit would kill Timur, leave up to 1 HP (at most half his configured maximum). Timur raises a pen and certificate, then writes while Bruno fights alone. During that fight, Timur stays still and shatters shots on contact.
- Bruno has 150 HP by default (range 1–10,000,000). He moves only along the top lane and enters his first fight from the side nearest Timur. During cooldown he reverses as soon as he reaches either end of the lane. His body is passable. He reaches center, warns the nearest living fly for 0.6 s, fires red beams from both eyes for 3 s and cools down for 5 s. The warning follows the selected fly for 0.42 s, then locks its exact sampled position for 0.18 s, with a solid crosshair and LOCKED label. Both beams initially aim directly at this point and can damage on the first firing tick, then track the same fly at 300 u/s by default (range 1–5000). Never sweep from an old/downward angle on the opening tick. If the target is lost, retain the last warning point or firing direction without retargeting. Sweep both beams against every living fly. First contact can damage immediately, with a shared 0.5 s per-fly interval between hits from either beam.
- Bruno's first defeat clears arrows and shots and starts a four-second pause split evenly between Timur's two subtitles. Timur then returns at his remaining HP and chases with a 0.5 s tongue cooldown. Turnstiles replace arrows. They enter from the four edges at constant configured speed and interval, rotate once every four seconds, and can hit each fly once through swept collisions with two posts and a crossbar. The central opening is safe and dash immunity applies. Defaults are 0.65 s, 450 u/s and 1 HP (ranges 0.04–10 s, 50–3000 u/s and 1–100,000 HP).
- Reaching zero Timur HP in that fight starts a four-second absorption cutscene. Shots clear and the remaining gates spin and shrink as they move harmlessly into his mouth. HP recovers linearly from zero to full even with no gates. Bruno revives at full HP at the top center during a three-second pause in which Timur delivers the revival line. Both bosses enter the finale with fresh Frost state. All cutscenes pause controls, movement, dash, firing, damage and motion timers while music continues.
- In the finale both bosses are independently vulnerable and attack together. Timur uses the configured normal tongue cooldown and emits arrows at the final configured speed and interval without ramp or jitter. The first swept boss intersection takes the shot. Defeated bosses stop attacking and no longer block shots. Victory requires both at zero HP.
- Preserve bounds, player-projectile expiry and the shared 10,000-active-projectile cap. Rain and turnstiles each cap at 128. Players can shoot at most 100 shots/s. Timur does not fire aimed projectiles. Synthetic stress fixtures may still inject both projectile teams.

## Networking, performance and cleanup

- One simulation thread owns mutable room/game state; Netty handlers enqueue bounded commands.
- Simulation: 60 Hz. Actor/projectile-delta broadcasts: 20 Hz. Client inputs: approximately 30 Hz.
- Lobby/control messages are JSON. Combat frames are little-endian binary actor snapshots plus projectile creation/removal deltas. Input includes a boolean Shift/dash state with server-side rising-edge detection. The 32-byte tongue record carries phase/time, target/attack IDs, strike point and tip; each 48-byte actor record includes the last tongue-hit tick, stamina, dash/immunity end motion ticks and locked dash direction. Each 33-byte projectile record adds owner ID and birth tick to the position/velocity baseline. A count prefixes 28-byte player-impact events (projectile ID, surface x/y, angle, actual damage, tick, boss ID). Timur's deflections carry zero damage. Impacts survive the lethal hit and are emitted once, then cleared. Restart/lobby clear pending impacts.
- Non-lobby joins receive a one-time binary snapshot after welcome and room JSON. It uses the same layout and carries all active projectiles, arrows and gates without consuming their pending deltas or replaying prior impact/charge effects. Periodic broadcasts retain the sparse delta path. Reset client state when entering a room, even when its epoch matches the previous room.
- The appended rain section has mouth-open-until tick, swallowed tick, active count, update count, 96-byte arrow upserts (ID, mode, tick, speed, original vx/vy, nine x/y nodes), then removed-ID count/IDs. Straight arrows are upserted once; only captured arrows repeat at 20 Hz. Retain one previous client sample, extrapolate straight flight and interpolate captured nodes. Clear all rain state on epoch/end/lobby/disconnect; recycle retired server arrows only after encoding.
- After rain, 44 bytes carry Bruno's phase/time/X/HP/target/angles/warning/lock and the motion tick. The class extension starts with magic `0x434c5331` and actor count, then 48 bytes per actor (ID, class, Inertia, brood, shield, Q/E ready/end ticks, mist X/Y/end), two 16-byte Frost records (stacks, freeze end/power, combined speed), then one class ID per spawned projectile and impact in matching order. Projectile styles are immutable at birth, including after an owner leaves. The network tick advances during cutscenes; motion tick pauses flight, rain and class timers. Join snapshots carry current class/frost state without prior effects; clear presentation state on epoch/end/lobby/disconnect.
- After classes, the encounter section has phase/time, active/update counts, 32-byte gate upserts (ID, motion tick, x/y, vx/vy, angle, scale), and a removed-ID count/IDs. Free gates send one birth record and extrapolate from the motion clock. Absorption sends shrinking gate positions at 20 Hz while motion time stays paused. Pooled sprites share the overhead texture and interpolate one previous sample during the pull. Render the SVG at 144 × 130 logical units to keep the three painted bars aligned with their hitboxes.
- Render north-facing flypaper at 80 × 120 logical units including margins (about 52 visible width). Share one SVG texture; pool up to 128 views, each with a straight sprite and 18-vertex bending mesh. Reuse vertex buffers/UVs/indices, never allocate/tessellate per frame. Destroy owned mesh buffers on arena teardown while retaining the texture cache. Keep fly visuals separate from collision centers.
- Client combat-event queues are capped at 2,048 events per kind, drained once per render and cleared on epoch/lobby/disconnect. They preserve hits even when a projectile spawns and disappears between rendered frames. Boundary/lifetime removal must not generate a boss impact.
- When changing frame layout, update `Engine.frame()`, `protocol.mjs`, client types and protocol tests together.
- Retain projectile extrapolation, remote actor interpolation and immediate local prediction with authoritative reconciliation.
- Restart increments the epoch. Reject stale epochs/sequences; keep client input sequences monotonic across restarts.
- Recycle removed projectile objects only after their pending delta frame has been encoded. Retain sprite pooling and swap-and-pop removal.
- Restarts, lobby transitions and disconnects must not leak timers, listeners, subscriptions, sprites or WebGL contexts. Shared cached PNG/SVG textures must survive arena remounts. Room membership can precede combat snapshots; skip disconnected actors when drawing actors or hit effects.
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
Client builds discover audio files in the root `music/` folder. Rebuild the client and its JAR or Docker image to include playlist changes in production.
The launcher captures Java's version stdout/stderr through `ProcessStartInfo` and checks its exit code; do not use PowerShell's `2>&1` pipeline for this probe, because Windows PowerShell 5.1 can treat Java's successful stderr output as a terminating error.
The launcher reuses frontend dependencies when SHA-256 hashes of both manifests match a successful-install stamp inside ignored `node_modules`, and npm's hidden lockfile plus the TypeScript/Vite commands exist. Otherwise it runs `npm ci` and writes the stamp only on success. Stop the project's Vite/dev server before a needed reinstall: Windows locks loaded native modules. Never terminate unrelated Node processes to fix this.

Development uses two processes: `./gradlew :backend:bootRun` and `npm --prefix frontend run dev`. Backend local port: 8090. Vite local port: 5173, proxying `/ws` and `/api`. `BACKEND_URL` configures the development proxy. Browser sockets always use the current origin with `ws` or `wss` matching its protocol.

Verification commands (run those appropriate to the change):

```sh
./gradlew :backend:test
npm --prefix frontend test
npm --prefix frontend run test:integration
./gradlew :backend:benchmark
npm --prefix frontend run test:load
```

Integration/load checks require a running application. `GAME_URL` selects its address; `LOAD_SECONDS` sets load duration. `frontend/tests/render.html` exercises the production Arena with 10,000 moving projectiles and is excluded from the production build.
`frontend/tests/energy.html` is a development-only reference-timing scrubber and pool saturation/reuse check. Integration tests include two-client energy ownership, synchronized impacts, actual/lethal damage and epoch cleanup.
`frontend/tests/fly.html` verifies the production three-sprite fly, 240 × 240 body and 120 × 150 wing textures, 40.8 × 51 logical wing size, mirrored hinges, mouse-aim facing, VFX attachment and shared-texture survival across remounts. Keep explicit SVG width and height equal to the `viewBox` dimensions so Pixi rasterizes the same sizes across browsers. Flight math tests cover 6 Hz timing, frame-rate-independent animation and death.
`frontend/tests/rain.html` checks continuous bends, straight/curved representation switching, 128-view saturation/reuse and texture-preserving remounts. Rain mechanics tests cover safe eight-direction births, ramp/jitter, moving-player sweeps, piercing, tail capture/exit, swallowing, sparse deltas and 100 pooled restarts; the rain WebSocket suite checks two-client synchronization and lifecycle cleanup.
`frontend/tests/health.html` compares production HUD/Pixi hearts for full, half, odd maximum, zero and numeric health; it checks 100 remounts, crop texture cleanup and atlas reuse. Health display tests cover the five-heart cap and the maximum-HP-based numeric threshold.
Bruno's mechanics tests cover intro/outro boundaries, hit timing and swept beam crossings. `TurnstilesTest` covers rotating bar sweeps, a safe opening, dash immunity, sparse deltas, pause boundaries, proportional and empty-arena healing, peak rain and both final kill orders. `frontend/tests/bruno-integration.mjs` exercises synchronized phases, frozen inputs, a late absorption snapshot, dual-boss victory and restart.
`DashTest` covers dash direction, exact movement/immunity boundaries, every damage source, stamina validation/regeneration, stale-input press handling, cutscene pauses and restart. `frontend/tests/dash-integration.mjs` checks configurable dash speed/cost/capacity, held Shift, exhaustion, synchronized immunity state and late snapshots; it runs with the integration command.
`ClassesTest` covers class reservations, skills, exact timers, stacking/rounding, companion fire/formations/growth, shield interception, partial/full boss slow, cutscene pauses, instant-skill victory, late snapshots and departed-owner ice shots. `frontend/tests/classes-integration.mjs` checks synchronized class/frost/zone state, cooldown rejection, unique Cryofly, late snapshots, defeat selection/restart and victory from Deep Freeze. `frontend/tests/classes.html` verifies production companion orbit/line/shield positions, ice effect saturation/reuse and 100 shared-atlas-preserving remounts.

## Working preferences and Git

- After implementing functionality, always run the relevant tests and add meaningful tests when needed. Build affected components and test the resulting game in the browser. Report what was actually checked and any remaining limitations.
- Stop local servers started for verification and confirm their ports are free before finishing, unless the user asks to keep them running. Stop only processes started for the task.
- Do not add tests that merely mirror low-impact reversible edits, including documentation changes.
- Inspect working-tree state first. Preserve unrelated changes and user-owned assets, including untracked files. Stage only task-related files.
- Commit and push when requested. This does not by itself request an application restart or deployment.
- Do not reset unrelated work, rewrite history, force-push or discard files unless explicitly authorized. For an authorized history rewrite, protect concurrent changes with an explicit force-with-lease expectation.
- Keep generated builds, dependencies, caches, local environment files and credentials out of Git.

## Recent changes

- Adapted the supplied tripod turnstile art into a top-down combat texture. All 24 frontend tests and both production builds passed. Chrome verified the textured gates in flight and during absorption, with a transparent opening and three visible collision bars.

- Attributed the revival line to Timur and animated his mouth during the subtitle. All 24 frontend tests and both production builds passed. Chrome verified Timur's name and the exact line during revival.

- Extended the Timur encounter with a four-second outro, rotating turnstiles, proportional absorption, Bruno's revival and a simultaneous final fight. Verified 96 backend tests, 24 frontend tests, seven WebSocket suites and both production builds. Chrome covered the full fight in the packaged game, including the narrow revival HUD, and verified continuous music with a temporary track in development.

- Invite pages offer a Create a room button that reuses the entered nickname and opens a new lobby with a fresh room link. All 24 frontend tests and the production frontend build passed. Chrome verified recovery after a missing-room error at 320 px and direct creation from an invite at 1280 px.

- Added a transparent tripod turnstile SVG as a standalone asset. Verified the production frontend includes it, inspected its Chrome rendering and passed all 23 frontend tests.

- Added ACE/QUEEN/CRYO classes, exclusive Cryofly selection before play/after defeat, Q/E controls, generated icons, descriptions and cooldown/active HUD. Added Inertia, companion fire/formations and flypaper shields, Frost/mist/five-second freeze, icy VFX and one-decimal HP/damage. All 88 backend tests, 23 frontend tests, seven WebSocket suites and both production builds passed; the expanded class suite also verified instant-skill victory broadcasts. Browser checks covered all skills, unique selection/release, fractional damage, defeat selection/restart, narrow layouts and the final packaged game without JavaScript errors. Renderer checks passed companion positioning, 100 saturation/reuse cycles and 100 shared-atlas-preserving effect remounts.

- Removed the Spectating notice for eliminated players during a live match. All 21 frontend tests and both production builds passed. Chrome verified zero HP and the live arena after elimination, the late-join notice and the transition to defeat results.

- Replaced the header star with an original angled fly emblem. All 21 frontend tests and both production builds passed. Chrome verified the emblem on the entry screen and in the lobby at 320 px and 1280 px, and confirmed that the header link returns to entry.

- Replaced lobby player stars with the shared fly icon. All 21 frontend tests and both production builds passed. Chrome verified host and guest icons, empty slots and the guest leaving at desktop and narrow widths.

- Replaced the four settings symbols with artwork for the fly, Timur, Bruno and flypaper. All 21 frontend tests and both production builds passed. Chrome verified the icons in the lobby and expanded results settings at 1280 px and 375 px.
- Changed Bruno's warning to track for 0.42 s and lock the sampled fly position for 0.18 s, with a solid red crosshair and LOCKED label. Both eyes fire directly at that point before tracking; opening damage never sweeps from the former downward direction. Added synchronized warning coordinates/lock state to snapshots. Default laser tracking is now 300 u/s and tongue chase 480 u/s. All 68 backend tests, 22 frontend tests, six WebSocket suites and both production builds passed. Browser checks confirmed the defaults, LOCKED marker and immediate diagonal beams without console errors.

- Added authoritative Shift dashing (0.5 s movement plus 0.5 s extra immunity), green stamina HUD, locked aim/movement direction, cosmetic prediction and four host settings (defaults: 200 capacity, 50 cost, 10/s regeneration, 800 u/s dash). All 65 backend tests, 22 frontend tests, six WebSocket suites and both production builds passed. Browser checks verified both Shift keys, aim/WASD directions, held-key rejection, exhaustion, custom settings, regeneration and the green protection effect without console errors.

- Simplified the bottom match HUD to local HP and a music volume slider. Moved spectator status below the boss HUD and kept the F3 keyboard shortcut. All 21 frontend tests and both production builds passed. Chrome verified wide and narrow layouts, slider operation, canvas pointer pass-through, late spectating, results and room exit.

- Changed Bruno's lasers and warning to red and removed the wait at either side of the arena during cooldown. All 53 backend tests, 21 frontend tests, the Bruno WebSocket suite and both production builds passed. Chrome verified the red beams, reversal at the right edge and the next warning at center.

- Added Bruno as Timur's second phase with two timed cutscenes, writing props, a dedicated health bar and configurable twin-eye lasers. All 53 backend tests, 21 frontend tests, five WebSocket suites and both production builds passed. Chrome verified the full fight through victory and restart, frozen controls, both subtitles, the pen and certificate, visible beams and aiming after resize.

- Added four HP-based costume dirt levels for Timur, each with matching 400 × 720 closed- and open-mouth SVGs. All 20 frontend tests, four WebSocket suites, the client build and the embedded JAR build passed. Chrome verified the four thresholds through live shots, the open mouth during a tongue attack, the rain mouth flag, the late-join snapshot and a clean restart.

- Applied the configured tongue cooldown before Timur's first warning in every round, including restarts. Timur pursues flies during the delay. All 49 backend tests, 16 frontend tests, four WebSocket suites and both production builds passed. The packaged browser game showed the first tongue damage about four seconds after starting with the default cooldown and delayed rain.

- Moved the music volume slider to the top of the lobby and exposed it on the results screen. Defeat rewinds the current track for the next round. All 18 frontend tests and both production builds passed. Chrome verified the narrow lobby, changes on results, both restart paths after defeat, victory resume and an empty playlist.

- Added a 0–100% music volume slider in the lobby and arena with a 5% default. Music plays only during a connected active match and resumes between rounds. All 17 frontend tests and both production builds passed. Chrome verified keyboard and pointer volume changes, lobby and results silence, round resume, disconnect cleanup and active matches with an empty playlist.

- Added tab-local background music from `music/` with shuffled cycles, browser interaction to start, and silence for an empty playlist. All 16 frontend tests, 47 backend tests, 32 room integration assertions and both production builds passed. Chrome verified single-track looping across room transitions, multiple tracks in Vite, and silence in a production build without tracks.

- Enabled invite joins during play and results with a shared eight-place limit. Waiting members see the live arena or the authoritative result and spawn at full HP on the next start. Added a one-time join snapshot and coverage for server input rejection, pending delta preservation, host transfer and both next-round paths. All 47 backend tests, 13 frontend tests, four WebSocket suites and both production builds passed. Chrome and Edge confirmed live spectating, results entry and activation in the next round.

- Fixed oversized fly wings in Firefox by declaring intrinsic dimensions on both fly SVGs. The Pixi harness reproduced the wing-size mismatch before the fix and passed in Firefox and Chrome afterwards. All 13 frontend tests and both production builds passed. The packaged game passed room creation, match rendering, firing and room exit checks in both browsers.

- Updated new-room player/boss defaults and replaced the relative tongue chase multiplier with absolute `tongueChaseSpeed` (600 u/s, validated 1–5000). Updated room UI/types, mechanics/network fixtures and documentation. Default-balance and player-speed-independence checks passed with all 45 backend tests, 13 frontend tests and WebSocket integration suites. Client/JAR builds passed; browser checks confirmed every new-room value, u/sec chase units, default five-heart health, movement, firing and tongue coexistence without console errors.

- Replaced player health bars/numbers with matching HUD and overhead hearts: half a heart per HP, at most five slots, or one heart plus current/maximum HP when maximum exceeds 10. Added shared heart rules, a cached Pixi atlas and health-change-only visual updates. Frontend tests (13), client build and embedded JAR build passed. Browser checks covered full/half/empty hearts, odd maximum HP, numeric mode, damage updates, victory/lobby remounts, warning-label spacing and 100 atlas-preserving indicator remounts without console errors. No backend code changed.

- Added configurable background flypaper rain with safe offscreen births, cubic ramp/jitter, swept piercing damage, tail-triggered mouth capture, curved swallowing and early mouth opening. Added bounded server/client pools, cached SVG rendering and sparse arrow deltas. Backend tests (43), frontend tests (10), builds and all WebSocket suites passed. Browser checks confirmed settings validation, gameplay/tongue coexistence, continuous textured bends and 100 saturated renderer cycles without allocation growth or console errors. The final embedded JAR passed browser victory, restart, lobby return and arena remount checks without console errors. No new combined network/render performance benchmark was run.

- Restored the original mouse-facing control behavior for the SVG fly: local orientation follows the cursor immediately, remote orientation uses authoritative aim, and WASD only moves. Retained 6 Hz wings, bob and visual-only combat reactions. Nine frontend tests and client/JAR builds passed. Browser checks confirmed mouse-facing while moving in the opposite direction, turning while stationary, shooting and the animation/VFX/remount harness without console errors.

- Replaced the in-game player PNG with the supplied body/wing SVGs and three-sprite procedural flight at 6 Hz. The fly faces mouse aim independently of WASD movement; energy recoil/charges and tongue-hit kicks compose on the visual container. Nine frontend tests, client/JAR builds and all WebSocket integration suites passed. Browser checks covered two-player movement/shooting, tongue coexistence, disconnect cleanup, mirrored wing hinges and 100 texture-preserving remounts. The built JAR also passed victory, restart, lobby return and arena remount checks without console errors.

- Fixed repeated full Windows launches to reuse a completed frontend dependency install instead of deleting native modules on every build. Restored dependencies after a locked Rolldown failure; verified full installation/build/start and a second full launch with Vite holding the native binding, without replacing that file. Both production builds, six frontend tests, health checks and browser room/match/exit checks passed under Windows PowerShell 5.1. Game code did not change.

- Fixed the Java version probe in the Windows launcher to tolerate successful stderr output while retaining Java 25 and exit-code validation. Verified `start.ps1 -SkipBuild` under Windows PowerShell 5.1, healthy API/homepage responses and the browser entry page. No game code changed; application test suites and rebuilds were not repeated for this launcher fix.

- Ported the supplied energy-shot shapes/colors into reusable player Pixi VFX with a cached atlas, bounded pools, cosmetic charge/recoil, flight orientation, ring/shards/damage numbers and composable Timur hit reactions. Added authoritative surface-impact deltas and owner/birth metadata. Frontend tests (6), backend tests (32), WebSocket integration suites and production builds passed. Browser checks covered reference timeline frames, 100 saturated pool cycles with no allocation growth, shared-atlas remount survival, moving-player shots, tongue coexistence, victory, restart and exit without console errors. A separate 20 s synthetic renderer run with 10,000 projectiles measured 143.9 FPS and 7.1 ms P99; this is not a combined network/render benchmark.

- Updated author and committer metadata throughout local commit history. Verified all nine rewritten commits retain their original file trees, dates, messages and parent relationships; Git connectivity checks passed. Removed the temporary recovery bundle and related recovery files after verification at the user's request. No application code changed or application tests were run.

- Removed promotional copy from entry, lobby, results and metadata; retained game information and controls. Darkened the arena to brown with matching grid, boundary and HUD fade. Frontend tests (3), frontend build and embedded JAR build passed. Browser checks covered entry, lobby, the brown arena, defeat results, lobby return and room exit without console errors.

- Accelerated Timur's default lunge to 0.06 s and chase to 1.8× fly speed; exposed both settings with server bounds and synchronized lunge rendering. Frontend tests (3), backend tests (29), integration assertions (36) and both builds passed. Browser checks covered defaults, edited speeds, invalid input and the faster attack against a moving fly without console errors.

- Replaced the placeholder boss with Timur, authoritative tongue phases/collisions/settings, an upright hitbox and SVG/Pixi Waddle/attack rendering. Updated protocol, mechanics and integration fixtures. Frontend tests (3), backend tests (26), integration assertions (34) and both production builds passed. Browser checks covered named/locked warnings, angled tongues, movement, settings, resized aiming, guest exits, victory, restart and lobby remounts; fixed and rechecked a disconnected-actor rendering race.
- Verification preference corrected: run relevant tests, add needed coverage and check implemented functionality in the browser.

- Added this handoff and the requirement to maintain it with every project update; made documentation environment-independent and removed operational details from recorded history at the user's request. No application verification was run for these documentation edits.
- Boss HUD now has only name, numeric HP and health bar, without a background or timer. Arena fills both viewport axes without black bars. These presentation edits were committed without local verification at the user's request.
