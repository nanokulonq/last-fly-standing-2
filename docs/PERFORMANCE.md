# Historical verification and performance report

Historical measurements from **2026-11-29** for the implementation and workloads described below. They are not a verification report for the current checkout or a capacity guarantee. Some tested behavior has since changed, including late joining and boss attacks; current contracts belong to [specs/](../specs/README.md), and current check selection to [verification](../specs/verification.md). Adjacent raw output files can be overwritten by later runs; inspect their workload before comparing them with these historical tables.

## Automated checks

| Check | Result |
| --- | --- |
| Java mechanics / room rules | 15 JUnit tests passed |
| Client binary protocol / input | 3 Node tests passed |
| Real multiplayer integration | 21 assertions passed |
| TypeScript and Vite production build | Passed |
| Java 25 runnable JAR | Built and launched |
| PNG assets in runnable JAR | All three verified |

Integration used eight independent real WebSocket connections. It checked room creation, synchronized rosters/settings, host permissions, capacity and missing-room errors, rejecting active-match joins, locked settings, authoritative movement, three victories with shared epochs, zero shots after match end, back to lobby, host migration, defeat and deleting an empty room.

Browser verification covered two connected tabs, host-only controls, input, shooting and boss damage, player health, F3 diagnostics, defeat, settings changes on results, victory after a restart, returning to the lobby, and creating a new WebGL arena afterward. No browser console errors were observed. Ordinary two-player gameplay reported approximately 144 FPS on this display.

## Simulation stress: sustained 10,000 projectiles

Command: `gradlew.bat :backend:benchmark`.

This unpaced benchmark simulates 20 seconds of warmup and 120 measured seconds (7200 measured steps). Eight players are configured at 100 shots/s and the boss at 1000 shots/s. It backfills projectiles to maintain a full 10,000-projectile workload, including low-speed projectiles that remain alive long enough to exercise the cap. This is deliberately synthetic: backfilling can suppress ordinary shots when the cap is full. It measures the actual collision loops, movement, removals, pooling and binary encoding every third tick, without transport or rendering.

| Metric | Measured |
| --- | ---: |
| Active projectile peak | 10,000 |
| Mean tick, including scheduled encoding | 0.358 ms |
| P95 tick | 0.500 ms |
| P99 tick | 0.626 ms |
| Maximum tick | 1.203 ms |
| Steps exceeding 16.667 ms | 0 |
| Encoded payload per client | 28.4 KiB/s |
| Encoded payload for eight clients | 227.6 KiB/s |

After the stress run, 100 additional full-cap restarts reused the same projectile objects: **19,861 allocated before and 19,861 after**, with no additional projectile allocation. Objects pending retirement stay out of the pool until delta encoding completes, so total pooled/retired allocation can exceed the active cap. This is bounded reuse, not a measurement of total process heap. JVM and browser-wide retained heap across very long sessions have not been profiled.

Raw output: [benchmark-simulation.txt](benchmark-simulation.txt).

## Real transport: eight clients firing at maximum rates

Command: `npm --prefix frontend run test:load`, with the Java server already running.

Eight independent WebSocket connections join the same room. Each holds fire at 100 shots/s, while the boss fires at 1000 shots/s. The boss is stationary; player shots face outward to keep a substantial number in flight. Projectile speeds are 100 units/s, HP is raised, and damage is 1 so the match remains active throughout the 30-second test. The server still performs the real collision and damage logic. There is no projectile backfill in this scenario.

| Metric | Measured |
| --- | ---: |
| Duration | 30.014 s |
| Actual simulation rate | 59.87 Hz |
| Snapshot rate | 19.99 Hz |
| Observed new projectiles | 1798.37 / second |
| Active projectile peak | 5836 |
| Mean simulation tick | 0.386 ms |
| P95 simulation tick | 0.607 ms |
| P99 simulation tick | 0.692 ms |
| Maximum sampled simulation tick | 0.890 ms |
| Incoming payload per client | 55.02–55.07 KiB/s |
| Aggregate payload to eight clients | 440.35 KiB/s |
| Final match state | PLAYING |

Tick duration here is sampled from snapshots and excludes delta serialization and Netty work; the simulation stress benchmark above includes encoding. Traffic counts application payload bytes, excluding TCP/WebSocket framing. The tick-rate sample is taken on the client's input timer and can end slightly before the final network frame. Input delivery is best-effort around 30 Hz; held firing is scheduled by the authoritative 60 Hz simulation.

Raw output: [benchmark-network.json](benchmark-network.json).

## Rendering: 10,000 moving projectile sprites

Open `http://localhost:5173/tests/render.html` with Vite running. The development-only harness mounts the **same production Arena component**, uses all three PNG assets, eight named actors with health bars, the boss, and 10,000 moving projectile sprites. It supplies synthetic client state without a server, waits five seconds, then measures 20 seconds of requestAnimationFrame intervals in the foreground. The internal render resolution is 1920 × 1080; the observed CSS canvas width was 1067 px.

| Metric | Measured |
| --- | ---: |
| Moving projectiles | 10,000 |
| Measured frames | 2756 |
| Mean FPS | 137.76 |
| Mean frame time | 7.259 ms |
| P95 frame time | 7.10 ms |
| P99 frame time | 13.90 ms |
| Maximum frame time | 319.30 ms |

The renderer maintained a P99 below the 16.667 ms / 60 FPS budget on this machine, but **the run did include an isolated 319 ms stall**. Background development/build activity and browser scheduling were not isolated. This result does not establish stall-free play or a 60 FPS minimum. The harness isolates rendering from live network decoding and server load; the three separate tests must not be represented as a single eight-browser end-to-end 10,000-projectile run.

Raw output: [benchmark-renderer.json](benchmark-renderer.json).

## Scope and remaining verification limits

- The simulation and transport performance budgets passed. The renderer's average and P99 passed the 60 FPS budget, with the maximum-frame exception described above.
- Maximum intensity was measured for one room. Multiple simultaneously saturated rooms were not benchmarked.
- Real LAN clients on different computers, Firefox/Safari, latency/loss shaping, mobile devices and long-duration heap behavior have not been measured here.
- Results depend on hardware, power settings, foreground/background scheduling, browser graphics acceleration and other running applications.
