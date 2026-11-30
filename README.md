# Last Fly Standing

A playable cooperative, top-down browser bullet hell for 1–8 players. Create a private room, share its invite link, and fight Timur and Bruno together. No accounts, database, external game service, or paid assets are required.

## Quick start on Windows

Requirements: **Java JDK 25**, **Node.js 22.12+ or 24 LTS**, and internet access for the first dependency download. Gradle 9.2.1 is provided through the checked-in wrapper.

```powershell
# Optional: download a project-local Temurin JDK 25 if you do not have one.
.\setup.ps1

# Install dependencies when needed, build the client and server, then launch.
.\start.ps1
```

Open **http://localhost:8090/**. Enter a 2–20 character nickname and create a room. Share the invite link with other tabs or browsers. The host can change the settings and click **Take flight** to start alone or with friends.

This workspace already contains a local JDK and a built JAR, so the fastest launch here is:

```powershell
.\start.ps1 -SkipBuild
```

Use `Ctrl+C` to stop the server. To change its port, run ` .\start.ps1 -Port 9000`. Build again without `-SkipBuild` after source changes.

The launcher reuses a successful frontend dependency install while `package.json` and `package-lock.json` are unchanged. Missing or changed dependencies trigger `npm ci`. Before a needed reinstall, stop the project's Vite/dev server with `Ctrl+C` in its terminal: Windows cannot delete a loaded native Rolldown module. If installation reports `EPERM` for that module, stop Vite and rerun ` .\start.ps1`; an existing JAR can still be launched with `-SkipBuild`.

If your PowerShell policy blocks scripts, invoke them with `powershell -ExecutionPolicy Bypass -File .\start.ps1`; this applies only to that process. Alternatively, run the manual commands below.

## Manual build / macOS / Linux

Set `JAVA_HOME` to a JDK 25 and use Node.js 22.12+ or 24 LTS.

```sh
npm --prefix frontend ci
npm --prefix frontend run build
chmod +x gradlew
./gradlew :backend:test :backend:bootJar
java -jar backend/build/libs/backend.jar
```

On Windows, use `gradlew.bat` instead of `./gradlew`. The JAR serves both the built React application and the WebSocket endpoint on port 8090. Set `PORT` to override the port. Always build the client before building the JAR.

## Development

Run these in two terminals:

```powershell
# Terminal 1: Java 25 must be on PATH / JAVA_HOME.
.\gradlew.bat --gradle-user-home .tools/gradle-home :backend:bootRun

# Terminal 2
npm --prefix frontend run dev
```

Open http://localhost:5173/. Vite proxies `/ws` and `/api` to the backend. To change the development target, set `BACKEND_URL` in `frontend/.env.local` (for example `BACKEND_URL=http://localhost:9000`). The browser always connects to its current origin; there is no baked-in production server address. Frontend dependencies are pinned by `frontend/package-lock.json`.

## Background music

Place audio files in the repository's `music/` folder. The game recognizes MP3, Ogg, Opus, WAV, WebM, FLAC, M4A and AAC files, including in subfolders. Tracks play in shuffled cycles during active matches and pause in menus and on results. If the browser blocks playback, click or press a key in the arena to start it. An empty folder keeps the game silent.

Use **Music volume** at the top of the lobby, on the results screen or in the arena to set your tab's volume between 0% and 100%. It starts at 5% and carries over between rounds. After a defeat, the next round plays the current track from the beginning. After a victory, playback resumes where it paused.

Restart Vite after changing the playlist in development. Production builds include the tracks available at build time. Rebuild the client and JAR or Docker image to include playlist changes.

## Play on a local network

1. Run ` .\start.ps1` on the host computer.
2. Find its LAN IPv4 address with `ipconfig`, for example `192.168.0.101`.
3. Other computers open `http://192.168.0.101:8090/` in their browser.
4. Create the room using that LAN address, then share the generated invite link. A `localhost` link points to the recipient's own computer.

The server binds to `0.0.0.0`. If Windows Firewall prompts, allow Java for your private network. All players must be able to reach the same port. Clipboard access can be restricted on non-HTTPS LAN pages; the invite field is selectable for manual copying.

## Controls and match lifecycle

| Input | Action |
| --- | --- |
| W / A / S / D | Move (arrow keys also work) |
| Mouse | Aim |
| Hold left mouse button | Shoot continuously |
| F3 | Toggle diagnostics |

During a match, the arena fills the entire browser viewport with the page header and footer hidden. The 1920 × 1080 world scales independently to the window's width and height, without black bars or cropping; mouse aiming maps through the same canvas dimensions. The boss HUD consists only of its name, numerical health and health bar, floating over the arena without a panel, background or match timer. The bottom HUD shows player health and the music volume slider. Non-interactive HUD elements let aiming and shooting pass through to the canvas. Match duration is shown on the results screen. Leave room is available in the lobby and on the results screen. Returning to the lobby restores the normal page layout. Players start 400 units from the boss, with full health. Movement is normalized diagonally and constrained to the arena. Focus loss immediately sends neutral input; the server also clears input after 500 ms without updates.

Player health uses the same hearts in the HUD and above each fly. One HP fills half a heart, with up to five hearts including empty slots. A configured maximum above 10 HP switches to one heart and current/maximum numbers, such as `12.0/14.0 HP`; this mode remains active when current health drops below 10. Heart sprites share one cached atlas and update only when health changes. All HP settings, damage and health mutations round to one decimal. Boss health retains its numeric value and bar.

Each player chooses a class in the lobby or on the defeat screen before restarting. Choices persist between rounds; only one connected player can select Cryofly. Read the passive and both ability descriptions in the class picker. Press **Q**/**E**, or click their icons in the bottom ability panel, to cast immediately. Cursor-targeted skills use the last position aimed at in the arena. The panel shows cooldowns, active durations and passive stacks; hover or focus a slot for its description.

| Class | Passive | Q | E |
| --- | --- | --- | --- |
| Ace Fly | Inertia: each vulnerable-boss hit grants +8% fire rate and +4% damage, up to 10 stacks. Expire after 1.5 s without hits; dash adds and refreshes a stack. | Afterburner: 4 s of ×1.6 movement, half dash cost and +50% stamina regeneration. Cooldown 12 s. | Overload: ×3 fire rate with 10 pinned stacks for 4 s. Hits add 0.2 s, capped at 8 s from activation. Cooldown 20 s. |
| Broodmother | Start with one mini fly; gain one every 3 s without damage, up to three. Actual damage removes one. Companions copy the weapon at half damage. | On Target!: 6 s of a perpendicular aim formation and doubled companion damage. Cooldown 12 s. | Defensive Swarm: three charges per companion for up to 15 s. Companions stop firing and destroy nearby flypaper arrows, one charge each. Requires a companion. Cooldown 40 s. |
| Cryofly | Icy hits add up to 10 Frost stacks per boss, slowing movement and attacks 3% each. Without hits, one stack melts each second. | Icy Mist: radius-155 cursor zone for 6 s, slowing touching bosses 50%. Cooldown 12 s. | Deep Freeze: consume the Frost stacks of the eligible boss closest to the cursor, dealing 1% maximum HP and slowing 10% per stack for 5 s. Ten stacks stop the boss and its attack completely. Requires Frost. Cooldown 25 s. |

Class timers pause during cutscenes and reset each round. Frost, mist and freeze slow each boss independently without changing arrows or turnstiles. Shields intercept flypaper. Modified fire rates retain the 100 shots/s limit per emitter. Deep Freeze targets the vulnerable boss with Frost closest to the cursor.

Red hearts appear at random positions every **3 seconds**, healing **1 HP** when touched. A full-health fly leaves them for teammates. Hearts disappear after **5 seconds**. Upgrades appear every **7–15 seconds** at random positions and expire after 30 seconds. The host can configure the heart interval, minimum/maximum upgrade intervals (.25–600 s) and nuke damage (.1–100% maximum boss HP, default 20%). At most 48 drops remain on the map. Their timers pause in cutscenes. Arena drops show only their icons, without bubbles or text labels.

| Upgrade | Effect |
| --- | --- |
| Acceleration | For the round, projectile damage grows with travelled distance, up to ×2 at the arena edge in its firing direction. |
| Nuke | Falls on the nearest vulnerable boss after .75 s, dealing the configured percentage of maximum HP. Respects boss transitions and invulnerability. |
| Slow Time | For a random 5–7 s, halve enemy projectile/arrow/turnstile flight and each boss's movement/attacks for the team. Player speed and gate rotation stay unchanged; multiplies Frost effects. |
| Revival | Rare; only appears with a dead teammate. Revives one random connected fallen ally at the collector with one full heart (2 HP), full stamina and 1 s protection. Waiting spectators are ineligible. |
| Coffee | Refill stamina immediately and double regeneration for 12 s. |
| Ghost Fly | Ignore all damage for 8 s; flicker while protected. Each owner weapon volley, including companion shots, spends .25 s of the effect. |
| Decoy | Leave a fly copy for 6 s. New directed boss attacks prefer it. On expiry, destroy enemy projectiles, arrow shafts and turnstile bars within 220 units. |
| Last Chance | For the round, damage scales from ×1 at full health toward ×3 near zero. Glow red at one full heart (2 HP) or less. |
| Rewind | Store one lethal-hit rescue: restore position/HP from 3 s ago, or the earliest available moment, with 1 s protection and a six-position trail. |

Timed upgrades refresh when collected again; permanent round effects and the single Rewind charge do not stack. Different upgrades combine. All upgrades reset next round. Read **Hearts & upgrades** in the settings or focus active effect icons with Tab for details. The effect HUD lets aiming and shooting pass through.

Cyan player shots hit the first boss in their path. Arena hazards vary with the phase. There is no friendly fire, projectile collision, or contact damage from boss bodies. Dead players spectate.

Timur chooses the closest living connected fly to his mouth and stands still for the whole attack. A named blinking marker follows that fly during a 0.6-second warning, then turns solid red and locks to the strike point for the last 0.18 seconds. The tongue extends in 0.1 seconds by default, follows the chosen fly for 0.65 seconds at 480 units per second by default, independently of player movement speed, then retracts harmlessly in 0.25 seconds. The shaft and tip can damage each fly once per attack, including during extension. Dead or disconnected targets cancel the attack into retraction. Phase boundaries are quantized to the 60 Hz simulation.

Press Shift to dash for 0.5 seconds in the current movement direction, or toward the mouse when stationary. The direction locks at the press. Dash speed defaults to 800 units/second. Players are immune to all damage during the dash and for 0.5 seconds afterwards, including at arena boundaries. Each press costs 50 of the default 200 stamina; stamina regenerates continuously at 10/second, up to the maximum. Holding Shift does not repeat the dash, and insufficient stamina rejects the press. The host can configure maximum stamina, dash cost, regeneration (including zero) and dash speed. A cost above maximum stamina disables dashing. The green HUD bar shows authoritative stamina. Cutscenes pause dash, immunity and regeneration; each round resets stamina to full.

Timur pursues the nearest fly during the tongue cooldown. The cooldown runs at the start of every round and again after each full retraction. Timur keeps the same target during an attack.

When Timur first reaches 50% HP or less, a three-second cutscene introduces Bruno. Timur stays put, writes with a pen and certificate, and shatters shots that hit him. Bruno takes over the boss health bar, moves horizontally near the top of the arena and lets flies pass through his body. A lethal opening shot still triggers this phase.

Bruno moves to the center and warns the closest living fly for 0.6 seconds. He fires red beams from both eyes to the edge of the arena for three seconds. The warning follows the marked fly for the first 0.42 seconds, then locks to its sampled position for the final 0.18 seconds with a solid crosshair and LOCKED label. Both eyes begin firing directly at that locked point, then track the same fly at 300 units/second by default (host-configurable). If the target is lost, the last warning point or beam directions remain unchanged. Either beam can deal one HP on contact, with a half-second interval between hits on each fly. Brief crossings count as contact. During the five-second cooldown Bruno moves along the top lane and immediately reverses at either end. He then returns to the center to repeat the attack.

Bruno's first defeat starts a four-second cutscene and clears arrows and shots. Timur then fights at his remaining HP with a 0.5-second tongue cooldown. Rotating turnstiles replace the arrows and enter from the arena edges at their configured speed and interval. They complete one rotation every four seconds. The hollow center is safe. Each post and the crossbar can damage flies, with one hit per turnstile per fly. Dash grants immunity.

When Timur reaches zero HP in the turnstile fight, combat pauses for four seconds. The remaining turnstiles spin and shrink as Timur draws them into his mouth. His HP recovers linearly to full, even when the arena is empty. Bruno revives at full HP above the center for a three-second cutscene. Movement, firing, abilities and damage pause in all cutscenes while background music keeps playing.

Timur and Bruno attack together in the final fight. Timur uses the normal configured tongue cooldown and sends arrows at the final configured speed and interval from the start. Both bosses have their own health bars and are vulnerable. Defeated bosses stop blocking shots. The round ends in victory after both bosses are defeated.

Background arrows enter from outside a random compatible edge, in one of eight compass directions, without targeting players. Birth lanes avoid nearby living flies and their immediate approach corridor. Each arrow flies straight at its own constant speed, pierces players and deals damage only once to each fly. Swept shaft collision accounts for the arrow's full length and player movement. The default stream ramps from a 0.42-second interval and speed 450 to a 0.16-second interval and speed 900 over 120 seconds, using cubic ease-out and ±10% jitter capped at the configured final intensity. Existing arrows keep their birth speed.

When any part of an arrow touches Timur's upright body rectangle, its head curves toward his mouth at the same speed and its tail follows. Timur opens his mouth before predicted contact and holds it open while swallowing the entire tail. Arrows do not damage him. Queen shields and decoy explosions can clear arrows; otherwise uncaught arrows disappear only after their full tail leaves the arena. Match end, restart and lobby transitions clear the stream.

The room transitions through `LOBBY → PLAYING → VICTORY / DEFEAT`. Only the host can edit settings, start, restart, or return to the lobby. Settings are locked while playing. Results include the settings in an expandable panel. **Fly again** resets the match in the same room, and **Back to lobby** allows the squad to regroup. If the host disconnects, the next connected player becomes host. Empty rooms are deleted.

You can join by invite as long as the room has a free place. Joining during a match opens the live arena in spectator mode and reserves one of the eight places. Joining during results opens the outcome and duration. All connected members play when the host starts the next round. Refreshing disconnects your current player and lets you rejoin as a new member.

## Settings

Every player uses the same player settings. Changes are applied when a numeric field loses focus or Enter is pressed, and validated again on the server.

| Parameter | Player default | Boss default | Allowed player / boss range |
| --- | ---: | ---: | --- |
| Max HP | 10 | 150 | 1–1,000,000 / 1–10,000,000 |
| Projectile damage | 1 | — | 1–100,000 / — |
| Shots per second | 2 | — | 1–100 / — |
| Movement units per second | 400 | 150 | 1–1000 / 0–500 |
| Projectile units per second | 500 | — | 1–3000 / — |
| Tongue damage (HP) | — | 1 | — / 1–100,000 |
| Tongue cooldown seconds | — | 3 | — / 0–60 |
| Tongue lunge duration seconds (lower is faster) | — | 0.1 | — / 0.05–2 |
| Tongue chase units per second (independent of player speed) | — | 480 | — / 1–5000 |

| Bruno parameter | Default | Allowed range |
| --- | ---: | --- |
| Max HP | 150 | 1–10,000,000 |
| Laser tracking speed (units/second) | 300 | 1–5000 |

| Arrow rain parameter | Default | Allowed range |
| --- | ---: | --- |
| Start interval (seconds) | 0.42 | 0.04–10 |
| Final interval (seconds) | 0.16 | 0.04–start interval |
| Start speed (units/second) | 450 | 50–3000 |
| Final speed (units/second) | 900 | start speed–3000 |
| Ramp duration (seconds; 0 starts at final intensity) | 120 | 0–600 |
| Damage per arrow per fly (HP) | 1 | 1–100,000 |

| Turnstile parameter | Default | Allowed range |
| --- | ---: | --- |
| Spawn interval (seconds) | 0.65 | 0.04–10 |
| Travel speed (units/second) | 450 | 50–3000 |
| Damage per turnstile per fly (HP) | 1 | 1–100,000 |

## Architecture and synchronization

`backend/src/main/java/game/Engine.java` contains the deterministic-step combat simulation and room rules. `GameServer.java` owns connections, rooms, commands and broadcasts. The single simulation thread owns all mutable game state; Netty threads enqueue bounded commands. The loop uses a monotonic-clock accumulator, a 60 Hz fixed timestep, and bounded catch-up. Overload slows simulated time instead of permitting an unbounded catch-up spiral.

The client uses React for menus/HUD, Zustand for shared UI state, PixiJS v8/WebGL for the arena, and native WebSocket. Actors are sent at 20 Hz and remote players interpolate across snapshots. The local fly predicts movement immediately, then smoothly corrects toward authoritative positions with a bounded latency estimate. Prediction never determines hits or damage.

Lobby/control messages use JSON. Combat frames are little-endian binary deltas with actor snapshots, tongue state, projectile creations and removals, confirmed impact events and arrow-rain deltas. The frame continues with Bruno and motion-clock state, then class timers, Frost and projectile styles. The encounter section carries phase and phase time, active and update counts, 32-byte turnstile upserts and removed IDs. Free arrows and turnstiles send their starting state once and clients extrapolate from the motion clock. Captured arrows and absorbed turnstiles update at 20 Hz and interpolate between samples. The motion tick pauses during cutscenes while the network tick continues. Clients consume each impact once, including the lethal hit.

For a late join, the server sends room data and a one-time binary snapshot of the current actors, projectiles, arrows and turnstiles using the same record layout. Only the joining client receives this snapshot. TCP/WebSocket ordering preserves subsequent deltas. Every restart has a new epoch, and stale frames and input are rejected. Only living participants in the current round can move and fire. Input sequences remain monotonic on the client across direct restarts.

Projectile objects and Pixi sprites are pooled. Removal is swap-and-pop. Swept segment/circle collision prevents fast shots from tunneling through targets. At most eight players makes a direct projectile/target collision loop simpler than a spatial index. Match end clears projectiles while retaining the final impact delta until transmission. Sprite pools, subscriptions, timers, listeners and WebGL contexts are released when leaving the arena; shared PNG/SVG assets and the energy atlas remain cached for later matches.

Load protection includes a shared cap of 10,000 active projectiles and hazards per room, a 12-second player-projectile lifetime, at most 128 arrows or turnstiles, 64 rooms, 128 connections, an 8192-command queue, 150 inbound messages/second/connection, a 4096-byte limit on inbound application messages, a 32-message outbound queue, 15-second join timeout and 20-second inactivity timeout. Slow clients are disconnected instead of buffering indefinitely. The game uses same-host WebSocket Origin validation; room codes provide private invitations, not authenticated identity.

## Graphics

Player attacks use the supplied energy-shot reference: blue/cyan teardrop bolts with pale cores, a 170 ms charge with an 80 ms ramp, 140 ms recoil, and a 400 ms impact with an expanding ring, ten radial shards and floating actual damage. Flight follows the configured authoritative velocity; cosmetic charge overlaps firing so the effect adds no gameplay delay. Timur's brief torso flash and damped shake compose with Idle, Waddle and the tongue attack without changing his mouth origin or hitbox.

Rain uses the supplied north-facing `assets/flypaper.svg`, cached across arena remounts. The image is displayed at 80 × 120 logical units including transparent margins (about 52 units of visible width), slightly longer and narrower than the player. Straight arrows use one sprite. Bending uses a pooled 18-vertex textured strip with fixed UVs/indices, updated in place from nine authoritative centerline nodes without per-frame allocation or tessellation. Each renderer owns and releases its mesh buffers, while sharing the texture. `frontend/tests/rain.html` checks saturated pool reuse and texture survival.

`CombatVfx` accepts charge/ramp/recoil/impact durations, recoil distance/angle, overall scale, particle count, pool limits and a damage-number toggle. `EnergyTextures` rasterizes the reference paths, ring frames and numeric glyphs into one cached atlas, shared across arena remounts. Runtime effects change existing sprites' transforms, opacity and texture frames. Muzzle effects coalesce per player, default pools cap at 32 muzzles/96 impacts, and saturation drops decoration without affecting combat. For example, `new CombatVfx({ scale: .8, impactDuration: .5, maxImpacts: 64, damageNumbers: false })` customizes a renderer without changing server settings.

Players use the supplied `assets/fly/fly_body.svg` and `fly_wing.svg`, loaded once and retained across arena remounts. Each fly is a container with exactly three sprites: the body and two mirrored wings pivoting at the reference attachment points. Flight preserves the reference's six wing cycles per second and sinusoidal bob. The fly faces mouse aim immediately, independently of WASD movement; remote flies use their authoritative aim angle. The visual body is about 82 logical units tall, without changing the player's authoritative collision radius. Bob, recoil and tongue-hit kick affect only the visual container; energy charges follow that visual offset. No fly geometry is redrawn per frame. `frontend/tests/fly.html` is a development-only animation, hinge, VFX and shared-texture verification harness.

`frontend/public/assets/projectile.png` and the legacy `player.png` are procedural sprites generated by `scripts/generate-assets.ps1`; the projectile PNG retains its runtime fallback. Timur uses the supplied `assets/timur/character_idle.svg` and `character_attack.svg` as cached Pixi textures. His tongue is drawn with `PIXI.Graphics`, preserving the reference curve, pink fill, dark outline and golden hit sparks in every direction. Waddle uses a foot pivot, ±5° sway, a 10-unit hop at reference scale and a 400 ms cycle at 100 movement units per second; its frequency follows movement speed and it eases out on stopping. The attack takes over during its warning and keeps the mouth stationary during the dangerous phases. No frame animation or extra animation library is used. The original Timur HTML/SVG references remain in `timur/`. To regenerate the PNG assets on Windows:

```powershell
.\scripts\generate-assets.ps1
```

The interface uses locally drawn SVG artwork and CSS. Optional Google Fonts fall back to system fonts when unavailable; gameplay works without that request.

## Automated tests

```powershell
.\gradlew.bat :backend:test
npm --prefix frontend test

# Requires the running server at http://localhost:8090.
npm --prefix frontend run test:integration
```

The suite covers nickname/capacity rules, host migration and permissions, spawn layout, settings bounds, normalized movement, input timeout, stale epochs/sequences, arena bounds, swept collision, team damage, death, target selection, victory/defeat, lifetime/cap, 100 restarts with projectile reuse, binary decoding and input normalization. Real WebSocket integration tests cover eight players, invite errors, locked settings, authoritative movement, three shared victories, restart cleanup, host migration, defeat and room deletion. They also verify late-join snapshots, entry during results and participation in the next round. Set `GAME_URL` to test another server.

Energy tests additionally cover timing boundaries, bounded pool reuse, ownership/birth metadata, swept surface impacts, actual/lethal damage, one-time delivery and restart cleanup. With Vite running, `/tests/energy.html` provides a reference-timing scrubber and a saturation/reuse check using the production VFX implementation; it is excluded from production builds.

## Performance tests

```powershell
# Pure simulation, 10,000 active projectiles, including binary encoding.
.\gradlew.bat :backend:benchmark

# Eight real WebSocket connections; server must already be running.
npm --prefix frontend run test:load
```

`LOAD_SECONDS` changes the network test duration (default 30 seconds). The benchmark fails if P99 simulation time exceeds the 16.667 ms budget. The network test additionally requires at least 58 ticks/second and a match that remains active. Measured results, methodology and limitations are in [docs/PERFORMANCE.md](docs/PERFORMANCE.md), with raw reports alongside it.

For the renderer stress test, run Vite and open `http://localhost:5173/tests/render.html` in the foreground. It mounts the production Arena with eight actors and 10,000 moving projectiles, warms up for five seconds, then reports 20 seconds of animation-frame measurements. This development-only harness is excluded from the production build.

## Deployment

The Docker deployment includes Caddy for HTTPS, automatic certificate issuance/renewal, HTTP-to-HTTPS redirects and WebSocket proxying. The game is reachable only through Caddy; its internal port 8090 is not published publicly. Caddy preserves the public Host header so the game's WebSocket Origin validation continues to work.

A Docker Compose deployment requires Git, Docker Engine with the Compose plugin (including `up --wait` and `--wait-timeout` support), access to the repository, and permission to run Docker. Java, Node.js and Gradle are installed inside the build images.

Clone the repository once, check out the deployment branch and configure its upstream. From the checkout:

```sh
./build.sh
```

The script creates `.env` from `.env.example` on first use and detects an IPv4 address for `PUBLIC_HOST` if it is empty. Set the actual public hostname or address in the ignored `.env` file when automatic detection is unsuitable. Allow inbound TCP ports 80 and 443, and optionally UDP 443 for HTTP/3. Both TCP ports must be free and reachable for certificate issuance. Share room links created using the configured HTTPS address.

To use a domain, configure its DNS, set `PUBLIC_HOST=your-domain.example`, and rerun the script. This deployment requests a publicly trusted Let's Encrypt certificate using the [shortlived ACME profile](https://letsencrypt.org/docs/profiles/), which also supports public IP addresses. Caddy renews it automatically; no browser certificate bypass or custom trust store is required. Private IP addresses and localhost cannot use this public certificate configuration.

For every subsequent deployment, run the same command from any directory:

```sh
/path/to/last-fly-standing/build.sh
```

The script changes into its own checkout, **first runs `git pull --ff-only`**, creates `.env` if needed, validates Docker/Compose and Caddy configuration, builds the new game image, runs the client and server unit tests during the image build, and starts both containers. npm and Gradle download caches persist between builds. It waits for healthy containers, reloads Caddy's configuration, then checks `/api/health` and the homepage over the configured HTTPS address with normal certificate verification. Certificate issuance is retried for up to three minutes before the deployment is considered failed. Success prints the playable HTTPS URL.

A failed pull, configuration check, test or build stops deployment before the running container is replaced. A diverged branch must be resolved manually; the script does not reset, stash or overwrite local changes. If a replacement fails its health check, the script attempts to restore the previous running image, retaining the `last-fly-standing:rollback` tag. Deployment still exits with an error so the failure is visible. This restores the application image, not in-memory rooms or earlier Compose configuration.

The game container runs as a non-root user. Both services restart automatically unless explicitly stopped and rotate their logs. Caddy's `caddy_data` and `caddy_config` Docker volumes persist its certificate keys and account/configuration state. Keep these volumes across deployments; do not use `docker compose down --volumes` for a routine update. There is no game database or persistent room storage. **Replacing the game container disconnects players and deletes all in-memory rooms**, so deploy between matches. The game runtime memory limit is 1 GiB and Caddy's is 256 MiB; image builds can require more memory.

```sh
docker compose ps
docker compose logs --follow --tail 100 game
docker compose logs --follow --tail 100 caddy
docker compose down
```

The Caddy configuration lives in `deploy/caddy/Caddyfile`. Its directory is mounted into the container so subsequent Git updates become visible to `caddy reload`. Use one game container/replica because rooms live in process memory.

To build and launch without Compose:

```sh
docker build -t last-fly-standing .
docker run --rm -p 8090:8090 last-fly-standing
```

See [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for environment-independent container instructions. Keep real addresses, access details and operational reports out of project documentation.

## Known limits

- Rooms are held in memory on a single server and disappear on server restart. Rejoining with an invite creates a new room member.
- Performance reports describe one room on this machine, not a capacity guarantee for 64 simultaneously busy rooms. The 10,000-projectile stress case is synthetic and separate from the real eight-client shooting test.
- Browser gameplay and 10,000-projectile rendering have been checked in embedded Chromium. Other browsers, real remote computers and impaired WAN connections have not been benchmarked here. The renderer stress run included an isolated 319 ms frame stall; see the performance report.
- A keyboard and mouse are required; touch controls are outside the MVP.
- Timur currently has one attack: the directed tongue warning, lunge, short chase and harmless retraction described above.
