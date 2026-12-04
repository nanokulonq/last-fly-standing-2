# IT Mentor

Owns the independent `MENTOR` encounter, registered alongside Timur and Kirill in [Encounters](../backend/src/main/java/game/Encounters.java). It participates in shuffled waves and the lobby's single-boss selector. Implementation: [MentorEncounter](../backend/src/main/java/game/MentorEncounter.java) and [MentorTorpedoes](../backend/src/main/java/game/MentorTorpedoes.java). The fight has three combat phases with two paused transitions. Only defeating both bodies in the final phase completes the encounter through the ordinary [wave/outcome lifecycle](waves.md).

Canonical defaults, bounds and editable movement, attack and HP parameters live in [the Mentor settings module](../content/settings/bosses/mentor.json). HP and each attack have independent [player/wave scaling](waves.md#hp-and-damage-scaling). Mentor and Assistant Alexander have passable upright elliptical hitboxes and independent registered [combat targets](combat-targets.md), HP, Frost, freeze, stun and life generations. Player shots select the earliest swept body contact; dead bodies do not block shots. Cryo, Volt, Symbiote and nukes work on either eligible body. Mentor pursues the nearest living participant, or an eligible decoy, stopping short of its center. Movement stays inside the arena. Horizontal movement selects the walking rig's facing; vertical movement retains the last facing.

## Phases and cutscenes

| Stage | Transition and behavior |
| --- | --- |
| Opening | Mentor uses arena beams, torpedoes and the money-drain aura. His first lethal hit starts arrival, retaining zero HP and clearing attacks. |
| Arrival | 9.5 seconds. Pan to Alexander in a random arena corner for 1.5 seconds, then follow his three-second flight to a clamped position near Mentor. A red link and hearts transfer life for two seconds, filling Mentor's HP to the wave maximum. Mentor then says: «Спасибо, ассистент. Я никогда не заменю тебя на ИИ.» Return to the player before combat resumes. |
| Duo | Both bosses attack independently. Defeated bodies stop acting; the surviving opponent retains its current HP. Both must reach zero before the next transition, in either kill order. |
| Ghosts | Nine seconds. Five named spirits appear sequentially for 1.5 seconds each and enter their recipients: «топ», «литерал литералов», «Джалал Аюбов», «77_Г» enter Mentor; «Тимур» enters Alexander. Mentor reaches full HP after the fourth possession and Alexander after the fifth. The final 1.5 seconds return the camera before combat. |
| Final | Both return at their existing wave maxima, retaining all prior attacks and adding independent twin-eye lasers. Only both final deaths clear the fight. |

Transition phases invalidate old target generations. Entry clears projectiles, beams, planes, torpedoes and money history and uses [shared cutscene pause semantics](game-loop.md#clocks-and-cutscenes). Simulation/scene time continues; motion, input and gameplay timers pause. Combat resumes with fresh effects, HP-threshold reactions and full attack cooldowns. Reset returns to the opening with Alexander absent. No additional wave-growth factor is applied on revival.

## Assistant Alexander

Alexander appears during arrival and fights from phase two, with his own configurable HP pool and movement/attack parameters in the canonical settings module. He pursues the nearest living connected participant, with decoys taking priority, stops short of the target and stays within hitbox margins. Every single-shot interval he throws one aimed wood plane at that target; an independent all-player interval throws one simultaneously at every living connected participant. Coincident deadlines fire both attacks. Spectators and dead participants receive no targeted throws.

Wood planes fly straight along the sampled direction without homing or retargeting. They share torpedo sweep, interception, protection and independent team-slow behavior, with separate configurable speed, lifetime and scaled damage. Their own reusable flight pool has a cap of 128 and shares the room projectile budget. Volt discharge/decoys remove intersecting circles. Stun stops Alexander's movement and throw clocks, while previously launched planes keep flying. Mentor's death immediately removes every active torpedo and stops new launches, including while Alexander remains alive in the duo or final phase. Alexander and his existing planes keep fighting. Planes remain until ordinary removal or transition cleanup.

## Final eye lasers

[MentorEyes](../backend/src/main/java/game/MentorEyes.java) provides each living final-phase target with a separate Bruno-style twin-eye attack. After the configured cooldown, select the nearest eligible fly or decoy. Warn for 0.6 seconds, tracking until the sampled 0.42-second lock point; aim both rays directly at that point on the first firing tick, then track the same target for three seconds. Lost targets do not retarget. Sweep rays to arena bounds with a shared half-second per-fly hit interval per boss. The two bosses have independent hit intervals, clocks and locks; laser damage uses the encounter's own scaled attack stat.

During warning/firing the owner holds position and a neutral rig pose to align the authoritative eye origins. Its other attacks continue: Mentor's aura, torpedoes and arena beams, and Alexander's throws. Eye clocks follow [independent boss time](classes.md#independent-boss-time), preserving stationary contact on skipped team-slow steps. Full freeze/stun cancels warning/firing under the [interruption contract](combat-targets.md#stun-and-attack-interruption), with the ordinary cooldown measured from interruption in motion time. Dead owners hide and stop their eye rays immediately.

## Arena beams

A salvo projects exactly seven parallel full-arena beams. Randomly select horizontal or vertical at the start of each projection and retain that orientation through firing. Only the selected orientation is present. The beams divide their cross-axis into eight equal gaps, at one eighth through seven eighths of the corresponding arena dimension. They are world anchored and share the arena camera/mask, so different players see the same danger.

Begin with a harmless projection, then activate damage for the configured duration, then run the cooldown only after firing ends. The next projection starts after that cooldown. All beams are light blue and wider than Bruno's beams. Projection and firing use the same configured hitbox thickness; decorative glow is harmless. Swept player segments catch brief crossings. First contact damages immediately; all seven beams share a per-player hit interval, reset on each salvo's activation. Protection uses [the shared damage rules](combat.md#damage-and-protection).

Beams are independent arena hazards: boss-specific Frost/stun does not cancel them. Team Slow Time scales their projection, active duration, cooldown and damage interval. Encounter cleanup hides them immediately. Area discharge/decoys do not remove full-arena beams.

## Torpedoes

Torpedoes are visibly comparable to a fly, with a circular hit radius equal to the player radius. Their blue exhaust scales with the enlarged body. At each boss-local volley interval, launch one torpedo toward each living connected participant. Each retains that target and turns at a bounded angular speed toward it; loss/death of the target changes the flight to straight travel without retargeting. Another unprotected player can intercept it. Sweep relative torpedo/player motion and resolve the earliest eligible collision, breaking ties by player ID. One torpedo damages one player and disappears, including on a Rewind rescue. Immunity does not consume it. Arena exit or lifetime expiry removes it without a false hit.

Crossing each of 80%, 60%, 40% and 20% of maximum HP queues one eight-direction radial salvo. A large hit preserves every crossed threshold exactly once. Radial flights start on the cardinal/diagonal axes and fly straight; they have the same speed, lifetime and damage as aimed torpedoes. Surviving threshold reactions wait until the boss can act, including through stun; lethal damage cancels pending salvos. They never carry into the next encounter.

Movement and volley clocks follow [independent boss time](classes.md#independent-boss-time). Launches are instantaneous, with no active windup to resume or interrupt. Stun gates new launches and aura damage and pauses their boss-local clocks without restarting idle cooldowns; it never pauses or removes already launched flights. Torpedoes use independent team-scaled flight time. Volt discharge and expiring decoys remove intersecting torpedo circles through the registered arena source.

Flights have a fixed cap and use a reusable pool, swap-and-pop removal and the shared room projectile budget. Homing corrections are sampled every six motion ticks; straight flights send only births, final tracking-loss corrections and team-slow velocity changes. Join snapshots include all active flights without consuming broadcasts. Objects are safe to recycle immediately because encoding selects active flights rather than retaining birth references. Pending removal storage is bounded; saturated unencoded removals stop new launches until broadcast. Restart resets IDs; ending a wave clears active flights.

## Money drain

The visible circular aura follows the body. Sweep player movement relative to boss movement, including partially slowed skipped boss steps, so flying through it still counts. First eligible entry damages immediately, followed by one damage application per configured boss-local interval while touching the aura. Brief exit/re-entry does not bypass that player's interval. Radius zero disables the aura. Full freeze/stun gates aura contact; normal protection, death and Rewind rules apply.

Each successful HP loss confirms one money-transfer event. The default packet removes half a heart under [the two-HP heart rule](ui.md#health-display). Money is visual: no wallet, currency balance, boss healing or separate economy is introduced. Animate three banknotes from the sampled player position along curved paths into the moving boss. Events are bounded and consumed once by broadcast; snapshots omit history. Saturating decoration never changes damage.

## Presentation and replacement assets

[Mentor.ts](../frontend/src/Mentor.ts) assembles cached transparent SVG parts derived from the supplied character and walking reference. Preserve its arm/leg/knee/head pivots, opposing limb phases, body bob and reference cycle timing; mirror the complete rig for leftward walking. Animation changes transforms, without redrawing or rasterizing per frame. Torpedoes have an animated blue exhaust. Beam layers use fixed sprites, and the aura uses geometry constructed once. Flight and money views use bounded reusable pools retained across waves; reset hides decoration and teardown releases owned objects while retaining cached textures.

[MentorFinale.ts](../frontend/src/MentorFinale.ts) uses the supplied [character and table SVGs](../frontend/public/assets/alexander/) with the reference two-second craft roll/bob and counterbalancing pilot pivots. Cached wood-plane art spins in flight. Fixed link/hearts, five reusable labeled ghosts and sprite-based eye rays use scene/motion clocks, hide on reset and retain shared textures across remounts. The HUD shows both HP pools from arrival onward and the current combat phase.

[The Mentor arena background](../frontend/public/assets/arenas/mentor_background.webp) uses the supplied Mentor-specific artwork. The six `mentor-hurt-*.wav` files in [the SFX directory](../frontend/public/assets/sfx) are independent copies of Timur's six hurt variants, registered as `mentorHurt`. These files can be replaced without editing Timur's assets or changing code. [Rendering](rendering.md) and [audio](ui.md#sound-effects) own shared loading, status overlays and lifecycle rules. [Networking](networking.md#combat-frame-layout) owns the encounter section and target ID.
