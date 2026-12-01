# Rendering and asset contracts

Owns visual rigs, animation composition, texture caching, pooling and teardown. [Arena.tsx](../frontend/src/Arena.tsx) integrates all views. Layout/health semantics belong to [UI](ui.md); authoritative hitboxes and flight belong to [combat](combat.md) and [hazards](hazards.md).

## Flies

[Fly.ts](../frontend/src/Fly.ts) uses a Container with exactly three Sprites: supplied body and two mirrored wings over the thorax. Load/cache the original [body](../frontend/public/assets/fly/fly_body.svg)/[wing](../frontend/public/assets/fly/fly_wing.svg) and class pairs once across players/remounts: [ACE](../frontend/public/assets/fly/acefly_body.svg)/[wing](../frontend/public/assets/fly/acefly_wing.svg), [QUEEN](../frontend/public/assets/fly/queenfly_body.svg)/[wing](../frontend/public/assets/fly/queenfly_wing.svg), [CRYO](../frontend/public/assets/fly/cryofly_body.svg)/[wing](../frontend/public/assets/fly/cryofly_wing.svg). Actor snapshot kit kind selects the class pair; texture swaps reuse all three sprites. Companions and pickup decoys retain the original artwork. Keep explicit SVG width/height equal to viewBox dimensions to avoid cross-browser raster-size differences; SVG gradients and ice glow are baked during texture loading.

Preserve reference geometry: body texture 240 × 240, wing 120 × 150; wing hinge (108,12), body-space attachments (±13,−5), body scale .34 and logical wing size 40.8 × 51. [flyMotion.mjs](../frontend/src/flyMotion.mjs) owns six-cycle-per-second flap and sinusoidal bob reference math, including stopped/dead behavior. Animate transforms only; do not redraw geometry per frame.

Local facing follows mouse immediately; remote facing uses authoritative aim. Movement on WASD/arrow keys remains independent of facing. Bob, shooting recoil and hit stagger move the visual child, never actor/collision centers or labels. Energy/ice muzzle effects follow that visual offset while retaining shot aim. Preserve mirrored wing rotation/hinges when composing recoil.

### Player hit stagger

[hitStagger.mjs](../frontend/src/hitStagger.mjs) owns the shared procedural pose and its defaults. Every fly skin uses the same rig: a brief red tint over the current protection/buff tint, world-direction visual recoil away from the damage source, roughly 10–15° damped wobble, light squash/stretch and a smoothly accelerated flap phase. The pose settles over 400 ms, composing with flight, immediate aim and shooting. Repeated hits replace the current impulse rather than summing transforms; reset restores scale, tint and flap phase. Squash deforms the three internal sprites, preserving caller-owned rig scale for companions; decoys keep their supplied golden base tint. Elapsed presentation time expires the pose even after a stalled frame; cutscenes pause it and combat-clearing transitions reset it.

[PlayerHitVfx.ts](../frontend/src/PlayerHitVfx.ts) renders a warm cartoon impact star/core, eight radial shards and a floating actual-damage number, including fractional and lethal damage. Reuse the shared energy atlas's prebaked hit/glyph tiles and particle texture, with a bounded lazy pool; drop decoration when saturated. No sprite sheets, filters or per-frame geometry generation. Screen flashes are omitted. Confirmed [player-hit events](networking.md#combat-frame-layout) trigger the effect once for present room members; snapshots do not replay history. The final hit may finish its short presentation after defeat, with round/lobby/room teardown clearing it.

## Energy and ice

[CombatVfx.ts](../frontend/src/CombatVfx.ts), [EnergyTextures.ts](../frontend/src/EnergyTextures.ts) and [energyMotion.mjs](../frontend/src/energyMotion.mjs) retain the supplied cyan/blue energy paths, pale cores and normal alpha blending. `energyDefaults` is the canonical source for charge/ramp/recoil/impact timing, shard count, scale, number toggle and pool limits. Preserve the reference choreography; charge is cosmetic and overlaps authoritative flight rather than imposing the reference demo's flight duration.

Generate the raster atlas once across arena remounts. Prebake rings and damage glyphs; animate pooled sprites rather than generating geometry. Show confirmed actual damage, including lethal hits. Coalesce overlapping muzzle charges per player, dropping decoration at saturation. Hit shake/torso flash compose with Timur's active pose without moving tongue origin or hitbox. Pool options may customize presentation without changing server settings.

Ice uses its own shared cached atlas and bounded effects in [ClassVfx.ts](../frontend/src/ClassVfx.ts), preserving supplied ice-shot/snowflake paths and authoritative flight. Companion views reuse fly rigs for orbit, aim-line and shield formations. Generated HUD ability icons live in [skills assets](../frontend/public/assets/skills/); prompts/provenance are in [SKILL_ART.md](../docs/SKILL_ART.md).

## Bosses

Load both shipped encounter views when initializing the arena so later [waves](waves.md) can switch bosses without remounting WebGL. The authoritative encounter selects the visible view; reset inactive views and wave-local effects on epoch changes, retaining cached textures.

[Timur.ts](../frontend/src/Timur.ts) caches SVG Idle/Attack poses and draws the curved pink tongue with dark outline and golden sparks. Original references remain in [timur](../timur). Timur and Kirill share the [waddle](../frontend/src/BossGait.ts) with a foot pivot, ±5° sway, a ten-unit hop at reference scale and a 400 ms cycle at 100 movement units/s. Frequency follows displayed movement speed and the pose eases to rest when stopped. Timur's warning transitions into attack without moving the mouth during dangerous phases. Writing props and revival mouth animation compose with the encounter.

The kick uses cached upper-body/left-leg/right-leg texture views of those same costumes, split under the jacket and between the legs. Rotate the leg selected by the [server at contact](encounters.md#timurs-kick) at its hip through a fixed backswing, 62° strike and smooth return over the 0.52-second curve in [timurKick.mjs](../frontend/src/timurKick.mjs), mirroring the leg rotation and torso lean for a left kick. Keep that selected leg until the animation ends, without tracking a fly's changing position. A slight upper-body lean is allowed only with an idle tongue and a closed non-speaking mouth, keeping attack origins aligned. Use the authoritative Timur-local kick clock, including for late spectators and boss slowing; cutscenes/death/lifecycle resets clear the pose. Share the original sources and crop views across arena remounts.

[timurCostume.mjs](../frontend/src/timurCostume.mjs) selects clean plus four dirt levels at inclusive 80/60/40/20% configured maximum HP, using authoritative HP. Cache both matching closed/open 400 × 720 poses per level; swap the existing sprite texture, including during swallowing. Each round starts clean; late spectators render the boss after the first combat snapshot.

[Bruno.ts](../frontend/src/Bruno.ts) caches the supplied blue-gem SVG, renders the red warning/solid LOCKED marker and twin beams to the arena bounds. Keep warnings and beam geometry aligned to the authoritative [encounter](encounters.md).

[Kirill.ts](../frontend/src/Kirill.ts) caches [Kirill's SVGs](../frontend/public/assets/kirill) during arena initialization for reuse across waves. The supplied idle and embarrassed poses share a mirrored book arm. The visual rig waddles during pursuit in preparation and in the final phase, and holds its footing during book swings, the interview and the transformation. The rig animates windup, strike and recovery from the authoritative swing step and room timings. Use configured radii for the stationary book markers, body outline and coconut rings. Props, typing text, Terminator overlay and the Hawaiian shirt follow [Kirill's phases](kirill.md). The stun marker follows authoritative actor status.

## Health

Reuse the Pixi heart atlas across remounts. Only change clipped sprite UVs/text when HP or maximum HP changes. Destroy owned crop textures without destroying their shared source. Keep fractional/numeric behavior shared with the React HUD under [UI](ui.md#health-display).

## Hazards

[ArrowRain.ts](../frontend/src/ArrowRain.ts) shares a north-facing [flypaper texture](../frontend/public/assets/flypaper.svg). Render at 80 × 120 logical units including margins, about 52 visible width. Pool one straight sprite and an 18-vertex bending mesh per view; update existing buffers from nine centerline nodes with fixed UVs/indices, without per-frame allocation/tessellation. Switch representations continuously; release owned mesh buffers on teardown while retaining texture cache.

[Turnstiles.ts](../frontend/src/Turnstiles.ts) uses the cached [overhead texture](../frontend/public/assets/turnstile-arena.svg) at 144 × 130 logical units, aligning its three bars with collision geometry. Extrapolate free gates; interpolate previous pull samples during absorption. Both hazard renderers respect their server caps.

Kirill's flight views reuse rotating question labels and sprites, with question text and palette tint drawn from the shared flight seed. Reuse intact/cracked coconut textures and align warning rings to burst radii. Layer coconut result labels over the arena. Pool view objects and release them on arena teardown while retaining the shared SVG textures.

[PickupVfx.ts](../frontend/src/PickupVfx.ts) shares supplied pickup SVGs and bounds drop/decoy/nuke/trail views. Decoys remain at their world anchor rather than following the collector. Replace/reuse saturated views and clear empty state without losing cached textures. Icon-only presentation belongs to [UI](ui.md#items-and-feedback).

Class presentation in [ClassVfx.ts](../frontend/src/ClassVfx.ts) preallocates twelve reusable companion rigs and thirty Inertia dots per actor to cover [class balance bounds](classes.md#room-balance). Hide unused views and keep all configured companions visible in orbit, line and shield layouts.

## Ownership and cleanup

Preserve dark brown arena `#160e0a`, subtle warm grid/boundary marks and readable cartoon graphics. [Art.tsx](../frontend/src/Art.tsx) supplies menu SVG/CSS artwork; optional fonts fall back to system fonts. [generate-assets.ps1](../scripts/generate-assets.ps1) regenerates procedural PNGs; legacy player art remains available and missing projectile textures have runtime fallbacks.

Pool sprites and bounded effects; drop cosmetic decoration on saturation without affecting simulation. Clear round/room/epoch event state as specified in [networking](networking.md). Arena teardown releases owned meshes/buffers, sprites, subscriptions, listeners, timers and WebGL contexts. Shared PNG/SVG textures and atlases survive later arenas. Skip departed actors/impact owners when membership and snapshots arrive at different times. [Verification](verification.md) lists production-renderer remount/saturation harnesses.
