# Between-wave upgrades

Owns permanent attempt bonuses and the paused card choice in endless mode. Implementation and canonical card names, amounts, units and numeric guards: [Upgrades.java](../backend/src/main/java/game/Upgrades.java). Presentation: [Upgrades.tsx](../frontend/src/Upgrades.tsx); authoritative per-player values used by HUD and prediction: [progression.ts](../frontend/src/progression.ts). World pickups remain under [items](items.md).

## Choice and lifecycle

After every complete endless encounter, each connected current-match participant receives three distinct random Common cards and selects one. After each even-numbered cleared wave, each also receives three distinct Rare cards for their selected class and independently selects one. The shipped Rare pool contains three cards per class, so all three appear in random order. Rolls are personal; already owned cards remain eligible and may be selected again. Epic and Legendary cards and damage-free rewards are not implemented. Boss battle ends normally without a draft.

The final lethal frame precedes the choice broadcast. The room remains `PLAYING`, with the same wave and epoch. Freeze simulation, motion, elapsed and survival clocks, input, casts and all gameplay until every remaining participant has completed every offered category. Dead participants choose too. Waiting spectators see progress without receiving cards or holding up the match. Departures immediately leave the readiness set; host migration requires no special readiness rule. Elimination and surrender retain their ordinary defeat priority.

Once everyone is ready, the next simulation step starts the next wave, using ordinary [wave recovery](waves.md#transition-and-recovery) with each participant's upgraded maximum HP and stamina. Choices do not time out or auto-select. The dialog offers Leave room and host Surrender. Reject stale epoch/wave, spectator, unknown/unoffered and second selections without changing progress.

Stacks survive death, pickup revival, Rewind, wave recovery and kit transient resets. Match end closes all offers and retains the final counters for truthful results health presentation. Lobby and new match clear counters and offers; completed-attempt bonuses never carry into another attempt. Class choice remains locked during play. Store a fixed counter array and at most six offered card IDs per participant, without retaining draft history.

## Stat composition

Common cards improve ordinary projectile damage, fire rate, movement speed, maximum HP, stamina regeneration, dash cost, projectile velocity or maximum stamina. Positive percentage increases add against the relevant base value; flat increases add directly. Repeated cost/cooldown/growth-time reductions multiply the remaining value. Percentage-point skill bonuses add to the configured percentage. Temporary items, passive stacks and active abilities compose afterwards. Cadence retains the shared emission ceiling. Companions copy upgraded owner damage, cadence and projectile speed.

Each card shows its current permanent value and the value after one additional selection, in explicit units, plus the number already owned. These values exclude temporary effects and active passive stacks. Chosen categories cannot be changed; the room shows each participant's readiness. Common uses gray and Rare uses blue. Keep six cards and all actions accessible in a scrollable dialog on narrow screens. HUD health/stamina, overhead health, movement/dash prediction, ability descriptions/counters and mist geometry use the personal upgraded values, while room balance controls continue showing base settings.

Finite guards live in `Upgrades.STACK_LIMIT` and `VALUE_LIMIT`; a card at the counter limit leaves the eligible pool, so exhausted categories can contain fewer than three cards or no choice. Positive costs and cooldown/growth intervals have a one-tick numeric floor, and interval changes round to motion ticks. The shared projectile/hazard cap remains authoritative. Companion emission stops at that cap; presentation grows reusable companion rigs only when needed, bounded by the maximum configured cap plus the card counter limit. Never allocate a full maximum swarm upfront.

## Rare modifiers

| Class | Modified behavior |
| --- | --- |
| Ace | Increase Inertia capacity, extend Afterburner, or shorten Overload cooldown. Capacity applies both to ordinary gains and pinned Overload stacks. |
| Broodmother | Increase companion capacity, shorten the undamaged growth interval, or add Defensive Swarm charges per companion. Apply the upgraded fresh growth interval after damage, revival and wave reset. |
| Cryofly | Increase personal boss damage per existing target Frost stack, enlarge Icy Mist, or lengthen each stack's melt interval. Personal ability and pickup damage also uses the target Frost bonus. Projectile damage checks the hit target's stacks before that hit adds Frost; Deep Freeze samples each target's stacks before consuming them. The projectile samples its Frost bonus and melt interval at birth, preserving them after death/departure. Each subsequent positive icy hit establishes that projectile's interval for the target. |
| Volt | Increase the shared passive/Blink discharge radius, flat damage or stun duration, including deferred reactive discharge and hazard clearing. |
| Symbiote | Increase maximum Life Force weapon bonus, increase Symbiosis Mark amplification, or add target-maximum-HP projectile damage per currently fallen ally. Exclude self, waiting spectators and departed members. Alive allies stop contributing the fallen bonus after revival; sample fallen count and card stacks at projectile birth, then use the struck target's current-wave maximum HP at impact, independently for simultaneous bosses. This extra hit damage uses ordinary encounter protection, amplification, statistics and healing dispatch. |

Symbiote's ordinary team-health fraction sums each ally's upgraded maximum HP. Common maximum-health bonuses therefore compose with Life Force and all healing caps, including allied healing and Rewind restoration.

## Synchronization

The [JSON contract](networking.md#between-wave-progression) carries choices, stacks and personal permanent values. No additional combat records are required. The server alone rolls and commits choices; clients send only a card ID with epoch and cleared wave. The pause does not repeatedly send the frozen final frame. A new-wave room message precedes its immediate tick-zero frame, preserving epoch cleanup and final-hit delivery.
