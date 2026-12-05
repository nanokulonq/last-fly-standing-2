# Arena hazards

Owns flypaper rain, capture/swallowing and rotating turnstiles. Implementation: [ArrowRain.java](../backend/src/main/java/game/ArrowRain.java), [Turnstiles.java](../backend/src/main/java/game/Turnstiles.java). The [Timur settings module](../content/settings/bosses/timur.json) owns rain defaults/ranges and fixed turnstile balance; [content settings](content-settings.md) generates the typed accessors. Phase selection belongs to [encounters](encounters.md). See [Kirill](kirill.md) for questions, keyboards and coconuts, and [rendering](rendering.md#hazards) and [networking](networking.md) for representation and encoding.

Vlad owns independent [arena combines and thrown keys](vlad.md#arena-combines), including their bounded pools and shared discharge/decoy interactions.

## Flypaper rain

Rain runs independently of tongue/lasers outside cutscenes. Spawn fully outside the arena from a compatible random edge in one of eight compass directions; [boundary clipping](arena.md#boundaries-and-aiming) hides births in the external void. Birth lanes avoid living flies and their immediate approach corridor; skip a birth if bounded safe-placement attempts fail. Arrows do not aim at players.

Use cubic ease-out over the configured ramp, with ±10% jitter capped at final intensity. A zero ramp begins at final intensity. In the finale, use final speed/interval immediately without ramp or jitter. Stop new rain when Timur is defeated in the finale.

Each arrow retains birth direction and speed until boss capture. Sweep its entire shaft against moving players: it pierces and can damage each fly only once. Full-tail exit retires a free arrow; removing its head at the boundary would shorten visible danger. Respect [damage protection](combat.md#damage-and-protection). Queen shields intercept whole arrows before player damage; expiring decoys and [Volt discharges](classes.md#volt--volt) can also clear them.

## Capture and swallowing

Any shaft/tail contact with Timur's upright body rectangle captures an arrow, including swept body movement. The head curves toward the mouth at unchanged base speed; the tail follows until entirely swallowed. Arrows never hurt Timur and tongue behavior continues independently.

Predict contact 0.28 seconds ahead to open the mouth and retain the open pose through swallowing. Modes are straight, captured/curving and swallowing. If Timur dies, retire captured arrows; free arrows may finish their flight. Team Slow Time scales flight without rewriting birth velocity, as specified in [items](items.md).

The [shared stun gate](combat-targets.md#stun-and-attack-interruption) blocks new captures and anticipation of free tapes. Already captured tapes continue curving, pulling into the mouth and being swallowed at their existing speed, including their mouth pose. Free tapes continue ordinary flight and player damage through Timur without capture while he is stunned. This gate performs no removal; Volt area cleanup remains separate.

Straight arrows need only birth/removal records, apart from sparse velocity corrections on team-slow transitions. Captured nodes update repeatedly; snapshots include all active arrows without consuming pending deltas.

## Turnstiles

During the turnstile encounter, gates enter from all four edges at constant source-defined speed/interval; room settings cannot change spawn, travel, base damage or per-wave growth. Each rotates once every four seconds. Sweep the two posts and crossbar against moving flies, allowing one hit per gate per fly. The central opening is safe; dash immunity applies. Team Slow Time halves travel while leaving rotation unchanged. Class Frost alone does not affect gates. [Volt discharge](classes.md#volt--volt) clears a whole gate when its solid bars intersect the discharge radius, using the normal removal delta.

During absorption, gates spin/shrink while moving harmlessly into Timur's mouth. This uses the advancing cutscene clock while ordinary motion time is paused; interpolate repeated pull records rather than extrapolating free flight. Healing is time-proportional, independent of gate count; see [encounters](encounters.md).

## Bounds and lifecycle

Rain and gates each cap at 128. Kirill's encounter has its own [flight cap](../backend/src/main/java/game/KirillHazards.java). All participate in the [shared active budget](architecture.md#resource-bounds). Reset on round/lobby/end and clear client state on epoch/disconnect. Send sparse free-flight records and retain objects referenced by pending deltas until encoding.

Sticky tape damage has configurable base damage and [wave growth](waves.md#hp-and-damage-scaling). Turnstiles retain source-defined base damage and wave growth. Intensity and movement timing do not scale automatically.

## Shared hazard interactions

[ArenaHazards.java](../backend/src/main/java/game/ArenaHazards.java) dispatches area interactions on the simulation thread to a fixed, room-owned list of sources. Volt and expiring decoys send one interaction without enumerating hazard types. Each source owns eligibility, intersection geometry, retirement and side effects; the dispatcher owns no hazard objects or generic physics. Actors, drops and friendly shots are ineligible for area removal.

| Source | Area intersection | Discharge | Decoy |
| --- | --- | --- | --- |
| Flypaper rain | Any shaft segment, including shaft thickness | Remove whole arrow | Remove whole arrow |
| Turnstiles | Solid posts/crossbar, including bar thickness | Remove whole gate | Remove whole gate |
| Kirill flights | Flight center inside the area | Remove every flight kind except course objects | Remove mumbled phrases, keyboards and Andrey's/Dima's thrown items; retain incoming questions, falling/cracking coconuts and course objects |
| Enemy projectiles | Projectile center inside the area | Remove | Remove |
| [Mentor torpedoes and Alexander planes](mentor.md#assistant-alexander) | Flight circle intersects the area | Remove | Remove |

Removal reasons distinguish `HIT`, `DISCHARGE`, `DECOY` and `ENCOUNTER_END`. Only discharge and decoy are area requests. A hit remains a source-local collision: depleting a coconut's shot counter forces its damaging burst and extra keyboard through the ordinary coconut outcome path. Discharge retires a coconut silently, without burst, pull or extra keyboard. Encounter-end cleanup is likewise silent and clears every registered source regardless of position; ordinary source resets still own clocks, IDs and pending-delta reset at lifecycle boundaries. Natural expiry, absorption and timed coconut outcomes retain their specialized simulation paths.

Area removal uses each source's existing swap-and-pop/pool/removal-delta path. Projectile and arrow births referenced by pending deltas stay retired until encoding; gate and Kirill deltas read only active objects, so their pools retain their existing immediate recycling rules. Join snapshots do not consume pending removals. Volt's reactive area stays coalesced per player and is dispatched after the collision traversal, before deferred boss damage; the contract does not introduce another queue or permit mutation of a source being traversed.

To add an encounter source, implement `ArenaHazards.Source` and expose the owned instance through the encounter's `hazards()` list. The engine collects these lists once per room alongside its projectile source; it does not enumerate concrete encounter hazards. Its active count participates in the existing shared room budget, alongside its own bounded storage/spawn limits. Implement area eligibility/geometry/removal and encounter-end cleanup in that source; Volt and decoy code require no changes. The owning encounter schedules simulation, wire representation and lifecycle resets under the [encounter contract](waves.md#adding-a-boss). Register client presentation through the [hazard/encounter view contracts](rendering.md#view-registries), preserving sparse upserts and texture/pool ownership.
