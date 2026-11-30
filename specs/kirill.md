# Kirill Zhukov

The host can select Kirill in the [lobby](multiplayer.md#membership-and-host). Kirill uses the primary boss health and movement settings in [Settings.java](../backend/src/main/java/game/Settings.java). The encounter state machine lives in [Kirill.java](../backend/src/main/java/game/Kirill.java), with hazard simulation and balance in [KirillHazards.java](../backend/src/main/java/game/KirillHazards.java).

## Preparation and interview

- **Подготовка к собесу** starts the round. Kirill pursues the nearest living, unstunned fly. In range he telegraphs a swing with the Java study guide. He commits the swing to that target and direction. The hit damages the fly, stuns a surviving fly for 0.5 motion seconds and selects the nearest other eligible fly for the next pursuit. Leaving the strike area or blocking the damage avoids the stun.
- **Собес** starts after 30 seconds of simulation time. Kirill drinks and heals 20% of his current health, capped at maximum. He stays in place with his keyboard, typing `log.info()` and `sout` above him.
- After 30 seconds of interview, Кирилл displays «Мы напишем вам позже», throws his keyboard toward the farthest living fly and returns to preparation. The cycle runs independently of Frost and Slow Time. Boss-local slow applies to pursuit and the book swing.

Rotating, randomly colored Java Core questions fly toward Kirill throughout the active encounter. Questions use the supplied [Russian bank](../frontend/src/assets/java-core-questions.txt) during both early phases. Contact embarrasses Kirill and does zero boss damage. During the interview, questions reverse direction at triple speed and can damage flies. Thrown keyboards also damage flies on contact. Both use swept collisions and the shared [damage gate](combat.md#damage-and-protection).

## Final phase

The first zero HP starts a one-second Terminator cutscene. Clear combat flight, pause the motion clock and resume at full health with fresh Frost. Kirill returns in a Hawaiian shirt for **Выход на ВУ**, pursues the nearest living fly and receives questions from the [English bank](../frontend/src/assets/java-core-questions-en.txt). Victory requires defeating him in this phase.

Coconuts fall from the top at randomly selected positions. A falling coconut touching Kirill heals him for 8% of maximum HP capped at full, with «Мотивация от Саида». Other coconuts stop in the arena and shake and crack for 1.5 motion seconds before resolving one of two outcomes.

- **бан LinkedIn** damages nearby flies.
- **Мок-собеседование** pulls living flies inside its radius to the center over half a second. Player control over movement and dash resumes afterward. A fly can still fire and cast while being pulled.

Both bursts make Kirill throw a keyboard toward the nearest eligible fly. A coconut absorbs three to five projectiles before bursting with the damaging LinkedIn outcome. The electric laser on **R** is available to every class in this phase. Aim to disintegrate the first coconut in the beam safely. The weapon has a three-second per-fly cooldown.

Stun interrupts movement, dash, firing and ability casts. Revival and Rewind clear both stun and pull. Team Slow Time scales question, keyboard and coconut travel. The cracking timer and both player control timers use the unscaled motion clock. The phase clock, lifecycle and non-consuming hazard snapshot follow [game loop](game-loop.md) and [networking](networking.md).
