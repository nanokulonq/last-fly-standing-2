# Tower Defense talents

[DefenseTalents](../backend/src/main/java/game/DefenseTalents.java) belongs to one defender for a single match. [DefenseTalentSettings](../backend/src/main/java/game/DefenseTalentSettings.java) owns the numeric defaults and limits. **Defense settings → Talents** edits `balance.talents` under the [saved balance rules](tower-defense.md#saved-balance). Require strictly increasing wave gates and a combined catch probability of 100%. Backfill absent talent settings on startup. A running match retains its initial settings.

## Progression and controls

Count waves from the first release, including repeats of the [rotation](tower-defense.md#wave-configuration). Choose one branch at the first gate, one matching specialization at the second and receive its final talent automatically at the third. Allow late choices in sequence. Preserve earlier effects and reject changes until restart. Only one member of a team can hold each branch. The first accepted command reserves it, including while offline. Waiting and eliminated players cannot choose or activate talents.

Tab or the tree icon to the left of the shop opens the [tree](../frontend/src/DefenseTalentTree.tsx). Inspect any node before confirming. Tab, Escape, the close control or clicking outside closes the window. Play continues. Highlight the icon while a choice is pending, including the primary element, and on automatic unlock until viewed. When an active final talent is available, Q with no selection uses it and Shift+Q opens electricity. Keep Q for a catalog or inspected tower. Show cooldown in simulation time. Right-click or Escape cancels targeting.

## Economy

Financial Literacy increases the owner's share of kill gold after team division, improves the sale rate on actual investment and discounts summoning orbs. Black Friday still gives full refunds. Keep team bounty labels independent of personal bonuses.

- **Banker → Financial Empire.** Replace the base interest rate before the coin multiplier. Reduce the medal-adjusted interval with the existing minimum. Count payments after final unlock for periodic bonus payments. Complete steps of unspent personal gold multiply tower damage up to a cap. Exclude Thermal Shock's maximum HP component.
- **Entrepreneur → Monopoly.** Multiply build and upgrade discounts with Deposit freeze, Sale and any coupon before rounding once. Paid upgrades generate a coupon for the next paid upgrade. Apply free levels to the first build each wave, checking placement at its resulting range. Free levels and Teahouse orders add no investment or coupon progress.

## Engineering

Modernization increases range, attack speed and recovery speed from firing locks. Apply range to targeting, placement spacing, lines and Mint collection. Apply recovery to new disables including EMP, lasers, pulses, updates and beams. Existing reload progress is preserved.

- **Gunsmith → Superweapon.** Assign favorites from the owned tower panel. Evict the oldest at capacity. Favorites gain damage and shorter disables. Promote one favorite basic tower of any level, subject to a per-wave assignment budget. Reassignment, sale or eviction removes legendary status. Relocation and upgrade preserve designations. Real level, costs and reload remain separate from legendary effects.
- **Mass Production → Factory.** Discount purchases through the low tier ceiling. Complete groups of owned towers boost all personal attack speeds up to a cap. Paid builds generate bankable copies. Toggle a free build in the catalog to place any unlocked level-one tower under normal spacing and occupancy checks. Only paid upgrades count toward its refund. Copies advance no build counter. Low tiers gain additional damage.

Legendary damage and burn multipliers read the saved fourth tier. Keep usual targeting and on-hit rules except as follows.

| Basic tower | Legendary effect |
| --- | --- |
| Electric | Extra targets across the entire area, including the primary in the limit. |
| Fire | Enemies ignited by this tower explode on final death while the ignition lasts. Each nearby victim takes a fraction of the dead enemy's max HP. Queue chained deaths after the shot. |
| Frost | Stronger slow and extra bounces around the primary impact. |
| Water | Successive delayed floods at the original impact, each based on the boosted direct hit. |
| Physical | Shoot distinct enemies in range with independent critical rolls. |
| Neutral | Mark several enemies per shot. Multiply the fourth-tier gold rate and keep the actual tier's direct damage. |

## Magic

Magic Academy discounts orbs, extends burns and timed slows and improves favorable elemental matchups after inversion. Resolve damage by actual attack element, including alternating hits and lingering effects.

- **Element Lord → Elemental Chaos.** Each unlocked element adds damage. Discount dual towers. [Chaos](../backend/src/main/java/game/DefenseChaos.java) tracks recent damage types from this owner's towers separately on each enemy. When enough distinct elements qualify, the last hit triggers a reaction and starts that victim's cooldown. Reaction hits do not build further reactions.
- **Specialist → Absolute Element.** Each locked element adds damage. Single-element towers shoot faster. The owner permanently selects one unlocked primary. Matching elemental damage loses its disadvantage and gains a multiplier. Physical gains the damage multiplier and a Machine Gun critical chance override. Neutral replaces its usual damage factor.

Fire ignites the blast area with the saved fourth-tier fire burn and deals a fraction of each victim's own maximum HP. Water pushes enemies back along their routes. Frost freezes nearby enemies, ignoring the [freeze ban](tower-defense.md#control-effects). Electricity chains across the area for a multiple of the triggering hit. Physical temporarily increases all incoming damage. Neutral pays an immediate personal bonus based on the enemy's bounty once per reaction.

## Defense

Fortification adds current and maximum shared door HP, repairs at wave start and empowers personal towers near the exit. All repairs respect the active roadmap cap.

- **Guardian → Impregnable Fortress.** Add maximum HP, a temporary shield each wave and attack speed for owned towers near the exit. The first save is ready on unlock. A save requires both a remaining use for this match and a ready cooldown. Saving the doors on wave N makes the next save available at the first release of wave N + `saveCooldownWaves`. Preparation still counts as the preceding wave. On a save, leave the doors standing, protect them, push enemies in the common corridor back to its start, boost all team tower damage and repair the doors. Earlier enemies stay where they are. Backfill the cooldown in existing settings without changing the saved use limit.
- **Chronomancer → Time Lord.** Extend timed slows, slow the shared straight corridor and increase Hydrocannon knockback. Q restores the team's enemies to their earlier positions, retaining HP and current effects. Keep bounded route samples with detour coordinates only when needed. Use the earliest sample for a newer enemy. Do not revive removed enemies.

## Adventure

Lucky Star boosts personal fishing gold and damage to enemy summons and mercenaries. Offer more distinct boss item choices up to the remaining pool.

- **Angler → Lord of the Depths.** Grant additional casts according to team size and widen the catch zone. Each rewarded catch, including a rod rescue, rolls exactly one bonus. Multiply gold, repair doors, increase the owner's attack speed temporarily or grant combat bait, Teahouse order or IMOEX exchange. Defer item delivery when full. Duplicate consumables have independent move locks.
- **Hunter → Godslayer.** Add damage against summons, mercenaries and boss-wave enemies. Each summoned elemental defeated in this area permanently increases the hunter's tower damage for the match. Reduce active item cooldowns. Q then left-click marks one targetable enemy. Team towers deal extra damage and automatic towers prioritize the mark within range under normal forced-target restrictions. Final death during the mark refunds part of the base cooldown.

[Combat bait](../backend/src/main/java/game/DefenseBait.java) is a single-use equipped item placed at a point in the owner's area. Nearby enemies leave their paths, walk to it and attack it. On destruction or expiry, return to the departure point and resume route movement.

## Transport

The [TD protocol](tower-defense.md#network-and-extension-points) accepts `talent` with `epoch` and `action`. Use `choose` with `value` (branch, specialization or primary enum), `favorite` or `legendary` with `target` (owned cell), or `activate` with the enemy ID as `target` for hunting. Factory placement adds `free: true` to `build`. Use the usual item command for `BAIT`.

Include personal `talents` after branch selection with progress, availability and absolute deadlines. Buildings expose sparse `favorite`, `legendary`, `talentPower` and `talentSpeed`. Areas include `maxHp` and sparse shield, damage boost, saves used and live bait data. While a remaining save is on cooldown, show the area's `nextSaveWave` in the tree. Fishing results include the optional `prize`. Reuse existing rewind, shot, link, field and status samples. Keep server history and reaction counters private.
