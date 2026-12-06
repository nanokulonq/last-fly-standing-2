# Between-wave upgrades

Owns permanent attempt bonuses and the paused card choice in endless mode. Implementation and canonical card names, amounts, units and numeric guards: [Upgrades.java](../backend/src/main/java/game/Upgrades.java). Presentation: [Upgrades.tsx](../frontend/src/Upgrades.tsx); authoritative per-player values used by HUD and prediction: [progression.ts](../frontend/src/progression.ts). World pickups remain under [items](items.md).

## Choice and lifecycle

After every complete endless encounter, each connected current-match participant receives three distinct random Common cards and selects one. After each even-numbered cleared wave, each also receives three distinct Rare cards for their selected class and independently selects one. Every loadout has eleven compatible Common cards. Broodmother has three base Rare cards, and each other class has seven. Equipped passive branches add or adapt compatible cards. Draw without replacement within each category from the eligible pool; cards belonging to other classes or incompatible weapons never appear. Team-support cards remain eligible in solo play and after ally departures. Rolls are personal; already owned cards remain eligible and may be selected again until their cap. Epic and Legendary cards and damage-free rewards are not implemented. Boss battle ends normally without a draft.

The final lethal frame precedes the choice broadcast. The room remains `PLAYING`, with the same wave and epoch. Freeze simulation, motion, elapsed and survival clocks, input, casts and all gameplay until every remaining participant has completed every offered category. Dead participants choose too. Waiting spectators see progress without receiving cards or holding up the match. Departures immediately leave the readiness set; host migration requires no special readiness rule. Elimination and surrender retain their ordinary defeat priority.

Once everyone is ready, the next simulation step starts the next wave, using ordinary [wave recovery](waves.md#transition-and-recovery) with each participant's upgraded maximum HP and stamina. Choices do not time out or auto-select. The choice overlay offers Leave room and host Surrender. Reject stale epoch/wave, spectator, unknown/unoffered and second selections without changing progress.

Stacks survive death, pickup revival, Rewind, wave recovery and kit transient resets. Match end closes all offers and retains the final counters for truthful results health presentation. Lobby and new match clear counters and offers; completed-attempt bonuses never carry into another attempt. Class choice remains locked during play. Store a fixed counter array and at most six offered card IDs per participant, without retaining draft history.

## Stat composition

For equipped [Cryofly ray branches](meta-progression.md#cryofly-extensions), Heavy Caliber increases the independently configured beam DPS and displays current/next HP/s. Frequent Frost replaces Quick Feet, increasing Frost application cadence by 8% per card and displaying pulses/s; it does not change ray DPS. Wide Ray replaces Ballistics, adding 10% of the base hit width per card. Ray visuals scale to the authoritative upgraded width.

Common cards improve ordinary projectile damage, fire rate, movement speed, maximum HP, stamina regeneration, dash cost/speed, projectile velocity, maximum stamina, healing received or pickup collection radius. Dash speed changes travel distance without changing duration or immunity. Pickup radius changes swept collection for every drop without moving the drop. Healing received applies to hearts and abilities; it never changes revival HP, Rewind restoration, wave recovery or voluntary health costs. Positive percentage increases add against the relevant base value; flat increases add directly. Repeated cost/cooldown/growth-time reductions multiply the remaining value. Percentage-point skill bonuses add to the configured percentage. Temporary items, passive stacks and active abilities compose afterwards. Cadence retains the shared emission ceiling. Companions copy upgraded owner damage, cadence and projectile speed.

Each card shows its current permanent value and the value after one additional selection, in explicit units, plus the number already owned. These values exclude temporary effects and active passive stacks. Chosen categories cannot be changed; the room shows each participant's readiness. Layout, rarity colors and responsive overflow belong to [UI](ui.md#upgrade-choices). HUD health/stamina, overhead health, movement/dash prediction, ability descriptions/counters and mist geometry use the personal upgraded values, while room balance controls continue showing base settings.

Finite guards live in `Upgrades.STACK_LIMIT` and `VALUE_LIMIT`; individual counter caps belong to `Card.limit()`. A card at its counter limit or an effective numeric limit leaves the eligible pool. Exclude cards whose current effective value equals their value at the maximum counter (including zero-base multipliers, maximum fire rate and minimum cooldown/growth intervals). Keep cards with future gains even when the next stack rounds to the same motion tick. Exhausted categories can contain fewer than three cards or no choice. Positive costs and cooldown/growth intervals have a one-tick numeric floor, and interval changes round to motion ticks. The shared projectile/hazard cap remains authoritative. Companion emission stops at that cap; presentation grows reusable companion rigs only when needed, bounded by the maximum configured cap plus the card counter limit. Never allocate a full maximum swarm upfront.

Symbiote tendril loadouts replace Quick Feet with Regenerative Tissue and Ballistics with Long Tendril. These increase base self-healing per second and contact range; healing received and Insatiable compose afterwards. Heavy Caliber displays independent tendril DPS/HP/s; Life Force cards still affect the retained passive multiplier. Nutrient Reserve/Overgrowth retain the ordinary Common catalog because uncharged attacks remain ordinary slime projectiles. Heavy Caliber and Fallen Allies do not amplify spore drain.

## Rare modifiers

Growing Cold is exclusive to either Cryofly ray. Each card adds 5 percentage points of damage bonus per completed second of contact with the same enemy, up to 25 percentage points per card after five seconds. Both values stack additively: 5/25, 10/50, 15/75, through 50/250 at ten cards. Apply the resulting multiplier to ray damage before ordinary target modifiers; it does not amplify other damage sources. The card displays current/next growth rate and maximum bonus separately. The counter cap is ten and removes the card from future offers. Contact tracking, grace and cleanup belong to [ray mechanics](meta-progression.md#cryofly-extensions).

Strong Piercing is exclusive to Piercing Winter Ray. Each card adds ten percentage points to the second target's damage fraction, from 50% to 100%; five cards reach the cap and remove it from offers. It never adds targets. Cryofly's seven existing Rare cards remain eligible on both ray branches and all projectile branches.

For either tendril, Fallen Allies adds a percentage of tendril DPS per currently fallen ally, instead of target-maximum-HP projectile damage. It does not increase self-healing. Revival/departure updates the live count; self and waiting spectators are excluded. Insatiable additionally offers Fast Metabolism, which multiplicatively reduces its time to maximum growth, rounded to motion ticks with the ordinary one-tick floor; maximum damage/healing bonus stays unchanged.

Both colony nodes add Virulent Spores (an additive increase against the base current-HP drain fraction) and Persistent Colony (extra infection time). Overgrowth also adds Sprawling Colony (an additive increase against the base non-recursive spread radius). Each of these three Rare cards caps at ten selections; capped cards leave offers. Refresh restores the full upgraded duration without stacking drains. Personal progression publishes upgraded duration, drain percentage and radius for descriptions. Exact card increments and caps belong to [Upgrades.java](../backend/src/main/java/game/Upgrades.java).

| Class | Modified behavior |
| --- | --- |
| Ace | Increase Inertia capacity, refresh lifetime or damage per stack; extend Afterburner or increase its movement bonus; shorten Overload cooldown or increase its hit-extension limit. The extension-limit card leaves initial Overload duration unchanged. Capacity applies both to ordinary gains and pinned stacks; the upgraded refresh lifetime also applies after Overload. |
| Broodmother | Increase companion capacity/damage, or shorten the undamaged growth interval. Companion-only damage cards affect normal companion shots. Apply the upgraded fresh growth interval after damage, a successful sacrifice, revival and wave reset. |
| Cryofly | Increase personal boss damage per existing target Frost stack, enlarge/extend Icy Mist or shorten its cooldown, lengthen each stack's melt interval, or increase Deep Freeze damage per consumed stack or slow/freeze duration. The duration bonus applies to partial and complete freezes independently on every target. Personal ability and pickup damage also uses the target Frost bonus. Projectile damage checks the hit target's stacks before that hit adds Frost; Deep Freeze samples each target's stacks before consuming them. The projectile samples its Frost bonus and melt interval at birth, preserving them after death/departure. Each subsequent positive icy hit establishes that projectile's interval for the target. |
| Volt | Increase the shared passive/Blink discharge radius, flat damage or stun duration, including deferred reactive discharge and hazard clearing. Long Shock adds 0.25 seconds per selection, caps at two and leaves offers at the cap. Weapon cards raise the full-charge endpoint of Capacitor's damage/fire-rate scaling. Other cards extend Overvoltage or shorten Blink cooldown. The cooldown reduction applies to normal Blink, reduced Blink during Overvoltage and the remaining-cooldown clamp when activating E. Full-charge rate retains the shared emission ceiling; the card displays effective full-charge shots/s before temporary effects. |
| Symbiote | Increase maximum Life Force weapon bonus, increase Symbiosis Mark amplification/duration, extend Common Cause or increase its healing fraction, increase heart healing given to allies, or apply the branch-specific Fallen Allies bonus described above. For ordinary projectiles, sample fallen count and card stacks at birth, then use the struck target's current-wave maximum HP at impact, independently for simultaneous bosses. This extra hit damage uses ordinary encounter protection, amplification, statistics and healing dispatch. Additional passive-branch cards follow the rules above. |

Heart healing to allies composes the collector's Generous Donor modifier with each recipient's Good Absorption modifier, once each; Generous Donor never boosts the collector's personal healing. Common Cause applies its caster's upgraded lifesteal fraction and the recipient's healing multiplier before accumulating fractional healing, then delivers the rounded amount without applying the recipient bonus again. Overhealing and link/reset cleanup retain their ordinary rules.

Symbiote's ordinary team-health fraction sums each ally's upgraded maximum HP. Common maximum-health bonuses therefore compose with Life Force and all healing caps, including allied healing and Rewind restoration.

## Volt passive branch cards

Arc Cannon and Return Current replace ineffective Common Quick Feet/Ballistics offers with Conductive Channel (lightning hit width) and Long Arc (jump radius). Heavy Caliber displays and raises lightning HP/s. The Rare Impulse Accelerator is excluded for lightning; Arc Resonance adds a capped permanent DPS bonus and Closed Circuit is available only for Return Current, raising the return fraction to its cap. Existing High Voltage still affects full-charge lightning damage. These cards never add projectile speed or cadence scaling to continuous DPS.

Static Field and Breakdown retain ordinary projectile cards and gain Rare Static Potential, adding flat dash-pulse damage from the zero base. Existing Wide Spark and Live Wire affect both dash pulses; Long Shock affects Breakdown stun and ordinary reactive/Blink stuns, while Static Field remains unable to stun. Exact increments and limits belong to [Upgrades.java](../backend/src/main/java/game/Upgrades.java). Permanent snapshots expose personal lightning DPS, pulse damage, width, jump radius and return fraction for HUD/descriptions; authoritative geometry and damage use those same values.

## Ace passive branch cards

The [Ace branch](meta-progression.md#ace-fly-extensions) swaps cards based on the endpoint equipped for the attempt.

| Rarity | Eligible loadout | Replaces | Effect |
| --- | --- | --- | --- |
| Common | Auto Aim and descendants | Ballistics | **Lead Sight** adds 10% of the base guidance acquisition range per card. The turn-rate and angle caps still govern each shot. |
| Rare | Tracer Belt and Zeroed Target | Red Bull | **Heated Belt** adds 0.5 percentage points to the full-Inertia tracer chance per card for up to six cards (2% → 5%). |
| Rare | Wide Front | Red Bull | **Sustained Barrage** adds 0.3 seconds to fan mark duration per card for up to five cards (5 s → 6.5 s). |

Lead Sight affects guided ordinary shots, tracers and fan pellets. Wide Front rolls at the base tracer chance and uses its upgraded duration from the fan's second qualifying impact. The capped Rare replacements leave future offers when fully stacked. Card values and the equipped-passive HUD display personal acquisition range, proc chance or mark duration where applicable.

## Ace echo card proposals

The [Kinetic Echo path](meta-progression.md#kinetic-echo) currently uses the ordinary Ace cards. The following replacements are proposals.

| Rarity | Eligible loadout | Replaces | Proposed effect |
| --- | --- | --- | --- |
| Common | Kinetic Echo and descendants | Ballistics | **Persistent Echo** adds 0.2 seconds to echo lifetime per selection, up to 4 seconds total. |
| Rare | Coordinated Volley II | Red Bull | **Resonance** adds 1 percentage point to the on-hit echo chance per selection, up to 15%. |
| Rare | Parting Gift | Red Bull | **Reinforced Decoy** adds 2 percentage points of owner maximum HP per echo per selection, up to 20%. |

## Ace disc cards

The [Kinetic Discs path](meta-progression.md#kinetic-discs) replaces cards according to the equipped node.

| Rarity | Eligible loadout | Replaces | Effect |
| --- | --- | --- | --- |
| Common | Kinetic Discs and descendants | Ballistics | **Balanced Rim** adds 10% of the configured orbit radius per selection, up to 50%. |
| Rare | Launch Circuit without a terminal | Red Bull | **Heavy Rim** adds 200 percentage points of current shot damage to each launched disc contact per selection. |
| Rare | Return Trajectory | Red Bull | **Extended Circuit** adds 100 units to outbound range per selection, up to 1,500 units. |
| Rare | Circular Saw | Red Bull | **Reinforced Teeth** adds 100 percentage points of current shot damage per second to each embedded disc per selection. |

Heavy Rim and Reinforced Teeth use the shared attempt stack bound without a card-specific limit. Balanced Rim and Extended Circuit leave the pool when full. Disc simulation, personal tooltips and card previews use the same effective values.

## Broodmother passive branch cards

The [Brood paths](meta-progression.md#broodmother-extensions) add Rare cards to the base pool. Common offers follow the standard rules.

| Eligible loadout | Rare card | Effect |
| --- | --- | --- |
| Focus Fire and descendants | **Keen Antennae** | Adds 10% of the base guidance range per card for up to four selections. Guided companion shots capture the upgraded range at birth. |
| Locked in | **Watch Volley** | Adds 15% to the autonomous volley rate per card for up to three selections. The bonus multiplies the shared cadence before its ordinary ceiling. Manual shots and companion volleys fired with them use the ordinary cadence. Both modes share the pending cooldown. |
| Living Armor and descendants | **Tight Formation** | Adds 0.5 percentage points to each companion's reduction for up to three selections. Each companion still reduces the remaining incoming damage multiplicatively. |
| Last Stand | **Last Bulwark** | Adds 0.25 seconds of invulnerability after a successful Last Stand for up to four selections. |

Offer previews and equipped-passive HUD descriptions use the authoritative permanent values before temporary effects.

## Synchronization

The [JSON contract](networking.md#between-wave-progression) carries choices, stacks and personal permanent values. No additional combat records are required. The server alone rolls and commits choices; clients send only a card ID with epoch and cleared wave. The pause does not repeatedly send the frozen final frame. A new-wave room message precedes its immediate tick-zero frame, preserving epoch cleanup and final-hit delivery.
