# Items and match upgrades

Owns world collection, match upgrades and temporary effects. Implementation: [Pickups.java](../backend/src/main/java/game/Pickups.java), UI in [Pickups.tsx](../frontend/src/Pickups.tsx), world effects in [PickupVfx.ts](../frontend/src/PickupVfx.ts). Spawn intervals and nuke damage defaults/bounds are shared balance settings in [Settings.java](../backend/src/main/java/game/Settings.java).

## Drops and collection

Hearts use the configured periodic interval; upgrades use a uniform random interval between the configured minimum/maximum. Both use paused motion time. Hearts expire after five motion seconds; upgrades after 30. Bounded placement avoids bosses and nearby drops. At most 48 drops exist; skip births when placement/cap prevents them.

Swept player movement collects a drop once within the personal [card-upgraded collection radius](upgrades.md#stat-composition). Only living combatants collect. Ordinary full-health players leave hearts for others; ordinary hearts heal 1 HP without overhealing. Collection and heart healing dispatch through the collector's kit; [Symbiote's Life Force](classes.md#symbiote--symbiote) owns its enhanced personal/nearby ally healing and full-health collection exception. Eight ordinary upgrades have weight six each; Revival has weight one and is eligible only with a connected dead current-round actor. Remove an uncollected Revival when nobody remains eligible.

Different effects combine. Timed effects refresh rather than stack; match flags and the single Rewind charge do not stack. Match/lobby/end clears drops, effects, nukes and history. [Wave transitions](waves.md#transition-and-recovery) preserve permanent match flags while clearing temporary effects, drops, nukes and history. Cutscenes pause all item clocks/effects. World icons and effect HUD follow [UI](ui.md#items-and-feedback).

## Match effects

| Effect | Current contract |
| --- | --- |
| Acceleration | Snapshot ownership into each projectile at birth. Damage grows with traveled distance up to ×2 at the arena edge in its firing direction, using swept impact distance. |
| Last Chance | Multiply outgoing damage by `1 + 2 × (1 - HP/maxHP)`. Show a red glow at 2 HP or less. |
| Rewind | Store one charge and 181 bounded history samples per fly. Before lethal damage, consume it and restore position/HP from three seconds ago, or the earliest available sample. Grant one second immunity, cancel active/pending dash and show six historical positions. Clear history after use. |

## Timed and immediate effects

- **Coffee:** refill stamina; double regeneration for 12 seconds. Compose with class regeneration.
- **Ghost Fly:** block all damage for eight seconds. Each emitted weapon volley, including a [Locked in](meta-progression.md#broodmother-extensions) volley fired by companions alone, spends 0.25 seconds. Protection and remaining duration remain authoritative.
- **Slow Time:** refresh a team-wide random five-to-seven-second effect. Halve hostile flight, including [Kirill's hazards](kirill.md#final-phase), and independently scale boss-local time. Player motion and gate rotation stay unchanged. Multiply class slow and preserve hazard birth velocities. Send sparse velocity corrections when the effect starts/ends.
- **Decoy:** leave a fly copy at the collector's position for six seconds. On expiry send a radius-220 `DECOY` area interaction through the [shared hazard contract](hazards.md#shared-hazard-interactions), which owns per-source eligibility and geometry.
- **Nuke:** at collection, select one active, vulnerable, living boss with equal probability, independently of collector position, through the [combat-target contract](combat-targets.md). With no eligible boss, create no bomb. Track only the selected target during a 0.75-second fall and deal the configured percentage of its current-wave maximum HP. Bind the bomb to that target object and its life/stage generation; never retarget after death or carry damage into another phase/life or replacement target. Encounter adapters own generation boundaries. Route damage through normal protections and encounter transitions. At most 16 pending/presented bombs exist.
- **Revival:** choose one random connected dead combatant and revive at the collector with one full heart (2 HP, capped by maximum), full stamina, fresh class/item transient state and one second immunity. Waiting spectators are ineligible.

## Decoy targeting

Timur and Bruno prefer the nearest active decoy when choosing a target for a new attack. Pickup decoys use negative owner IDs, and [Parting Gift echoes](meta-progression.md#kinetic-echo) share decoy selection using their separately [reserved target IDs](networking.md#ace-echo-state). Positive IDs identify members. Existing attacks keep their target and follow the boss-specific rule on target expiry or loss. Kirill and the finale bosses also use decoy targeting. [Kirill encounter](kirill.md#decoys)

## Shared contracts

The [combat](combat.md) damage gate covers Ghost, Rewind and revival immunity for every hazard. [Classes](classes.md) supplies owner/companion firing and boss slow composition. [Networking](networking.md) defines optional pickup state and join snapshots; absence of that section clears client item state. Between-wave permanent stat cards are a separate [attempt-upgrade system](upgrades.md); pickup revival and healing preserve those bonuses and use personal upgraded capacity.
