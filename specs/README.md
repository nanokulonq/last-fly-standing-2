# Specification index

These documents describe the current agreed behavior and architectural contracts of Last Fly Standing. They are living specifications: edit the current description when behavior changes, without retaining superseded iterations or task reports. Read only the areas relevant to a task and follow cross-links for shared contracts.

[Agent instructions](../AGENTS.md) define the maintenance workflow and discrepancy handling. Code and configuration describe the actual implementation; an unexplained conflict with a specification requires investigation, not silent reconciliation.

| Specification | Scope and when to read |
| --- | --- |
| [Tower Defense](tower-defense.md) | Team areas, building, economy, enemy waves, observation, camera and mode-specific protocol. |
| [TD talents](td-talents.md) | Match progression, specializations, active skills and talent settings. |
| [TD mercenaries](td-mercenaries.md) | Team fly tapes, contracts, enemy dispatch and mercenary abilities. |
| [TD wave mutations](td-mutations.md) | Wave-wide draws, enemy effects, area bonuses, forecasts and sparse samples. |
| [Game loop](game-loop.md) | Room states, round boundaries, outcomes, cutscene clocks and reset obligations. |
| [Endless waves](waves.md) | Shuffled boss cycles, wave counters, recovery and registering new bosses. |
| [Player](player.md) | Movement, aiming, dash, stamina, health, death and input edge cases. |
| [Arena and camera](arena.md) | World bounds, fixed viewport, walls/void, per-player camera, aiming and cinematic pans. |
| [Combat](combat.md) | Weapons, authoritative hits, damage, protection and collision ordering. |
| [Combat targets](combat-targets.md) | Shared Cryo/Volt/nuke targets, identity/life binding, geometry, independent effects and bounded damage batches. |
| [Classes](classes.md) | Selection/reservation, passives, Q/E, companions and per-boss time scaling. |
| [Encounters](encounters.md) | Timur/Bruno state machines, vulnerability, cutscenes and finale. |
| [Kirill Zhukov](kirill.md) | Preparation, interview, transformation, Java questions and coconuts. |
| [Vlad Levchik](vlad.md) | Wrench attacks, combines, stimulant, linked Goths, rage and sword finale. |
| [IT Mentor](mentor.md) | Three phases, Alexander, revival cutscenes, beams, torpedoes, wood planes, aura and eye lasers. |
| [Arena hazards](hazards.md) | Flypaper rain, swallowing, turnstiles and absorption. |
| [Between-wave upgrades](upgrades.md) | Paused personal Common/Rare choices, stacking, stat composition and attempt lifecycle. |
| [Account meta progression](meta-progression.md) | Arsenal, persistent class achievements, freely switchable loadouts and Cryofly/Symbiote passive trees. |
| [Items](items.md) | Collection, round upgrades, temporary effects, decoys, nukes and revival. |
| [Multiplayer](multiplayer.md) | Membership, host powers, late joins, disconnect and invitations. |
| [Telegram room bot](telegram-bot.md) | Chat menus, reserved invitations, live room messages, results and emoji. |
| [Authentication](authentication.md) | Telegram OIDC, unique profiles, roles, cookie sessions, SQLite and migrations. |
| [Player statistics](player-statistics.md) | Lifetime counters, match-end persistence, authenticated personal statistics and leaderboards for Classic and Tower Defense. |
| [Content settings](content-settings.md) | Canonical class/boss/attack parameters, build generation, validation and adding content. |
| [Architecture](architecture.md) | Subsystem ownership, implementation map, settings and bounded resources. |
| [Networking](networking.md) | JSON/binary contracts, delta lifecycle, clocks and client synchronization. |
| [UI](ui.md) | Controls, viewport layout, HUD, health display and audio. |
| [Rendering](rendering.md) | Artwork contracts, rigs, VFX, interpolation and resource cleanup. |
| [Verification](verification.md) | Selecting automated/browser checks and interpreting performance evidence. |

Matches offer [endless waves](waves.md) or a [single boss battle](game-loop.md#states-and-outcomes). Between-wave card progression belongs to [upgrades](upgrades.md). World pickup upgrades belong to [items](items.md); arena intensity belongs to [hazards](hazards.md) and the active encounter.

Setup belongs to the [root README](../README.md); operational instructions belong to [deployment](../docs/DEPLOYMENT.md). [Ability art prompts](../docs/SKILL_ART.md) are asset provenance. [Performance results](../docs/PERFORMANCE.md) and adjacent raw measurements are historical evidence, not specifications or proof of current verification.
