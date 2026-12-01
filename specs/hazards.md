# Arena hazards

Owns flypaper rain, capture/swallowing and rotating turnstiles. Implementation: [ArrowRain.java](../backend/src/main/java/game/ArrowRain.java), [Turnstiles.java](../backend/src/main/java/game/Turnstiles.java). [Settings.java](../backend/src/main/java/game/Settings.java) owns rain defaults/ranges and fixed turnstile balance. Phase selection belongs to [encounters](encounters.md). See [Kirill](kirill.md) for questions, keyboards and coconuts, and [rendering](rendering.md#hazards) and [networking](networking.md) for representation and encoding.

## Flypaper rain

Rain runs independently of tongue/lasers outside cutscenes. Spawn fully offscreen from a compatible random edge in one of eight compass directions. Birth lanes avoid living flies and their immediate approach corridor; skip a birth if bounded safe-placement attempts fail. Arrows do not aim at players.

Use cubic ease-out over the configured ramp, with ±10% jitter capped at final intensity. A zero ramp begins at final intensity. In the finale, use final speed/interval immediately without ramp or jitter. Stop new rain when Timur is defeated in the finale.

Each arrow retains birth direction and speed until boss capture. Sweep its entire shaft against moving players: it pierces and can damage each fly only once. Full-tail exit retires a free arrow; removing its head at the boundary would shorten visible danger. Respect [damage protection](combat.md#damage-and-protection). Queen shields intercept whole arrows before player damage; expiring decoys and [Volt discharges](classes.md#volt--volt) can also clear them.

## Capture and swallowing

Any shaft/tail contact with Timur's upright body rectangle captures an arrow, including swept body movement. The head curves toward the mouth at unchanged base speed; the tail follows until entirely swallowed. Arrows never hurt Timur and tongue behavior continues independently.

Predict contact 0.28 seconds ahead to open the mouth and retain the open pose through swallowing. Modes are straight, captured/curving and swallowing. If Timur dies, retire captured arrows; free arrows may finish their flight. Team Slow Time scales flight without rewriting birth velocity, as specified in [items](items.md).

Straight arrows need only birth/removal records, apart from sparse velocity corrections on team-slow transitions. Captured nodes update repeatedly; snapshots include all active arrows without consuming pending deltas.

## Turnstiles

During the turnstile encounter, gates enter from all four edges at constant source-defined speed/interval; room settings cannot change spawn, travel, base damage or per-wave growth. Each rotates once every four seconds. Sweep the two posts and crossbar against moving flies, allowing one hit per gate per fly. The central opening is safe; dash immunity applies. Team Slow Time halves travel while leaving rotation unchanged. Class Frost alone does not affect gates. [Volt discharge](classes.md#volt--volt) clears a whole gate when its solid bars intersect the discharge radius, using the normal removal delta.

During absorption, gates spin/shrink while moving harmlessly into Timur's mouth. This uses the advancing cutscene clock while ordinary motion time is paused; interpolate repeated pull records rather than extrapolating free flight. Healing is time-proportional, independent of gate count; see [encounters](encounters.md).

## Bounds and lifecycle

Rain and gates each cap at 128. Kirill's encounter has its own [flight cap](../backend/src/main/java/game/KirillHazards.java). All participate in the [shared active budget](architecture.md#resource-bounds). Reset on round/lobby/end and clear client state on epoch/disconnect. Send sparse free-flight records and retain objects referenced by pending deltas until encoding.

Sticky tape damage has configurable base damage and [wave growth](waves.md#hp-and-damage-scaling). Turnstiles retain source-defined base damage and wave growth. Intensity and movement timing do not scale automatically.
