# IT Mentor

Owns the independent `MENTOR` encounter, registered alongside Timur and Kirill in [Encounters](../backend/src/main/java/game/Encounters.java). It participates in shuffled waves and the lobby's single-boss selector. Implementation: [MentorEncounter](../backend/src/main/java/game/MentorEncounter.java) and [MentorTorpedoes](../backend/src/main/java/game/MentorTorpedoes.java). There are no cutscenes, extra lives or arrow rain. Defeating the primary body completes the encounter through the ordinary [wave/outcome lifecycle](waves.md).

Canonical defaults, bounds and editable movement/beam/torpedo/aura parameters live in [the Mentor settings module](../content/settings/bosses/mentor.json). HP and each attack have independent [player/wave scaling](waves.md#hp-and-damage-scaling). The body is a passable upright ellipse; all player attacks, Cryo, Volt, Symbiote and nukes use the registered primary combat target. Mentor pursues the nearest living participant, or an eligible decoy, stopping short of its center. Movement stays inside the arena. Horizontal movement selects the walking rig's facing; vertical movement retains the last facing.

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

[The Mentor arena background](../frontend/public/assets/arenas/mentor_background.webp) is an independent copy of Timur's artwork. The six `mentor-hurt-*.wav` files in [the SFX directory](../frontend/public/assets/sfx) are independent copies of Timur's six hurt variants, registered as `mentorHurt`. These files can be replaced without editing Timur's assets or changing code. [Rendering](rendering.md) and [audio](ui.md#sound-effects) own shared loading, status overlays and lifecycle rules. [Networking](networking.md#combat-frame-layout) owns the encounter section and target ID.
