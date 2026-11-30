# Specification index

These documents describe the current agreed behavior and architectural contracts of Last Fly Standing. They are living specifications: edit the current description when behavior changes, without retaining superseded iterations or task reports. Read only the areas relevant to a task and follow cross-links for shared contracts.

[Agent instructions](../AGENTS.md) define the maintenance workflow and discrepancy handling. Code and configuration describe the actual implementation; an unexplained conflict with a specification requires investigation, not silent reconciliation.

| Specification | Scope and when to read |
| --- | --- |
| [Game loop](game-loop.md) | Room states, round boundaries, outcomes, cutscene clocks and reset obligations. |
| [Player](player.md) | Movement, aiming, dash, stamina, health, death and input edge cases. |
| [Combat](combat.md) | Weapons, authoritative hits, damage, protection and collision ordering. |
| [Classes](classes.md) | Selection/reservation, passives, Q/E, companions and per-boss time scaling. |
| [Encounters](encounters.md) | Timur/Bruno state machines, vulnerability, cutscenes and finale. |
| [Kirill Zhukov](kirill.md) | Preparation, interview, transformation, Java questions, coconuts and electric laser. |
| [Arena hazards](hazards.md) | Flypaper rain, swallowing, turnstiles and absorption. |
| [Items](items.md) | Collection, round upgrades, temporary effects, decoys, nukes and revival. |
| [Multiplayer](multiplayer.md) | Membership, host powers, late joins, disconnect and invitations. |
| [Architecture](architecture.md) | Subsystem ownership, implementation map, settings and bounded resources. |
| [Networking](networking.md) | JSON/binary contracts, delta lifecycle, clocks and client synchronization. |
| [UI](ui.md) | Controls, viewport layout, HUD, health display and audio. |
| [Rendering](rendering.md) | Artwork contracts, rigs, VFX, interpolation and resource cleanup. |
| [Verification](verification.md) | Selecting automated/browser checks and interpreting performance evidence. |

The current game has no separate waves or card-draft progression. Round upgrades belong to [items](items.md). Arena intensity belongs to [hazards](hazards.md) and the selected encounter.

Setup belongs to the [root README](../README.md); operational instructions belong to [deployment](../docs/DEPLOYMENT.md). [Ability art prompts](../docs/SKILL_ART.md) are asset provenance. [Performance results](../docs/PERFORMANCE.md) and adjacent raw measurements are historical evidence, not specifications or proof of current verification.
