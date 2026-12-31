# Architecture

Owns subsystem boundaries, clocks, settings and resource budgets. [Networking](networking.md) owns wire layout; [rendering](rendering.md) owns Pixi resources. Launch/build commands belong to [README](../README.md), deployment to [the operations guide](../docs/DEPLOYMENT.md).

## Runtime model

The backend is a single Java process using Spring WebFlux/Reactor Netty and raw WebSocket. One simulation thread owns mutable rooms/game state. Netty callbacks enqueue bounded commands; never mutate simulation state from network threads. Rooms and simulation remain in memory. [Authentication](authentication.md) persists accounts/profiles/sessions in local SQLite; bounded I/O executors never block the game loop or Netty event loops.

The monotonic-clock accumulator advances a 60 Hz fixed-step simulation with bounded catch-up. Overload slows simulated time instead of creating an unbounded catch-up spiral. `GAME_TEST_TIME_SCALE` multiplies the simulation clock for test fixtures. It defaults to 1, and startup rejects any other value unless the public origin is loopback HTTP. Wall-clock timers such as input staleness, heartbeats and fishing timing are not scaled. Actor/delta broadcasts normally run at 20 Hz, with immediate state-transition broadcasts. Client input is approximately 30 Hz. Simulation and paused motion-clock semantics belong to [game loop](game-loop.md#clocks-and-cutscenes).

React owns menus/HUD, Zustand owns UI/connection state, and a mutable render state avoids React reconciliation for every projectile update. PixiJS owns the arena. The client interpolates remote actors, extrapolates projectile flight and predicts local movement with authoritative reconciliation; it never decides gameplay outcomes. With the bounded [room roster](multiplayer.md#membership-and-host), direct projectile/target loops are simpler than a spatial index.

## Source map

| Boundary | Implementation |
| --- | --- |
| Team defense rooms | [Tower Defense](tower-defense.md) uses the same fixed-step loop and socket service with its own simulation, protocol and Pixi view. The encounter, settings and combat registry contracts apply to Classic. |
| Startup and socket service | [Application.java](../backend/src/main/java/game/Application.java), [GameServer.java](../backend/src/main/java/game/GameServer.java) |
| Optional room bot | [Telegram room bot](telegram-bot.md) owns long polling and chat messages in the same process. |
| OIDC, profiles, sessions and migrations | [Authentication ownership](authentication.md#socket-lifecycle-and-ownership) |
| Encounter registry factories, room-owned fight state and wave sequencing | [BossEncounter.java](../backend/src/main/java/game/BossEncounter.java), [Encounters.java](../backend/src/main/java/game/Encounters.java), [Waves.java](../backend/src/main/java/game/Waves.java); ownership and extension contract in [waves](waves.md#adding-a-boss) |
| Room rules, fixed steps, damage, encoding | [Engine.java](../backend/src/main/java/game/Engine.java) |
| Combat target identities, geometry, effects and life-bound damage | [CombatTarget.java](../backend/src/main/java/game/CombatTarget.java), [CombatTargets.java](../backend/src/main/java/game/CombatTargets.java); [shared contract](combat-targets.md) |
| In-memory current-match results | [MatchStatistics.java](../backend/src/main/java/game/MatchStatistics.java); counting and lifecycle in [game loop](game-loop.md#match-statistics) |
| Persistent account counters and match-end batches | [Player statistics](player-statistics.md); the existing account database worker owns SQLite writes. |
| Persistent achievements and arsenal loadouts | [Meta progression](meta-progression.md); fixed match counters share the statistics batch/transaction and database worker. |
| Canonical parameters, generated defaults/types/bounds and atomic validation | [Content settings](content-settings.md), [SettingsPatch.java](../backend/src/main/java/game/SettingsPatch.java) |
| Timur's body, phases, tongue/kick, Bruno and rain/gates | [TimurEncounter.java](../backend/src/main/java/game/TimurEncounter.java), [Bruno.java](../backend/src/main/java/game/Bruno.java) |
| Kirill's body, phases and encounter hazards | [KirillEncounter.java](../backend/src/main/java/game/KirillEncounter.java), [Kirill.java](../backend/src/main/java/game/Kirill.java), [KirillHazards.java](../backend/src/main/java/game/KirillHazards.java) |
| IT Mentor/Alexander phases, bodies and attacks | [MentorEncounter.java](../backend/src/main/java/game/MentorEncounter.java), [MentorTorpedoes.java](../backend/src/main/java/game/MentorTorpedoes.java), [MentorEyes.java](../backend/src/main/java/game/MentorEyes.java); mechanics in [IT Mentor](mentor.md) |
| Class registry/dispatch, per-player kits and boss time scaling | [Classes.java](../backend/src/main/java/game/Classes.java), [ClassDefinition.java](../backend/src/main/java/game/ClassDefinition.java), [FlyClass.java](../backend/src/main/java/game/FlyClass.java); individual implementations and extension contract in [classes](classes.md#implementation-and-extension-contract) |
| Projectile birth definitions and stable style IDs | [Projectiles.java](../backend/src/main/java/game/Projectiles.java); behavior in [combat](combat.md#shooting-and-projectile-lifetime), client presentation registry in [rendering](rendering.md#energy-ice-and-slime) |
| Between-wave choices and fixed-size attempt progression | [Upgrades.java](../backend/src/main/java/game/Upgrades.java); [upgrade contract](upgrades.md) |
| Drops, buffs, history, decoy targets, nukes | [Pickups.java](../backend/src/main/java/game/Pickups.java) |
| Hazard interaction dispatch, ownership and sparse deltas | [ArenaHazards.java](../backend/src/main/java/game/ArenaHazards.java), [ArrowRain.java](../backend/src/main/java/game/ArrowRain.java), [Turnstiles.java](../backend/src/main/java/game/Turnstiles.java); extension and removal contract in [hazards](hazards.md#shared-hazard-interactions) |
| Entry/lobby/settings/match/results | [main.tsx](../frontend/src/main.tsx), [style.css](../frontend/src/style.css), [Art.tsx](../frontend/src/Art.tsx) |
| Socket, shared types, mutable world and event queues | [store.ts](../frontend/src/store.ts) |
| Predecoded spatial audio, bounded voices and queue | [sfx.mjs](../frontend/src/sfx.mjs), [soundCatalog.mjs](../frontend/src/soundCatalog.mjs), [gameSoundEvents.mjs](../frontend/src/gameSoundEvents.mjs), [gameSounds.ts](../frontend/src/gameSounds.ts); [audio contract](ui.md#sound-effects) |
| Binary decoder and shared input math | [protocol.mjs](../frontend/src/protocol.mjs) |
| Pixi lifecycle, input, prediction/interpolation | [Arena.tsx](../frontend/src/Arena.tsx); concrete presentation dispatch in the [view registries](rendering.md#view-registries) |
| Subsystem views, art and texture ownership | [Rendering source map](rendering.md) |
| Tests and development harnesses | [Verification](verification.md) |

## Settings contract

Canonical modules under [content/settings](../content/settings) own defaults, types, bounds, rounding and repeated UI fields; [content settings](content-settings.md) owns generation and extension. Generated records and `SettingsPatch` enforce server authority, including integer and coupled constraints. Every player starts with the same shared player settings; personal [card upgrades](upgrades.md) compose without changing those room settings; the room-level [class balance](classes.md#room-balance) then applies to their selected kit. Validate coupled fields: final rain cannot be slower/less frequent than its start, and upgrade minimum interval cannot exceed maximum. Preserve absolute `tongueChaseSpeed` rather than the obsolete speed multiplier.

When changing settings, inspect canonical definitions, generated output, test clients and dependent mechanics. `GameServer.readSettings` delegates atomic numeric merging to `SettingsPatch`. Kirill timings/radii (other than his editable speed, course objects and boost) and turnstile spawn/speed/base damage/growth are fixed by canonical definitions. Their read-only values remain in room JSON for presentation and compatibility; a settings patch that changes them is rejected. [Wave scaling](waves.md#hp-and-damage-scaling) owns effective combat-value calculation; editable settings always remain base values. See [networking](networking.md#transport-and-control-messages) for patch semantics. Gameplay-specific sampling rules belong to the relevant specification.

## Resource bounds

| Resource | Contract |
| --- | --- |
| Active projectiles and hazards | Shared 10,000 cap per room; individual hazard limits belong to [hazards](hazards.md#bounds-and-lifecycle). |
| Player projectile lifetime | 12 seconds, with arena-boundary expiry. |
| Drops / bombs / Rewind history | Bounded independently under [items](items.md). |
| Rooms / connections | 64 rooms including [reserved codes](telegram-bot.md#ownership-and-limits), 128 connections. |
| Command queue / work per pulse | 8,192 queued commands; at most 2,048 drained per pulse. |
| Incoming application messages | 150 per second per connection. Messages are limited to 4,096 bytes except for an admin’s [Tower Defense save](tower-defense.md#saved-balance), which allows 48 KiB. |
| Outgoing queue | 32 messages per connection; disconnect a slow peer rather than buffering indefinitely. |
| Connection timeouts | 15 seconds to join; 20 seconds of inactivity. |
| Client combat-event queues | 2,048 shots/boss impacts per kind; 256 player hits. Drain once per render, clear on lifecycle resets. |
| Pending player-hit decoration | `Engine.PLAYER_HIT_LIMIT` events per broadcast; saturation drops decoration without changing damage. |

Keep pooling, swap-and-pop removal and sparse updates. Objects referenced by pending deltas stay retired until encoding completes; snapshots must not consume those deltas. Arena-owned buffers, sprites, listeners/subscriptions/timers and WebGL contexts must be released on teardown, while shared textures survive remounts. Details belong to [networking](networking.md#join-and-delta-lifecycle) and [rendering](rendering.md#ownership-and-cleanup).
