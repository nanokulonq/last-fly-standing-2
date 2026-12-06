# Combat

Ace guidance, tracers and marks follow [Ace Fly progression](meta-progression.md#ace-fly-extensions). The [echo path](meta-progression.md#kinetic-echo) adds autonomous shots and damageable decoys. Queen companion guidance, autonomous fire and protection follow [Brood progression](meta-progression.md#broodmother-extensions). Volt lightning and dash pulses follow [Volt progression](meta-progression.md#volt-extensions). Symbiote tendrils and charged spores follow [Symbiote progression](meta-progression.md#symbiote-extensions). Cryofly's continuous ray and enemy-to-enemy snowball ricochets follow [Cryofly progression](meta-progression.md#cryofly-extensions), retaining authoritative damage, Frost modifiers and projectile bounds.

Owns authoritative shooting, hits, damage and protection. Implementation: [Engine.java](../backend/src/main/java/game/Engine.java), shared player damage in [Classes.java](../backend/src/main/java/game/Classes.java), dispatching [per-player kit handlers](classes.md#implementation-and-extension-contract). Configurable weapon/damage values and bounds are in [Settings.java](../backend/src/main/java/game/Settings.java).

Cryo, Volt, Ace's [kinetic discs](meta-progression.md#kinetic-discs) and pickup nukes use the [shared combat-target contract](combat-targets.md) for target geometry, eligibility, independent effects and life-bound damage. Encounter adapters own boss-specific rules.

## Shooting and projectile lifetime

Living participants hold fire toward their latest arena cursor point. The server schedules volleys at fixed-step cadence, retaining the 100 volleys/s limit per emitter after modifiers. [Projectiles.java](../backend/src/main/java/game/Projectiles.java) owns immutable projectile definitions with explicit stable style IDs and hit behaviors, independent of class registry order. Each class explicitly selects its default definition; full-charge Volt selects its empowered definition at birth. Shots retain that definition, owner, birth tick, sampled damage, card projectile modifiers and Acceleration flag through owner state/class changes or departure. Frost follows the birth definition; Inertia requires both an Inertia-eligible birth definition and a living owner still using Ace. [Card upgrades](upgrades.md), [class](classes.md) and [item](items.md) modifiers are applied at their defined sampling points.

Player projectiles expire at the arena boundary or their lifetime limit. Preserve the shared active-projectile/hazard budget in [architecture](architecture.md#resource-bounds). Swap-and-pop removal and pooling avoid growing allocation; objects referenced by pending birth deltas cannot be recycled before encoding.

There is no friendly fire or projectile/projectile collision. Timur does not emit aimed enemy shots; synthetic fixtures may inject both projectile teams. Cyan energy, ice, electric plasma and slime charge is cosmetic and overlaps flight, never delaying a shot or replacing its configured velocity; see [rendering](rendering.md#energy-ice-and-slime).

## Boss intersections

Sweep each shot along its movement segment against moving hitboxes. Timur, Kirill and [IT Mentor](mentor.md) use upright ellipses, Bruno uses his gem silhouette and [coconuts](kirill.md#final-phase) use circles. Kirill's [course objects](kirill.md#course-objects) are damage-free circles that absorb shots reaching them first. Resolve the first intersection along the path. Defeated bosses allow shots through. During Bruno's solo fight, shots hitting Timur shatter for zero damage. Timur, Bruno, Mentor and Alexander allow flies through. Timur's [close-range kick](encounters.md#timurs-kick) has its own cooldown and damage. [Kirill's body](kirill.md#body-contact) blocks flies and deals contact damage.

Apply [encounter](encounters.md) protections and phase transitions before declaring a wave cleared. Opening lethal damage cannot skip Bruno. Direct skill/nuke damage must use the same authoritative transition path as shots. An instant skill can clear a wave between ordinary simulation ticks and must trigger its final hit frame before the next wave's epoch/state broadcast.

## Damage and protection

Every shipped boss attack uses its own base damage and [wave growth](waves.md#hp-and-damage-scaling), including sticky tapes, coconut blasts and the formerly fixed-damage attacks. Player damage is not multiplied by hostile wave growth.

All damage sources respect death/waiting status, dash/revival/rewind immunity and Ghost Fly. [Molt](classes.md#queen--broodmother) grants damage immunity through the common vulnerability gate and the damage path. Apply received-damage multipliers before rounding. Rewind handles lethal damage before the equipped class can prevent the remaining HP loss. Positive HP loss triggers the class reaction, including [Brood](meta-progression.md#broodmother-extensions) and [Volt reactive discharge](classes.md#volt--volt). Capacitor samples its full-charge weapon multipliers and empowered style when emitting a shot; discharge flat damage uses the shared boss-damage path. HP/damage use the rounding contract in [player](player.md).

Player projectiles use swept boss intersections; enemy projectiles use segment/circle checks. Tongue shafts/tips, beams, arrows and rotating bars require their own moving-player sweeps so brief crossings and fast movement count. Per-attack/per-hazard hit limits belong to [encounters](encounters.md) and [hazards](hazards.md).

Preserve [independent boss time and contact handling](classes.md#independent-boss-time) when changing collision scheduling. Team Slow Time also scales hostile flight, as described in [items](items.md#timed-and-immediate-effects).

## Confirmed impacts

Every boss shot hit records surface position, angle, actual damage, tick, boss and immutable style. Deflections carry zero damage. Retain the lethal impact through round cleanup, deliver each impact once, then clear pending events. Boundary/lifetime removal is not a boss hit. A shot born and removed between rendered frames still produces its confirmed effect. See [networking](networking.md) for the event/delta contract.

Shared player damage records positive actual HP loss after rounding and lethal-hit protection, including hits that kill. Zero damage, immunity, Rewind and Last Stand produce no player-hit event. Each event supplies a surface point on a fixed visual margin around the player and a recoil angle: away from Timur's body/mouth, Bruno's beam origin, Kirill's body/book, the turnstile center or the coconut blast center; arrows/enemy shots, incoming questions, mumbled phrases and keyboards use their travel direction. Exact overlap falls back to opposite player aim. These are cosmetic events with the bounded delivery/lifecycle contract in [networking](networking.md); they add no movement, stun or gameplay knockback. The universal [hit stagger](rendering.md#player-hit-stagger) replaces the old tongue-only visual kick.
