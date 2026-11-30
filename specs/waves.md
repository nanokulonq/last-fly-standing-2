# Endless waves

Owns boss sequencing, wave counters and recovery within a match. [Game loop](game-loop.md) owns room states, clocks and outcomes. Implementation: [Waves.java](../backend/src/main/java/game/Waves.java), [Encounters.java](../backend/src/main/java/game/Encounters.java) and [Engine.java](../backend/src/main/java/game/Engine.java).

## Sequence and counters

A new match starts at wave 1. Each wave is one complete independent boss encounter. Timur includes Bruno and their full finale; Bruno never occupies another slot in the cycle. Kirill includes his transformation and final life. Intermediate deaths and cutscenes do not advance the wave.

Each cycle contains every registered encounter exactly once, shuffled with Fisher–Yates by the server. After its final encounter, independently shuffle another full cycle and continue indefinitely. Repetition across cycle boundaries is allowed. The scheduler retains only one cycle, bounded by the number of registered encounters; it does not accumulate match history or assume two bosses.

Clearing a wave increments the counter when the next wave starts. A defeat retains the reached wave; completed waves equal reached wave minus one. New match start resets the counter to 1 and total elapsed duration to zero. Returning to the lobby does not start a match. Difficulty and boss HP do not automatically scale with wave number.

## Transition and recovery

The server sends the clearing wave's final frame, including its lethal hit, before transitioning on the next simulation step. The room remains `PLAYING`. Cancel further input/casts during that completed-wave interval. Match defeat takes priority if no living participant remains.

At the next wave, all connected match participants, including dead flies, return to configured maximum HP and stamina, positioned evenly on a radius-400 circle around the boss at world center. Class choices remain. Waiting spectators remain outside combat until a new match; see [multiplayer](multiplayer.md#join-timing).

Reset wave-local simulation/motion ticks, actor input/dash/control state, class cooldowns/growth/Frost, temporary pickup effects/history, drops, nukes, projectiles and encounter hazards. Keep permanent match upgrade flags (Acceleration, Last Chance and an unspent Rewind charge); clear them on match end, lobby or a new match. Reset hazard/projectile IDs only with the new epoch, retaining bounded pools. Newly initialized boss phases use their ordinary configured rules.

Every wave starts a new epoch, rejecting old inputs and clearing client prediction, interpolation, event queues and hazard views. Total elapsed time accumulates across wave-local clocks. Publish room JSON (new epoch, wave and encounter) before the new wave's immediate binary frame; [networking](networking.md) owns synchronization details.

## Adding a boss

Implement [BossEncounter](../backend/src/main/java/game/BossEncounter.java): stable ID, primary target, initialization/cleanup, phase/cutscene rules, completion predicate, fixed-step behavior, shot contact, damage and optional frame section. Rules are stateless; mutable encounter state stays owned by each engine on the simulation thread. Cleanup must be idempotent.

Register one instance in [Encounters.ALL](../backend/src/main/java/game/Encounters.java). The scheduler discovers it automatically; wave progression needs no boss-count or ID branch. [TimurEncounter](../backend/src/main/java/game/TimurEncounter.java) and [KirillEncounter](../backend/src/main/java/game/KirillEncounter.java) are the shipped adapters.

Add the boss's actual state machine, settings, target wire ID and presentation assets/HUD as needed. Encoder, decoder, types and protocol tests must agree on any new wire data. Preserve existing wire IDs and bounded resource ownership. Add encounter-specific mechanics tests and include the encounter in cycle/lifecycle verification. This registry is an in-process extension point, not runtime plugin loading.
