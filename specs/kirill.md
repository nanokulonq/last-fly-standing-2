# Kirill Zhukov

Kirill occupies one boss slot in the [endless wave cycle](waves.md). Kirill has independent base HP and shares the primary boss movement setting in [Settings.java](../backend/src/main/java/game/Settings.java). Encounter durations, intervals and radii are fixed by the [Kirill settings module](../content/settings/bosses/kirill.json) and cannot be changed through room settings. [Content settings](content-settings.md) generates their `KirillSettings` accessors. Gameplay durations are rounded to fixed simulation steps. The state machine and hazards live in [Kirill.java](../backend/src/main/java/game/Kirill.java) and [KirillHazards.java](../backend/src/main/java/game/KirillHazards.java).

## Preparation and interview

- **Подготовка к собесу** starts his wave. Kirill pursues the nearest living, unstunned fly. In range he locks the initial direction and telegraphs his book swing. During the active window, sweep the marked areas against every living fly each motion step while the attack is active. Each fly can be hit once per swing. A surviving fly that takes book damage is stunned for the configured duration. Dash immunity, Ghost Fly and Rewind can prevent the hit from stunning. After dealing book damage, Kirill selects the nearest eligible fly outside the set of flies already hit by the swing.
- **Собес** starts when the configured preparation time expires. Kirill drinks and heals 20% of his current health, capped at maximum. He stays in place with his keyboard, typing `log.info()` and `sout` above him.
- When the configured interview time expires, Kirill displays «Мы напишем вам позже», throws his keyboard toward the farthest living fly and returns to preparation. The cycle runs independently of Frost and Slow Time. [Volt stun](classes.md#volt--volt) pauses the phase and attack clocks. Boss-local slow applies to pursuit, the book swing and its cooldown. Full freeze pauses the book attack.

Randomly colored Java Core questions fly toward Kirill without rotating throughout the active encounter. Questions use the supplied [Russian bank](../frontend/src/assets/java-core-questions.txt) during both early phases. Contact embarrasses Kirill and does zero boss damage. Incoming and reflected questions both deal the configured question damage to a vulnerable fly (base default 1 HP, with the same room balance and wave scaling as other attacks). Each question uses the existing fixed-radius swept circle check, independent of text rotation or glyph measurement, and pierces players without stopping. Like flypaper arrows, a question can damage each fly only once over its entire lifetime, including after reflection; protected contacts do not spend that hit, while Rewind rescue does. For incoming questions, damage every vulnerable fly intersected before Kirill along the sweep, then apply the existing embarrassment/reflection behavior at boss contact. During the interview, questions reverse direction at triple speed and their text rotates with the existing reflected-flight animation. Thrown keyboards still stop at their first vulnerable player contact, using the same swept hit path and shared [damage gate](combat.md#damage-and-protection).

## Body contact

Kirill's upright ellipse is solid in every combat phase, including while fully frozen. Sweep it against the flies' movement with fly-radius padding. Resolve the contact on the outside so flies can slide along the body, including during a dash. The body deals its configured, [wave-scaled](waves.md#hp-and-damage-scaling) damage per fly on contact, with the configured interval between damage ticks. Damage protection and Volt stun preserve HP while the body continues to block movement. Kirill leaves clearance between the body and the arena edges.

## Final phase

The first zero HP starts the Terminator cutscene for the configured duration. Clear combat flight, pause the motion clock and resume at full health with fresh Frost. Kirill returns in a Hawaiian shirt for **Выход на ВУ**, pursues the nearest living fly and receives questions from the [English bank](../frontend/src/assets/java-core-questions-en.txt). The wave clears only after defeating him in this phase.

Book, body contact, incoming/reflected questions, keyboards and coconut blasts each have independently configurable base damage and wave growth under [wave scaling](waves.md#hp-and-damage-scaling).

Coconuts fall from the top at randomly selected positions. A falling coconut touching Kirill heals him for 8% of the current wave's maximum HP capped at full, with «Мотивация от Саида». Other coconuts stop in the arena and shake and crack for the configured duration before resolving one of two outcomes.

- **бан LinkedIn** damages nearby flies.
- **Мок-собеседование** pulls living flies inside its radius toward the center over the configured duration. Kirill's body still blocks this movement. Player control over movement and dash resumes afterward. A fly can still fire and cast while being pulled.

Both bursts make Kirill throw a keyboard toward the nearest eligible fly. A coconut absorbs three to five projectiles before bursting with the damaging LinkedIn outcome. Area interactions and encounter-end removal follow the [shared hazard contract](hazards.md#shared-hazard-interactions), retaining ordinary flight removal deltas and distinguishing shot depletion from silent cleanup.

Stun interrupts voluntary movement, dash, firing and ability casts. Revival and Rewind clear both stun and pull. Team Slow Time scales question, keyboard and coconut travel. The cracking, contact damage and player control timers use the unscaled motion clock. The phase clock, lifecycle and non-consuming hazard snapshot follow [game loop](game-loop.md) and [networking](networking.md).
