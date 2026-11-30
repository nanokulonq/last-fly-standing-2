# Items and round upgrades

Owns world collection, round upgrades and temporary effects. Implementation: [Pickups.java](../backend/src/main/java/game/Pickups.java), UI in [Pickups.tsx](../frontend/src/Pickups.tsx), world effects in [PickupVfx.ts](../frontend/src/PickupVfx.ts). Spawn intervals and nuke damage defaults/bounds are host settings in [Settings.java](../backend/src/main/java/game/Settings.java).

## Drops and collection

Hearts use the configured periodic interval; upgrades use a uniform random interval between the configured minimum/maximum. Both use paused motion time. Hearts expire after five motion seconds; upgrades after 30. Bounded placement avoids bosses and nearby drops. At most 48 drops exist; skip births when placement/cap prevents them.

Swept player movement collects a drop once. Only living combatants collect; full-health players leave hearts for others. A heart heals 1 HP without overhealing. Eight ordinary upgrades have weight six each; Revival has weight one and is eligible only with a connected dead current-round actor. Remove an uncollected Revival when nobody remains eligible.

Different effects combine. Timed effects refresh rather than stack; round flags and the single Rewind charge do not stack. Round/lobby/end clears drops, effects, nukes and history. Cutscenes pause all item clocks/effects. World icons and effect HUD follow [UI](ui.md#items-and-feedback).

## Round effects

| Effect | Current contract |
| --- | --- |
| Acceleration | Snapshot ownership into each projectile at birth. Damage grows with traveled distance up to ×2 at the arena edge in its firing direction, using swept impact distance. |
| Last Chance | Multiply outgoing damage by `1 + 2 × (1 - HP/maxHP)`. Show a red glow at 2 HP or less. |
| Rewind | Store one charge and 181 bounded history samples per fly. Before lethal damage, consume it and restore position/HP from three seconds ago, or the earliest available sample. Grant one second immunity, cancel active/pending dash and show six historical positions. Clear history after use. |

## Timed and immediate effects

- **Coffee:** refill stamina; double regeneration for 12 seconds. Compose with class regeneration.
- **Ghost Fly:** block all damage for eight seconds. Each owner weapon volley, including its companion shots, spends 0.25 seconds. Protection and remaining duration remain authoritative.
- **Slow Time:** refresh a team-wide random five-to-seven-second effect. Halve hostile projectile/arrow/gate flight and independently scale both bosses' movement/attacks. Player motion and gate rotation stay unchanged. Multiply class slow; do not modify hazard birth velocities. Send sparse velocity corrections when the effect starts/ends.
- **Decoy:** leave a fly copy at the collector's position for six seconds. On expiry clear enemy projectiles, arrow shafts and turnstile bars within radius 220, preserving friendly shots.
- **Nuke:** select the nearest vulnerable boss, track it during a 0.75-second fall and deal the configured percentage of maximum HP. Pending bombs are bound to that selected boss/encounter phase and cannot cross phases or bypass protections. Route damage through normal encounter transitions; do not skip intro/absorption or final victory checks. At most 16 pending/presented bombs exist.
- **Revival:** choose one random connected dead combatant and revive at the collector with one full heart (2 HP, capped by maximum), full stamina, fresh class/item transient state and one second immunity. Waiting spectators are ineligible.

## Decoy targeting

New directed boss attacks prefer the nearest active decoy over a real fly. A negative owner ID identifies a decoy to both simulation and presentation; positive IDs identify members. Existing attacks keep their target. On target expiry/loss apply the boss-specific cancel/retain rule in [encounters](encounters.md), without retargeting mid-attack.

## Shared contracts

The [combat](combat.md) damage gate covers Ghost, Rewind and revival immunity for every hazard. [Classes](classes.md) supplies owner/companion firing and boss slow composition. [Networking](networking.md) defines optional pickup state and join snapshots; absence of that section clears client item state. There is no separate persistent progression or upgrade-card system.
