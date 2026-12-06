# Combat targets

Owns the simulation contract used by Cryo, Volt, Swarm Strike and pickup nukes. Implementation: [CombatTarget.java](../backend/src/main/java/game/CombatTarget.java), [CombatTargets.java](../backend/src/main/java/game/CombatTargets.java) and the [encounter adapters](waves.md#adding-a-boss). Projectile collision and encounter attack state machines remain under [combat](combat.md) and their encounter specifications.

## Identity, geometry and eligibility

Each encounter supplies an immutable, nonempty list of targets at wave initialization. The list is bounded by `CombatTargets.LIMIT`, with unique stable string IDs within the encounter. Each target provides a separate presentation ID, current life/stage generation, center, hitbox half extents, current and current-wave maximum HP, activity, vulnerability and its authoritative damage adapter. Gameplay consumers enumerate this list without primary/secondary slots, boss-name checks or encounter-phase checks.

Area effects test their circle against each target's hitbox bounds. Eligibility requires activity, positive HP and vulnerability. Encounter adapters own these predicates; in particular, Timur is inactive during Bruno's solo fight. The ordinary cutscene gate also prevents damage. Target damage records the same confirmed impact and actual HP-loss statistics as projectile damage and uses encounter protections/transitions. Resolve wave completion after the entire instant cast.

Targets and their mutable effects belong to the engine's simulation thread. Create the bounded adapters once per wave, rather than per step. Their stable IDs survive repeated encounters, but a new wave replaces the target objects. Pending attacks must match both the currently registered object and its captured life/stage generation; a matching string/presentation ID alone is insufficient.

## Life and stage boundaries

Generations increase explicitly at encounter-owned boundaries, even when returning to an earlier named stage. Timur's shared encounter-stage transitions invalidate pending attacks on both of its targets. Kirill's transformation invalidates attacks on his previous life; preparation/interview cycles share a generation. Per-target adapters can advance one target independently without changing another target's generation.

A stage change does not itself erase effects. Encounter revival boundaries reset Frost, Deep Freeze and the fractional clock remainder according to [Timur/Bruno](encounters.md#encounter-sequence) and [Kirill](kirill.md#final-phase); Volt stun deadlines continue on the paused motion clock. Wave starts, match end and lobby clear all target effects and queued class damage under the [game-loop lifecycle](game-loop.md).

## Independent effects and bounded deferred damage

Each target owns Frost stacks/melt deadline, Deep Freeze power/deadline, full-freeze stun deadline, Volt stun deadline and its fractional team-scaled action-clock remainder. No effect pool is shared between targets. Frost melting, movement composition and action-clock scaling visit the same target records; encounter adapters retain attack-specific skipped-step/contact timing. The gameplay rules remain in [classes](classes.md#independent-boss-time).

Each target owns at most one [Swarm Strike](classes.md#queen--broodmother) dive or poison. Its movement multiplier composes with the other slows. Poison pulses resolve through the encounter damage adapter and ordinary impact/statistics bookkeeping using the fixed damage per companion. A stage change invalidates both the dive and the poison.

Cryo E samples every eligible target with stacks before applying damage, consumes each pool independently and spends one cooldown. Volt applies stun to every eligible target touching the discharge area. It refreshes each stun to the later deadline without overwriting Frost or Deep Freeze.

Reactive Volt damage coalesces in a reusable bounded per-player batch keyed by target object and generation. Resolve it after the current collision traversal, keeping phase cleanup from invalidating the visited hazard list. Each discharge is rounded before accumulation. Stale, inactive, dead or protected targets receive no queued damage. Blink uses the same target contract with an immediate bounded batch. Hazard clearing retains the independent [shared hazard interaction contract](hazards.md#shared-hazard-interactions).

Nukes choose uniformly among eligible targets at collection, track only that selection and capture its generation. On expiry, damage only that same current eligible target. Death, replacement or a generation change never causes retargeting. The fall, damage percentage and bomb cap belong to [items](items.md#timed-and-immediate-effects).

## Stun and attack interruption

Full Deep Freeze (Cryo E consuming at least ten stacks), Blink discharge and reactive Volt discharge use the same action gate. A target cannot move, start or continue attacks, deal body/attack damage, advance voluntary phase actions, capture new arena objects, or absorb/reflect questions while stunned. Partial slows, Frost and Cryo Q do not close this gate. Geometry that blocks movement remains solid. Each encounter-owned target adapter implements `interruptAttacks`; the shared status system never enumerates boss types.

On the transition from allowed to blocked actions, record one pending interruption on that target. The gate closes immediately, including for later victims in the current collision traversal. Flush interruptions outside traversals, before deferred hazard clearing and damage, or before direct skill damage. Clear warning/active hitboxes, target locks and attack state; enter the attack's ordinary cooldown. The interrupted cooldown uses an absolute motion-clock deadline measured from the initial interruption, so it elapses during stun, pauses in cutscenes, and is never restarted by a stun refresh. Expiry permits a new attack; the cancelled attack cannot resume. Ordinary non-interrupted cooldowns retain their boss-local timing.

Cryo and Volt keep independent stun deadlines per target; the gate opens only after both expire. Refreshing a source keeps its later stun deadline. A later partial Deep Freeze does not shorten an existing full-freeze stun; its partial slow may remain after the stun expires. Ice and electrical presentation retain separate source data. Stage changes discard pending interruptions before they can affect a new stage; already applied effects retain the lifecycle rules above. Reset clears pending interruption state with effects. Storage is bounded per registered target and introduces no per-step command objects or extra hazard queues.

Independent arena objects continue simulation and damage. Stun does not perform area cleanup; Volt's separate discharge interaction still does. Source-specific exceptions and retained interactions belong to [hazards](hazards.md#capture-and-swallowing) and [Kirill](kirill.md).

## Presentation compatibility

This contract generalizes simulation targeting. The shipped encounters retain their existing binary presentation slots and IDs. Classes/Volt serialization maps registered target effects into the existing primary and Bruno slots, while Alexander, Dima and Yaroslav carry independent effects in the [Mentor](networking.md#combat-frame-layout) and Kirill sections; nukes encode the selected target's presentation ID. New target presentation state follows the owning encounter section contract. A new visible boss still requires the corresponding [networking](networking.md#combat-frame-layout) and presentation support.
