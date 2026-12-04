# Vlad Levchik

Owns the independent `VLAD` encounter in the shuffled wave registry and single-boss selector. Implementation: [VladEncounter](../backend/src/main/java/game/VladEncounter.java), [VladFlights](../backend/src/main/java/game/VladFlights.java) and [VladView](../frontend/src/Vlad.ts). Canonical editable defaults and bounds live in [Vlad settings](../content/settings/bosses/vlad.json); HP and each attack use independent [wave/player scaling](waves.md#hp-and-damage-scaling).

## Movement and attacks

Vlad pursues the nearest living connected participant, with eligible decoys taking priority. He stops short of the target and stays within his current elliptical hitbox margins. His passable body is a registered [combat target](combat-targets.md), supporting ordinary player attacks, Cryo, Volt, Symbiote and nukes. Horizontal pursuit selects facing; vertical pursuit retains it. The wrench swing retains its selected facing until the pose finishes.

The aimed throw emits three straight keys toward the current pursuit target, at the sampled aim angle and the configured positive/negative cone offset. A separate all-player deadline emits the same three-key cone toward every living connected participant. Both deadlines may fire together; dead players and waiting spectators receive no targeted volley. Keys do not home. Resolve swept relative flight/player contact against the earliest unprotected fly, breaking ties by player ID; one key damages one fly and disappears. Default damage is one HP.

A close wrench strike sweeps player movement relative to Vlad, including skipped partial-slow steps. Each eligible nearby fly takes the configured damage once on that strike; no forced movement is applied. A shared boss-local cooldown prevents repeated strikes. Full freeze/stun gates pursuit, throws and melee and clears the active swing. Idle attack cooldowns pause with Vlad's independent clock. Already launched flights and arena combines continue on team-scaled motion time.

## Arena combines

Combines spawn entirely outside a compatible edge in one of eight compass directions without aiming at players. A bounded placement search rejects births whose initial approach corridor intersects living flies. The supplied cutter points forward for every travel direction. Default visible width is approximately four rendered fly widths. Combines travel straight, sweep their full circular hitbox against moving players, pierce flies and damage each eligible fly only once per combine. They retire only after the full body leaves the arena or their configured lifetime expires.

Both flight sources participate in the shared room projectile budget, [Volt discharge/decoy area removal](hazards.md#shared-hazard-interactions), and lifecycle cleanup. Each retains at most 128 active objects, a reusable pool, eight hit identities per combine and bounded pending removal IDs. Straight flights send sparse births/removals and team-speed corrections; snapshots include every active flight without consuming deltas. Encoding selects active objects, allowing removed objects to return immediately to the pool. Saturated pending removals suppress births until broadcast. Epoch reset clears IDs and deltas while retaining pools.

## Stimulant and second life

The first lethal hit leaves Vlad at zero HP and starts a paused cutscene instead of completing the encounter. Invalidate the old target generation, clear projectiles/flights and the swing, and use [shared cutscene semantics](game-loop.md#clocks-and-cutscenes). Vlad says the intentional Russian line «ААААААА, МНЕ НУЖНО ГЗТ», then raises a syringe and injects himself. During the second half his HP rises to the same current-wave maximum and his visual size grows. The camera focuses on Vlad and returns before combat resumes.

At resumption, reset target effects, invalidate the transition generation, restore full HP, reset attack cooldowns and clamp the enlarged body inside the arena. The second-phase multiplier scales Vlad's body/hitbox, pursuit speed, melee reach and thrown-key radius/speed. Defaults double those values. Attack cadence, damage, HP maximum, cone angles and combine parameters retain their values. Defeating this second life completes the encounter. Reset/restart returns to the first life without retained effects or flights.

## Presentation

Use the supplied [character parts and walking reference](../frontend/public/assets/vlad/) with the original leg/arm/head pivots, opposing limb phases, foot lift, body bob and cycle timing. Mirror the complete rig for leftward walking. The front hand retains its supplied wrench and swings for melee. The stimulant uses a prebuilt alternate empty hand, syringe and moving plunger. Animation only changes transforms/visibility of cached sprites and geometry. Keys use the wrench paths extracted from the supplied SVG; combines use the supplied forward-facing art. Both client flight pools are bounded and retained through resets. Teardown destroys owned views while preserving shared textures.

The supplied [background](../frontend/public/assets/arenas/vlad_background.webp) covers Vlad's arena. HUD and lobby/settings text support RU/EN; the cutscene line stays Russian. Hurt audio temporarily uses the standard Timur hurt bank. Wire target ID is 5; the [Vlad section](networking.md#section-envelope-and-compatibility) supplies phase, scene start, facing, gait/swing clocks, size and both sparse flight sources.
