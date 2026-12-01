# Verification guide

Use checks appropriate to the affected contracts, adding meaningful regression coverage where necessary. This is a map of verification tools, not a record of completed runs or a claim that the current checkout passes. Global completion/reporting rules and commands are in [AGENTS.md](../AGENTS.md#commands-and-verification).

## Automated suites

| Area | Relevant checks |
| --- | --- |
| Wave balance | [WaveScalingTest](../backend/src/test/java/game/WaveScalingTest.java) covers independent boss/attack scaling, compounded growth, rounding, saturation, custom damage, healing/revival and percentage attacks, settings validation/patch preservation and new-match reset. |
| Endless waves | [WavesTest](../backend/src/test/java/game/WavesTest.java) covers 1/2/3/10-boss shuffle cycles, real-boss repetition, recovery, waiting members, upgrades, epochs and new matches. [WaveBroadcastTest](../backend/src/test/java/game/WaveBroadcastTest.java) verifies that an instant clear broadcasts once despite repeated ignored skill commands. [integration.mjs](../frontend/tests/integration.mjs) exercises random cycles, JSON/frame ordering, synchronized recovery/results and restart over real WebSockets. Encounter-specific suites retry room setup until the required random first boss appears; no production selection override exists. |
| Room/lifecycle/input/combat | [EngineTest](../backend/src/test/java/game/EngineTest.java), [integration.mjs](../frontend/tests/integration.mjs), [protocol tests](../frontend/tests/protocol.test.mjs). Includes host permissions/migration, late joins, epochs, bounds, damage, cap/lifetime and pooled restart behavior. |
| Match results | [MatchStatisticsTest](../backend/src/test/java/game/MatchStatisticsTest.java) covers actual boss damage, companion/departed-owner credit, Cryo/nukes, living time, cutscenes, death/revival, waves, roster/reset and identical results broadcasts. [Ranking tests](../frontend/tests/match-results.test.mjs) cover independent ordering, ties and duration formatting; [integration.mjs](../frontend/tests/integration.mjs) checks real-WebSocket results joins, spectators and reset. |
| Timur attacks | [TimurTest](../backend/src/test/java/game/TimurTest.java), [TimurDisplacementTest](../backend/src/test/java/game/TimurDisplacementTest.java), [timur-integration.mjs](../frontend/tests/timur-integration.mjs): timing, target lock/loss, moving-player sweeps, pull/kick displacement, protection, phase eligibility, settings and coexistence. |
| Dash | [DashTest](../backend/src/test/java/game/DashTest.java), [dash-integration.mjs](../frontend/tests/dash-integration.mjs): direction, exact movement/immunity boundaries, damage sources, stamina, held/stale presses, pauses and late snapshots. |
| Energy | [energy tests](../frontend/tests/energy.test.mjs), [energy-integration.mjs](../frontend/tests/energy-integration.mjs): timing, ownership/birth, actual/lethal surface impacts, once-only events and epoch cleanup. |
| Rain | [ArrowRainTest](../backend/src/test/java/game/ArrowRainTest.java), [rain-integration.mjs](../frontend/tests/rain-integration.mjs): safe births, ramp/jitter, shaft sweeps, piercing, tail capture/exit, swallowing and sparse pooled deltas. |
| Bruno and finale | [BrunoTest](../backend/src/test/java/game/BrunoTest.java), [TurnstilesTest](../backend/src/test/java/game/TurnstilesTest.java), [bruno-integration.mjs](../frontend/tests/bruno-integration.mjs): opening laser aim/hits, phase boundaries, gate opening/sweeps, absorption with/without gates, late snapshots, both kill orders and restart. |
| Kirill | [KirillTest](../backend/src/test/java/game/KirillTest.java), [protocol tests](../frontend/tests/protocol.test.mjs) and [kirill-integration.mjs](../frontend/tests/kirill-integration.mjs) and [kirill-question-integration.mjs](../frontend/tests/kirill-question-integration.mjs) cover incoming/reflected question piercing, once-per-fly damage across reflection, pooled hit-history reset, player/boss sweep ordering, protected-player pass-through, fixed encounter settings, body contact and prediction, multi-fly book hits and stun, confirmed player hits alongside Kirill controls/hazards/pickups, ricochet, coconut outcomes, non-consuming late snapshots and restart. |
| Classes | [ClassesTest](../backend/src/test/java/game/ClassesTest.java), [VoltTest](../backend/src/test/java/game/VoltTest.java), [classes-integration.mjs](../frontend/tests/classes-integration.mjs) and [volt-integration.mjs](../frontend/tests/volt-integration.mjs): [ClassSettingsTest](../backend/src/test/java/game/ClassSettingsTest.java) additionally covers custom damage/cooldowns/caps, growth reset/revival, freeze clamping, atomic patches, permissions and fixed encounter parameters. Volt coverage also checks radius-limited hazard cleanup from passive/Q, safe collision traversal, silent coconut removal and snapshot/removal delivery. Class suites cover reservation, timing, growth/shields, partial/full slowing, rounding, departed-owner style, skill-ended waves and lifecycle. |
| Pickups | [PickupsTest](../backend/src/test/java/game/PickupsTest.java), [pickups-integration.mjs](../frontend/tests/pickups-integration.mjs), [pickup tests](../frontend/tests/pickups.test.mjs): cadence/caps/expiry, collection/effects, revival, phase protections, slowing/clearing, settings and snapshots. |
| Pure presentation rules | [fly](../frontend/tests/fly.test.mjs), [health](../frontend/tests/health.test.mjs), [costume](../frontend/tests/timur-costume.test.mjs), [kick motion](../frontend/tests/timur-kick.test.mjs) and [music](../frontend/tests/music.test.mjs) Node tests. |
| Player hit stagger | [hit-stagger tests](../frontend/tests/hit-stagger.test.mjs), [PlayerHitTest](../backend/src/test/java/game/PlayerHitTest.java): direction, bounded repeated hits, settling, frame-rate-independent wing boost, validated multiple events, actual fractional/lethal damage, Rewind, snapshot exclusion and lifecycle reset. |

`npm --prefix frontend test` runs Node test files and `npm --prefix frontend run test:integration` runs the WebSocket suites listed in [package.json](../frontend/package.json). Integration/load require a running application, selected with `GAME_URL`. Backend tests use `./gradlew :backend:test`. Use Gradle's `--tests` filter for individual suites. Build frontend before embedded JAR verification.

## Browser harnesses

Run Vite and open the corresponding `/tests/*.html` page. These development-only pages exercise production components and are excluded from the production build.

| Harness | Purpose |
| --- | --- |
| [energy.html](../frontend/tests/energy.html) | Reference-timing scrubber and VFX pool saturation/reuse. |
| [timur-kick.html](../frontend/tests/timur-kick.html) | Production fixed-angle left/right kick poses, all dirt levels, concurrent tongue alignment and shared crop/source survival through remounts. |
| [fly.html](../frontend/tests/fly.html) | Original and four class skins: three sprites, intrinsic SVG/wing size, mirrored hinges, immediate aim facing, energy/ice attachment, hit-stagger timeline/repeated-hit composition/tint restoration, bounded hit pools, sprite reuse and texture survival through remounts. |
| [rain.html](../frontend/tests/rain.html) | Continuous bends, representation switching, saturated reuse and texture-preserving remounts. |
| [health.html](../frontend/tests/health.html) | HUD/Pixi full, half, odd-maximum, empty, fractional/numeric health; crop cleanup and atlas reuse across remounts. |
| [volt.html](../frontend/tests/volt.html) | Supplied Volt plasma charge/flight/impact, empowered-shot reuse, instant Blink/discharge/Overvoltage previews, stun markers, bounded skill/combat saturation, expiry and shared-atlas remounts. |
| [classes.html](../frontend/tests/classes.html) | Default and maximum companion orbit/line/shield positions and saturated ice pools/shared-atlas remounts. |
| [pickups.html](../frontend/tests/pickups.html) | Icons, decoy anchor, saturated drop/bomb replacement, empty state and shared-texture remounts. |
| [render.html](../frontend/tests/render.html) | Production Arena with synthetic 10,000 moving projectiles; isolated renderer measurements. |

For functionality changes, verify affected flows in the resulting game: entry/invite, host/guest controls, live arena, resizing/narrow HUD, outcome, restart/lobby and exit as applicable. Check console errors and cleanup. Remount/saturation checks complement gameplay checks; neither substitutes for the other.

## Performance evidence

`./gradlew :backend:benchmark` runs the unpaced simulation/encoding stress fixture, including backfilled projectiles and pooled restart checks. `npm --prefix frontend run test:load` runs eight real WebSocket clients; `LOAD_SECONDS` changes duration. The renderer harness measures foreground animation frames after warmup. These are separate scenarios, not a combined eight-browser end-to-end stress run.

Inspect [Benchmark.java](../backend/src/test/java/game/Benchmark.java), [load.mjs](../frontend/tests/load.mjs) and [render.tsx](../frontend/tests/render.tsx) for current workloads/assertions. Synthetic fixtures may inject enemy shots that ordinary bosses do not emit. [Historical results](../docs/PERFORMANCE.md) must not be presented as measurements of new mechanics. Report measurement scope/limits; multiple saturated rooms, real remote clients, loss/latency shaping and long-duration retained heap require distinct evidence.
