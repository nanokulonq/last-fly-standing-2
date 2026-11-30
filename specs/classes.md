# Classes

Owns personal kits, selection, abilities and per-boss slowing. Implementation: [Classes.java](../backend/src/main/java/game/Classes.java); picker/HUD in [Classes.tsx](../frontend/src/Classes.tsx), visuals in [ClassVfx.ts](../frontend/src/ClassVfx.ts).

## Selection and casting

Members choose `ACE` (default), `QUEEN` or `CRYO` in `LOBBY` or `DEFEAT`; reject changes during play/victory. Choices persist across waves and matches. At most one connected member reserves CRYO, including waiting members. The simulation command queue resolves simultaneous selections. Changing class or leaving releases that reservation.

Q/E cast immediately toward the last arena cursor point, from keyboard or HUD. Reject dead/waiting actors, stale epochs, cutscenes and unavailable cooldowns. A failed conditional E consumes no cooldown. Zones, cooldowns, buffs, growth and Frost melting use motion time. Reset transient kit/Frost state, including companion growth and cooldowns, at wave starts and the lifecycle boundaries in [game loop](game-loop.md).

## ACE — Ace Fly

Inertia gains a stack on actual vulnerable-boss projectile damage or a successful dash, refreshing its expiry. Each stack adds 8% fire rate and 4% projectile damage, to ten stacks. Stacks expire after 90 motion ticks without a refresh.

- **Q / Afterburner:** four seconds of ×1.6 movement, half dash cost and ×1.5 stamina regeneration; 12-second cooldown.
- **E / Overload:** four seconds of ×3 fire rate and ten pinned stacks; hits extend duration by 12 ticks up to eight seconds from casting; 20-second cooldown. Pinned stacks retain their expiry window after Overload.

The final emission rate still obeys [combat](combat.md)'s limit.

## QUEEN — Broodmother

Begin with one companion. Gain one every 180 undamaged motion ticks, up to three; actual damage removes one and restarts growth. Companions orbit at radius 65, copying owner cadence/projectile speed at half damage.

- **Q / On Target!:** six seconds in a line perpendicular to aim, with doubled companion damage; 12-second cooldown.
- **E / Defensive Swarm:** requires at least one companion. Grant three charges per current companion, at most nine, lasting up to 15 seconds; 40-second cooldown. Companions stop firing while charges remain. Sweep-intercept whole flypaper arrows within radius 85 before player damage, spending one charge per arrow. Tongue, lasers and synthetic enemy shots pass through.

Growth/damage after casting does not change already granted shield charges. Companion layout/rig and bounded visuals follow [rendering](rendering.md).

## CRYO — Cryofly

Actual icy projectile damage adds up to ten Frost stacks independently per boss. Each stack slows that boss's movement/attack clocks by 3%. Without another hit, melt one stack every 60 motion ticks. Projectile style is sampled at birth, so an icy shot keeps its behavior after its owner leaves.

- **Q / Icy Mist:** a cursor-centered radius-155 zone for six seconds; bosses touching the zone are slowed 50%; 12-second cooldown. Clamp the zone center to the arena.
- **E / Deep Freeze:** choose the vulnerable boss with Frost closest to the cursor. Consume its stacks, deal 1% of the target's current-wave maximum HP per stack and apply 10% slow per consumed stack for five seconds; ten stacks fully freeze. Cooldown is 25 seconds. With no eligible target, reject without cooldown.

## Independent boss time

Frost, mist, Deep Freeze and team Slow Time multiply for each boss independently. A remainder accumulator advances whole boss steps to preserve fixed-step attacks while slowing their clocks. Tongue, kick, beam and active book attacks keep moving-player collision checks on partially slowed skipped steps. Full freeze pauses those attacks. Arena hazard flight follows [items](items.md). [Kirill's phase cycle and body contact](kirill.md) run independently of boss-local time.

The finale's Frost reset belongs to [encounters](encounters.md#encounter-sequence). Cosmetic ice charge/flight and cached effects follow [rendering](rendering.md#energy-and-ice); they never determine damage or speed.
