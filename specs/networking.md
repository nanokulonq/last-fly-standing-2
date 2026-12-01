# Networking and synchronization

Owns messages, binary layout, delta/event ownership and client synchronization. Encoder: [Engine.java](../backend/src/main/java/game/Engine.java), plus subsystem frame methods. Transport: [GameServer.java](../backend/src/main/java/game/GameServer.java). Decoder/types/lifecycle: [protocol.mjs](../frontend/src/protocol.mjs), [store.ts](../frontend/src/store.ts). [Architecture](architecture.md) owns rates and queue/resource budgets.

## Transport and control messages

Use raw native WebSocket at `/ws`, always from the browser's current origin, with `ws`/`wss` matching page protocol. Require an Origin with the same hostname as the socket handshake URI. The development proxy forwards `/ws` and `/api`; production proxying preserves the public Host header. `/api/health` exposes service health.

Client JSON commands are `create`, `join`, `settings`, `class`, `start`, `lobby`, `input`, `skill` and `ping`. Server JSON messages are `welcome`, `room`, `error` and `pong`. Room JSON carries code, host, state, epoch, elapsed duration, settings, current encounter, wave counter, authoritative `bossMaxHp`/`brunoMaxHp` for that wave and members with class/in-round status. The read-only encounter field is the registered boss ID (currently `TIMUR` or `KIRILL`); `wave` is zero before the first match and counts reached waves afterward. Movement input carries epoch, monotonic sequence, direction, aim, fire and boolean dash state with server-side rising-edge detection. Skills carry epoch, class slot (Q/E) and cursor point. The server enforces authorization and validation.

Room settings include complete `classes`, `kirill`, `damage` and `scaling` objects plus independent base `kirillHp`. A settings command may send a partial top-level object or numeric patches to `classes`, `damage` and `scaling`. Class counts must be whole numbers within the [class balance bounds](classes.md#room-balance). `kirill`, top-level turnstile fields and `scaling.turnstile` are read-only: unchanged values in a full settings payload are accepted; changes reject the whole command. Omitted fields inherit their current values; invalid/unknown fields reject the update atomically. Editable settings remain base values, while the maximum-HP room fields reflect [wave scaling](waves.md#hp-and-damage-scaling). The binary book swing step uses fixed timings supplied in room JSON. The decoder accepts at most 30 passive stacks, 12 companions and 120 shield charges without changing the binary layout; freeze power stays within 0–1.

Room JSON also carries `matchResults`: an empty array in lobby/play, or at most eight frozen records `{id, name, damage, survivalSeconds}` after match end. These use ordinary JSON numbers; damage has one-decimal HP precision and survival time is in simulation seconds. Records follow the starting roster order and are independent of current `players` membership. They are included in every results broadcast and results join, with no binary-layout change. Counting and reset semantics belong to [match statistics](game-loop.md#match-statistics).

## Combat frame layout

Fields are little-endian; counts/IDs/ticks/enums use 32-bit integers, coordinates/times/HP use 32-bit floats unless stated otherwise. Sections appear in this order; record sizes are compatibility contracts, not configurable balance values.

| Section | Ordered content |
| --- | --- |
| Base header, 44 bytes | Epoch, simulation tick, room-state ordinal, elapsed, primary boss x/y/angle/HP, tick duration and active player/enemy projectile counts. |
| Tongue, 32 bytes | Phase, phase time, target ID, attack ID, strike x/y, tip x/y. |
| Actors | Count, then 60-byte records: ID, x/y/angle/HP, accepted input sequence, last tongue-hit tick, stamina, dash/immunity end motion ticks, locked dash x/y, forced-movement end motion tick, forced vx/vy. Only current-round actors. |
| Projectile upserts | Count, then 33-byte records: ID, **one-byte** team, x/y, vx/vy, sample motion tick, owner ID, birth tick. Team zero is friendly. |
| Projectile removals | Count and IDs. |
| Impacts | Count, then 28-byte records: projectile/effect ID, surface x/y, angle, actual damage, simulation tick, boss ID. |
| Rain | Mouth-open-until motion tick, swallowed tick, active count, update count; 96-byte upserts (ID, mode, motion tick, effective speed, vx/vy, nine x/y nodes); removal count and IDs. Speed/velocity include current team flight scaling; server birth values stay unchanged. |
| Bruno and motion clock, 44 bytes | Bruno phase/time/x/HP/target, left/right beam angles, strike x/y, locked flag; motion tick. The Bruno record itself is 40 bytes. |
| Classes | Magic `0x434c5331`, actor count, 48-byte actor records (ID, class, Inertia, brood, shield, Q/E ready ticks, Q/E end ticks, mist x/y/end), two 16-byte Frost records (stacks, freeze end/power, combined scale) for the primary boss then Bruno. Follow with one **32-bit class ID** for each projectile upsert, then each impact, in matching order. |
| Encounter/gates | Encounter phase/time, active/update counts; 32-byte gate records (ID, motion tick, x/y, vx/vy, angle, scale); removal count and IDs. |
| Timur kick, 8 bytes | Elapsed kick time in Timur-local boss seconds, or −1 when inactive; then a 32-bit leg flag (0 right, 1 left), selected at contact. Included in snapshots; reset on encounter cutscenes and round cleanup. |
| Player hits | Magic `0x48555231`, event count, then 24-byte records: player ID, surface x/y, recoil angle away from source, actual damage, simulation tick. Always include the section; snapshots have zero events. Counts are bounded by `Engine.PLAYER_HIT_LIMIT`. |
| Optional pickups | Magic `0x50555031`, team slow-until tick; drop count and 20-byte records (ID, kind, x/y, expiry); actor-buff count and 92-byte records; nuke count and 20-byte records (ID, boss, x/y, landing tick). Omit when empty; absence clears client pickup state. |
| Kirill encounter | Magic `0x4b495232`, phase, phase-start simulation tick, embarrassment end motion tick, book swing step and angle, actor count, 12-byte actor records (ID, stun end, pull end), active and update counts, 36-byte flights, removal count and IDs, effect count and 16-byte effects. Present in Kirill's frames after the optional pickup section. |

Pickup buff records contain actor ID, round flags, Coffee/Ghost/Decoy end ticks, decoy x/y, Rewind tick, trail count, latest pickup kind/tick and six trail x/y pairs. Round flags are Acceleration/Last Chance/Rewind; enum ordinals match [Pickups.java](../backend/src/main/java/game/Pickups.java). Preserve bounded counts, enum checks, unique/matching actor records, finite pickup coordinates and exact frame-length validation in the decoder.

Impact and nuke boss IDs are Timur (0), Bruno (1) and Kirill (2). Kirill phases and flight/effect kinds follow the enum order in [Kirill.java](../backend/src/main/java/game/Kirill.java) and [KirillHazards.java](../backend/src/main/java/game/KirillHazards.java). Flight records hold ID, kind, variant, sample motion tick, x/y, effective vx/vy and end motion tick. The variant is a seed for a question's text and color or the remaining shots for a coconut. Effects hold kind, motion tick and x/y.

Any layout change must update encoder, subsystem size calculations, decoder, client types, protocol tests and this contract together. Do not silently reorder enums/records. There is no general negotiated version or arbitrary trailing-section support.

## Join and delta lifecycle

Non-lobby joins receive `welcome` with snapshot indication, then room JSON, then a one-time binary snapshot using the ordinary layout. It includes active projectiles and hazards, current kits/Frost/buffs, pending nukes and any active Kirill actor controls. A snapshot omits historical impacts, Kirill effects and removals and leaves pending deltas intact for established peers. Suppress charges and effects up to the snapshot baseline.

Periodic frames use sparse creation/removal/upsert deltas. Team-zero shots, straight arrows and free gates normally send birth state once. Captured arrows and absorbed gates repeat updates. Kirill hazards send updates on birth, steering correction, ricochet, landing and changes to remaining coconut shots. Team Slow Time transitions send hostile velocity corrections while preserving birth velocities. Keep at most one previous hazard sample for interpolation.

Pending projectile/arrow/gate objects cannot return to their pools until encoding no longer references them. Boss impacts and player hits survive lethal round cleanup, transmit once and clear. Restart/lobby clear both event types. Bounded client shot/impact/player-hit queues preserve events between renders; drain once per render and suppress events at or before a join snapshot's tick. Expiry/boundary removal produces no false boss hit. Player-hit validation requires finite coordinates/angle/positive damage, a positive player ID and a nonnegative tick no later than the frame tick; departed players may still have pending hits and are skipped by the renderer.

## Client clocks and reconciliation

Reject stale epochs, and reset all room state on entering another room even when epochs match. Every wave start and match restart increments epoch; keep client input sequences monotonic. On a wave transition send room JSON before the immediate tick-zero binary frame, so clients accept its epoch and clear old hazards before applying deltas. The final hit frame of the previous wave is sent first. Elapsed duration spans all waves; simulation/motion ticks restart per wave. Room membership may arrive before a combat snapshot: skip disconnected actors when drawing actors/impacts and wait for valid authoritative state before showing a late-joined boss.

Interpolate remote actors and reconcile immediate local movement/dash prediction with bounded latency estimation. During authoritative tongue/kick displacement, predict the supplied forced velocity until its motion-clock deadline instead of ordinary movement. A fresh locally predicted dash takes precedence. Extrapolate straight projectile/hazard flight using motion time. During cutscenes motion time freezes; simulation/phase time advances for subtitles and gate absorption. Clear transient networking/render/event state at the lifecycle boundaries in [game loop](game-loop.md#end-and-cleanup).
