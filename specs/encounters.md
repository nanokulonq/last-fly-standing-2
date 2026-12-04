# Encounters

Owns the Timur and Bruno encounter, one boss slot in the [endless wave cycle](waves.md). [TimurEncounter.java](../backend/src/main/java/game/TimurEncounter.java) owns Timur's body, phases, tongue, kick, [Bruno](../backend/src/main/java/game/Bruno.java), rain and gates, including their update/cleanup scheduling. Shared ownership and registration rules belong to [waves](waves.md#adding-a-boss). Host-configurable HP, movement, tongue, kick distance and tracking values belong to [Settings.java](../backend/src/main/java/game/Settings.java). See [Kirill Zhukov](kirill.md) for his encounter and [game loop](game-loop.md#clocks-and-cutscenes) for shared cutscene pause semantics.

The independent [Vlad Levchik encounter](vlad.md) owns wrench strikes, three-key cones, arena combines, stimulant, linked Goth stage and sword finale.

## Encounter sequence

The separate [IT Mentor encounter](mentor.md) owns its walking, full-arena beam salvos, torpedoes and drain aura; it does not use Timur/Bruno phases.

| Stage | Boss behavior and transition |
| --- | --- |
| Opening / Timur | Timur pursues and attacks. The first hit taking him to half maximum HP or less starts Bruno's intro. A lethal opening hit leaves up to 1 HP, at most half maximum, so it cannot skip the encounter. |
| Bruno intro | 180 simulation ticks. Timur raises a pen/certificate and begins writing; Bruno appears just above Timur's current position, clamped to arena hitbox margins. |
| Bruno solo | Bruno is vulnerable; Timur stays still writing and shatters shots for zero damage. Bruno's first defeat clears arrows/shots and starts his outro. |
| Bruno outro | Four seconds, split evenly between Timur's two subtitle lines. Then Timur resumes at his remaining HP. |
| Turnstiles | Timur keeps the configured normal tongue cooldown and all-player volley. Gates replace arrows. Reaching zero HP starts absorption instead of clearing the wave. |
| Absorption | Four seconds. Shots/rain clear; remaining gates are drawn harmlessly into Timur. His HP rises linearly from zero to full, including with no gates. |
| Revival | Bruno returns at full HP just above Timur's current position (with the same arena clamp) during a three-second pause. Both bosses have fresh Frost before the finale. |
| Final | Both bosses are independently vulnerable and attack together. Timur uses the configured normal tongue cooldown and final rain intensity. Defeated bosses stop attacking/blocking shots; the wave clears when both reach zero. |

Timur encounter phases (`OPENING`, `TURNSTILES`, `ABSORPTION`, `REVIVAL`, `FINAL`) coexist with Bruno's phases (`DORMANT`, `INTRO`, `APPROACH`, `WARNING`, `FIRING`, `COOLDOWN`, `OUTRO`, `COMPLETE`, `REVIVING`). Do not treat Bruno's first `COMPLETE` as wave completion. Rain/gate lifecycle is specified in [hazards](hazards.md).

Both targets implement the [shared stun/interruption contract](combat-targets.md#stun-and-attack-interruption). Timur cancels any tongue phase and the kick pose, releases tongue/kick displacement, clears attack locks/hit history, and starts the normal tongue/kick cooldown for interrupted actions. Bruno cancels approach, laser warning or firing into his normal cooldown, clearing the lock and beam state. Neither resumes the cancelled attack after stun. Existing idle cooldowns are not restarted. Rain and gates keep their independent simulation.

## Timur's tongue

Timur attacks with his tongue and a close-range kick. Both attacks are disabled while he is inactive during Bruno's solo fight and during cutscenes. During tongue cooldown he pursues the nearest living connected fly to his mouth; during any ordinary tongue attack or all-player volley he stands still. Cooldown runs at round start and after each full retraction, using the same configured value in opening, turnstiles and final phases. Its default belongs to [Timur settings](../content/settings/bosses/timur.json).

`IDLE → WARNING → EXTENDING → CHASING → RETRACTING → IDLE`:

- Select the nearest eligible fly at attack start, overridden by an eligible [decoy](items.md#decoy-targeting). Keep that target through the attack.
- Warning lasts 0.6 seconds, tracking until the exact sampled strike point locks for the last 0.18 seconds. Phase transitions are quantized to fixed steps.
- Extend over the configured lunge duration, then chase for 0.65 seconds at configured absolute `tongueChaseSpeed`, independently of player speed, applying [Cryo's speed multiplier](classes.md#independent-boss-time). Do not restore the former multiplier setting.
- Retract harmlessly over 0.25 seconds. A lost/dead target cancels into retraction; never transfer the attack to another fly.
- Sweep the curved shaft and tip against moving players. Each fly can take damage once per attack, including extension. A surviving, unprotected fly is pulled to the mouth over 15 motion ticks after contact; lethal damage intercepted by Rewind does not pull the rescued fly. The pull overrides ordinary movement, respects arena bounds and can be escaped with a fresh successful dash. Tongue attack timing and once-per-attack damage stay unchanged.

Every five seconds of Timur's active action clock, a volley becomes due, launching one tongue for every living participant present at launch, up to room capacity. Spectators, dead and departed players are excluded; decoys do not replace these targets. Each branch uses the ordinary warning, lock, extension, chase, harmless retraction, damage and pull rules. Losing a target retracts only its branch without retargeting. The whole volley shares a hit history, so intersecting branches cannot damage a fly more than once per volley. Ordinary tongues and volleys are mutually exclusive from warning through full retraction. After either attack finishes, wait at least 0.5 action-clock seconds before starting the next warning; a volley finishes only when its last branch retracts. A due volley waits for that free slot and takes priority over an ordinary tongue; its next interval begins at actual launch. The ordinary tongue retains its configured cooldown and separate hit history, with cooldown counting down during a volley. [TongueAttack.java](../backend/src/main/java/game/TongueAttack.java) owns shared strike geometry/lifecycle; [TimurEncounter.java](../backend/src/main/java/game/TimurEncounter.java) owns the bounded reusable branches and scheduling.

The first volley waits the full interval after round start or a cutscene reset. Cutscenes clear branches and pause scheduling; full freeze/stun cancels the entire volley and releases its displacement. An interrupted volley becomes eligible again five motion-clock seconds after interruption, without restarting that deadline on stun refresh. Other action-clock scaling follows [independent boss time](classes.md#independent-boss-time).

## Timur's kick

While fighting, Timur sweep-checks living, unprotected flies within 90 units of his center, including on skipped team-slow steps; full freeze or [Volt stun](classes.md#volt--volt) disables contact. A kick pushes each eligible nearby fly directly away over 15 motion ticks, using `bossKickDistance` from [Settings.java](../backend/src/main/java/game/Settings.java), and deals the configured, [wave-scaled](waves.md#hp-and-damage-scaling) kick damage once per affected fly per kick through the shared [damage and protection](combat.md#damage-and-protection) path. Lethal hits and Rewind rescues do not receive displacement. A shared one-second boss-clock cooldown prevents repeated kicks. Flies currently being pulled or pushed are ineligible until that displacement ends; a pulled fly can then be kicked away. Exact center overlap uses Timur's facing as the outward direction. Zero distance disables the kick. Displacement stops at arena bounds, yields to a successful dash, and clears on death, Rewind, revival, encounter cutscenes and round/lobby resets. The closest fly affected by the kick selects the animation side at contact: a fly left of Timur uses the left leg, otherwise the right leg; equal distances use the lowest player ID. Lock that selection for the entire animation, even if a fly crosses sides. The server exposes the selected leg and an elapsed kick clock for the [fixed-angle leg animation](rendering.md#bosses); the [shared action-clock rules](classes.md#independent-boss-time) pause/scale that clock, and entering a cutscene clears it.

## Bruno's twin lasers

In both his solo life and the joint finale, Bruno's body is passable and he can move throughout the arena. During the two-second cooldown after each ordinary laser salvo, he pursues the nearest living connected fly at his existing movement speed, reselecting as distances change; an eligible decoy takes priority. Movement cannot overshoot the target and keeps his hitbox inside the arena. At cooldown expiry he selects the nearest eligible target from his current position and enters `WARNING`, without returning to center. `APPROACH` is the initial target-selection step after intro/revival and starts the first warning immediately. Bruno stands still throughout warning and firing, retaining that attack's selected target, and during his independent circular attack.

Warning tracks for 0.42 seconds and locks the exact sampled point for the final 0.18 seconds. At `FIRING`, both eyes aim directly at that point, allowing damage on the first firing tick. Never sweep from the previous/downward angles on that opening tick. Fire for three seconds, tracking the same target at the configured speed with [Cryo's speed multiplier](classes.md#independent-boss-time). If the target is lost, keep the last warning point or firing directions; do not retarget.

Sweep both beams to the arena bounds against every living fly, including brief crossings. First contact can damage immediately; either beam shares a 0.5-second per-fly damage interval. [Class time scaling](classes.md#independent-boss-time) preserves contact checks during team Slow Time; stun cancels the beams.

Every five seconds of Bruno's active action clock, a circular attack becomes due, using a 0.6-second warning around his body followed by 2.4 action-clock seconds of firing. Both eyes emit parallel beams, initially pointing right and rotating together clockwise at a base 300 degrees per action-clock second, without selecting, tracking or locking a player/decoy. Apply [Cryo's speed multiplier](classes.md#independent-boss-time); at full speed the attack completes two full rotations. Their angles remain continuous across whole turns and are capped at 720 degrees; the final sweep still checks collision before the beams turn off. Circular and ordinary salvos are mutually exclusive, including their warnings. After either firing animation finishes, wait at least 0.5 action-clock seconds before the next warning. A due circular attack waits for that free slot and takes priority over an ordinary salvo; its next interval begins at actual launch. The ordinary two-second cooldown still counts from the end of its salvo, including time spent in a circular attack. Both beam modes use the same per-fly damage interval and swept collision path. The first circular attack waits the full interval in each life. Defeat/reset clears it; stun cancels it, with a five-motion-second interrupted cooldown that is not restarted by refresh. The implementation and fixed timing constants belong to [Bruno.java](../backend/src/main/java/game/Bruno.java).

HP pools and attack damage use [wave scaling](waves.md#hp-and-damage-scaling), including the full-HP absorption and Bruno revival.

## Presentation contract

Preserve the Russian cutscene dialogue and Timur speaker attribution, including the revival line. Canonical text is in [Cutscene in main.tsx](../frontend/src/main.tsx). Timur animates his mouth for that line. Boss HUD visibility belongs to [UI](ui.md#match-and-results); art/animation belongs to [rendering](rendering.md#bosses).

Scene focus and camera transfer/return rules belong to [arena and camera](arena.md#cutscenes); encounter phases and pause durations above remain unchanged.
