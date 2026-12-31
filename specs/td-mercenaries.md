# Tower Defense mercenaries

[DefenseMercenaries](../backend/src/main/java/game/DefenseMercenaries.java) owns contracts, costs, default stats and their bounds. [Defense settings](tower-defense.md#saved-balance) stores one speed and wave HP multiplier per purchasable kind in `balance.mercenaries`. Startup fills a missing map without changing existing settings. All teams in a match use the same immutable settings.

## Economy and dispatch

- Each arena starts with zero fly tapes, shared by its defenders, capped at 500. On the [common wave transition](tower-defense.md#waves-and-building), each surviving arena receives 50, plus 10 if its doors took no damage during combat. Repairs do not erase damage. A blocked strike or damage to a stele does not remove the bonus. The first team to clear the current wave earns another 20. Resolve simultaneous clears in area order.
- The [shop](tower-defense.md#presentation-and-controls) opens its Mercenaries tab at the start of combat on wave five. A purchase charges the team once and puts one contract in the buyer's first available [inventory slot](tower-defense.md#items-and-boss-rewards). Identical contracts occupy independent slots.
- Activating an equipped contract lists all surviving opposing teams, reservations out of three and the two entrances. Closing, cancelling or crossing the wave boundary retains the item. On confirmation, validate the epoch, upcoming wave, slot, kind, team, gate and live capacity before consuming it. Show defenders a persistent warning with names and sides.
- Orders target the next release, including during preparation. Each receiving arena accepts up to three from all senders combined, including at most one Director Zhukov. After receiving any, that arena must skip one wave of orders. Existing survivors and their children do not consume the next wave's quota. Reset the balance, orders and cooldown with the match.

## Combat

Each door releases its first contract at wave start and the rest in dispatch order at three-second intervals. Doors run independently. Reserve capacity and Minibus seats at wave start. Start movement and ability clocks at actual arrival. A quick clear leaves scheduled arrivals intact through preparation and later waves, with their original wave and stats. Elimination discards them.

Use the first group's wave HP including its group multiplier, before model modifiers and mutations. Apply the contract's saved multiplier once. Use no affinity, model abilities, bounty, Mint charge, mutation, portal copy, clearance credit or boss reward credit. These rules also apply to mercenary offspring. Each attacks the doors for one per second except the Minibus. Survivors continue through later waves. Reserve a separate bounded pool per arena for living mercenaries, children and queued contracts. Skip excess generated children at capacity. Defer insertions during combat until it finishes to preserve multi-hit slot identities.

| Contract | Effect |
| --- | --- |
| Timur the Bodyguard | The first eligible guard within 500 takes half the resolved hit. Transfers do not chain. |
| Nikon the Drummer | Every five seconds clear movement slows on nearby allies and grant 50% extra speed for three seconds within 600. Refresh overlapping beats. |
| Alexander the Medic | Every five seconds heal one wounded non-medic within 600 with the lowest fractional HP. Restore 8% of the patient's maximum HP and center the healing pulse on that ally. |
| Queen Rita | Every four seconds spawn three miniatures, plus eight on death. Use 15% of base wave HP and twice her configured speed. |
| Charming Kirill | Every six seconds redirect towers within 500 for two seconds, including manual aim. Take half damage during the taunt. |
| Nikon the Sysadmin | Every eight seconds mark the working tower with the greatest actual investment. Prefer a different tower from the last cast. After two seconds disable it for five. A pending update follows the tower and survives caster death. |
| VAT 2027 | The first collecting unit within 700 halves the shared kill bounty and stores half the lost amount. Split the stash among defenders on death or senders on first arrival, then stop collecting. |
| Looking-Glass Kirill | Track hits separately per damage type, including physical and neutral. After five hits resist 90% of that type for five seconds. Resume counting after expiry. |
| HIV-positive Vlad | Every three seconds infect up to two nearest uninfected ordinary enemies. His death and each infected final death spawn one noninfectious parasite with 35% of the host's maximum HP and 1.5 times its base speed. |
| Minibus | Reserve up to five distinct random release positions across the current wave, keeping passengers' original rewards and clearance obligations. Board on release. Unload at the central corridor or on destruction, cancelling unused seats. Ignore knockback. Cap each hit at 2% of maximum HP until reaching half HP, then remove armor and double speed permanently. Explode at the doors for one damage and disappear. |
| Grimy Girl from Gomel | Once, bind up to three nearest unbound allies other than fellow binders. Clear active slows and stuns and prevent personal and area slows and stuns until the caster dies. Damage, freeze, fear and knockback follow their normal rules. |
| Director Zhukov | Every ten seconds spawn a random contract costing less than 150 at the director's position. On first crossing each of 75%, 50% and 25% HP grant all other allies within 600 a shield for 30% of their own maximum. Distinguish the crowned Mentor from the [Escort generals](td-mutations.md). |

## Transport and presentation

`buyMercenary` carries `epoch` and `item`. `sendMercenary` adds `slot`, target `team`, upcoming `wave` and zero-based `route` (left then right). Areas expose `tapes`, `mercenaryOpen` and sparse `incoming` orders with item, route and sender team. Player `lockedContracts` contains moved slot indices.

[Frames and snapshots](tower-defense.md#network-and-extension-points) use sparse `merc`, `born`, individual `maxHp`, `drumming`, `taunting`, `infected`, `unarmored`, `protector`, resistance and shield values. Towers carry the pending update tick `updateAt` and normal disable deadline. The [view](../frontend/src/DefenseView.ts) keys rigs by contract kind, sizes them between walkers and bosses, and draws drum strikes, links, buffs, updates and the director's crown. Separate overlapping mercenary rigs and stack their labels without moving the simulation positions. Children use smaller rigs.
