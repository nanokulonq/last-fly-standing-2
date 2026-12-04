# Endless waves

Owns boss sequencing, wave counters and recovery within an endless match. Single boss battles use the encounter registry and wave-1 balance without the scheduler; see [match modes](game-loop.md#states-and-outcomes). [Game loop](game-loop.md) owns room states, clocks and outcomes. Implementation: [Waves.java](../backend/src/main/java/game/Waves.java), [Encounters.java](../backend/src/main/java/game/Encounters.java) and [Engine.java](../backend/src/main/java/game/Engine.java).

## Sequence and counters

A new match starts at wave 1. Each wave is one complete independent boss encounter. Timur includes Bruno and their full finale; Bruno never occupies another slot in the cycle. Kirill includes his transformation and final life. Vlad includes his stimulant, linked Goth stage and sword finale. Intermediate deaths and cutscenes do not advance the wave.

Each cycle contains every registered encounter exactly once, shuffled with Fisher–Yates by the server. After its final encounter, independently shuffle another full cycle and continue indefinitely. Repetition across cycle boundaries is allowed. The scheduler retains only one cycle, bounded by the number of registered encounters; it does not accumulate match history or assume two bosses.

Clearing a wave increments the counter when the next wave starts. A defeat retains the reached wave; completed waves equal reached wave minus one. New match start resets the counter to 1 and total elapsed duration to zero. Returning to the lobby does not start a match.

## HP and damage scaling

Every HP pool and damaging boss attack has its own growth percentage, defaulting to 10% per global wave. At each match start/restart, capture the number of connected room members. Every boss HP pool uses `base HP × starting players × (1 + growth / 100)^(wave − 1)`; attack damage uses `base damage × (1 + growth / 100)^(wave − 1)`. Round once to one decimal after all scaling. Thus 100 HP with two starting players becomes 200, 220 then 242. A boss appearing for the first time on wave 2 already uses wave-2 values. Zero growth disables wave scaling for that value; zero base damage remains zero.

Keep the starting player count for the entire attempt, including subsequent waves and all boss lives. Deaths, disconnections and late joins never change it. Single boss battles use the same player multiplier at wave-1 balance. A new match captures the current membership again; returning to the lobby clears the player multiplier.

The boss modules under [content/settings/bosses](../content/settings/bosses) own independent base HP, attack damage and growth definitions. [Content settings](content-settings.md) generates `Settings`, `BossDamageSettings`, `WaveScalingSettings`, `WaveCombat` and paired UI fields from them. Turnstile base damage and growth remain fixed; growth still compounds with the global wave. The pull-only coconut outcome adds no direct damage.

[WaveCombat.java](../backend/src/main/java/game/WaveCombat.java) computes immutable effective values, cached per settings record, wave and starting player count. Base settings remain unscaled. Each life, transformation, absorption and revival uses the same wave maximum; phase transitions never apply another growth factor. Healing caps and percentage-based player attacks use that effective maximum too. Health scaling therefore applies to the complete multi-life fight, including both Timur and Bruno. New matches reset wave growth and capture the starting player count again.

Effective values saturate at the finite limit in `WaveCombat.LIMIT` to keep arbitrarily long matches valid for simulation rounding and float frames. This does not alter the editable base settings. Room JSON supplies authoritative maximum HP for the current primary boss and Bruno; [networking](networking.md) owns that contract.

## Transition and recovery

The server sends the clearing wave's final frame, including its lethal hit, before opening the [paused upgrade choice](upgrades.md) and transitioning after every remaining participant has chosen. The room remains `PLAYING`. Cancel further input/casts during that completed-wave interval. Match defeat takes priority if no living participant remains.

At the next wave, all connected match participants, including dead flies, return to personal upgraded maximum HP and stamina, positioned evenly on a radius-400 circle around the boss at world center. Class choices and [permanent card bonuses](upgrades.md) remain. Waiting spectators remain outside combat until a new match; see [multiplayer](multiplayer.md#join-timing).

Reset wave-local simulation/motion ticks, actor input/dash/control state, class cooldowns/growth/Frost, temporary pickup effects/history, drops, nukes, projectiles and encounter hazards. Keep permanent match upgrade flags (Acceleration, Last Chance and an unspent Rewind charge); clear them on match end, lobby or a new match. Reset hazard/projectile IDs only with the new epoch, retaining bounded pools. Newly initialized boss phases use their ordinary configured rules after the [short wave countdown](game-loop.md#initialization-and-boundaries) finishes.

Every wave starts a new epoch, rejecting old inputs and clearing client prediction, interpolation, event queues and hazard views. Total elapsed time accumulates across wave-local clocks. Publish room JSON (new epoch, wave and encounter) before the new wave's immediate binary frame; [networking](networking.md) owns synchronization details.

## Adding a boss

Implement [BossEncounter](../backend/src/main/java/game/BossEncounter.java): stable ID, owned primary body and maximum HP, initialization/cleanup, phase/cutscene rules, completion predicate, fixed-step behavior, shot contact, damage and frame sections. Each room has its own encounter instances, created once from registry factories and reused across waves/matches to retain bounded pools. The encounter owns its bosses, phase/attack state and arena subsystems on the simulation thread. Cleanup must be idempotent and preserve the engine's pending final damage events.

Supply the encounter's bounded [combat targets](combat-targets.md) through `createTargets`, overriding the default single-body adapter for additional targets or different geometry/activity rules. Adapters own target damage and generation changes; Cryo, Volt and nukes require no consumer branches. `separateTeleport` supplies encounter-specific solid-body separation for Blink. Boss-specific clocks/contact checks remain in the encounter.

Register one `Encounters.Definition` with a unique stable ID and a factory producing a fresh instance per room in [Encounters.ALL](../backend/src/main/java/game/Encounters.java). The scheduler shuffles definitions and the engine selects its matching room-owned instance; wave progression needs no boss-count or ID branch. The shipped encounters are [Timur with Bruno](encounters.md), [Kirill](kirill.md), [IT Mentor](mentor.md) and [Vlad Levchik](vlad.md).

Expose bounded arena sources through `hazards()`; [shared hazard dispatch](hazards.md#shared-hazard-interactions) discovers them without changes to the engine's budget or reset lists. The encounter updates those sources and resets their clocks/IDs/deltas at lifecycle boundaries. Capture previous boss positions inside the encounter before movement and keep them for shot sweeps; shared `step`/`contact` calls carry no concrete-boss coordinates. The engine retains the existing order: players and pickups, encounter attacks/hazards, deferred reactions and wave check, projectiles, deferred reactions and outcome checks. Cutscene entry delegates encounter-specific attack/flight cleanup, while the engine pauses controls and optionally discards shots. `pickupBlocked` and `separateTeleport` supply boss-specific pickup placement and teleport/Rewind separation.

Add settings through the [content settings workflow](content-settings.md#adding-content). Add the boss's actual state machine, target wire ID and presentation assets/HUD as needed. Register its client module under the matching ID in the [encounter view registry](rendering.md#view-registries); it owns resource loading, creation, update, reset, release and optional presentation clipping. New binary data needs an explicit [section ID and length](networking.md#section-envelope-and-compatibility); encoder, decoder, types and protocol tests must agree. Preserve existing wire IDs and bounded resource ownership. Add encounter-specific mechanics tests and include the encounter in cycle/lifecycle verification. This registry is an in-process extension point, not runtime plugin loading.
