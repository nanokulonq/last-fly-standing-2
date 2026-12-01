# Classes

Owns personal kits, selection, abilities and per-boss slowing. Implementation: [Classes.java](../backend/src/main/java/game/Classes.java); picker/HUD in [Classes.tsx](../frontend/src/Classes.tsx), visuals in [ClassVfx.ts](../frontend/src/ClassVfx.ts).

## Selection and casting

Members choose `ACE` (default), `QUEEN` or `CRYO` in `LOBBY` or `DEFEAT`; reject changes during play/victory. Choices persist across waves and matches. At most one connected member reserves CRYO, including waiting members. The simulation command queue resolves simultaneous selections. Changing class or leaving releases that reservation.

Q/E cast immediately toward the last arena cursor point, from keyboard or HUD. Reject dead/waiting actors, stale epochs, cutscenes and unavailable cooldowns. A failed conditional E consumes no cooldown. Zones, cooldowns, buffs, growth and Frost melting use motion time. Reset transient kit/Frost state, including companion growth and cooldowns, at wave starts and the lifecycle boundaries in [game loop](game-loop.md).

## Room balance

The host edits class balance in Match settings → Classes before a match or after defeat. [ClassSettings.java](../backend/src/main/java/game/ClassSettings.java) owns defaults and finite bounds; [ClassBalanceSettings.tsx](../frontend/src/ClassBalanceSettings.tsx) mirrors them in the form. Each class has a weapon damage multiplier applied after shared projectile damage, plus independent Q/E cooldowns. Ace exposes its Inertia cap, damage per stack and Overload fire-rate multiplier. Broodmother exposes companion cap, undamaged growth interval, companion damage, On Target! damage multiplier and shield charges per companion. Cryofly exposes its Frost cap and Deep Freeze damage percentage per stack. Utility abilities still deal no direct damage. Counts are integers and resource caps remain bounded. Cooldowns use seconds rounded to motion ticks. Wave starts, class selection and revival start a fresh configured growth interval at the current motion tick.

## ACE — Ace Fly

Inertia gains a stack on actual vulnerable-boss projectile damage or a successful dash, refreshing its expiry. Each stack adds 8% fire rate and the configured projectile damage percentage, up to the configured cap. Stacks expire after 90 motion ticks without a refresh.

- **Q / Afterburner:** four seconds of ×1.6 movement, half dash cost and ×1.5 stamina regeneration; configured Q cooldown.
- **E / Overload:** four seconds of the configured fire-rate multiplier and pinned stacks at the configured cap; hits extend duration by 12 ticks up to eight seconds from casting; configured E cooldown. Pinned stacks retain their expiry window after Overload.

The final emission rate still obeys [combat](combat.md)'s limit.

## QUEEN — Broodmother

Begin with one companion. Gain one per configured undamaged growth interval, up to the configured companion cap; actual damage removes one and restarts growth. Companions orbit at radius 65, copying owner cadence/projectile speed at the configured companion damage multiplier.

- **Q / On Target!:** six seconds in a line perpendicular to aim, with the configured companion damage multiplier on top of normal companion damage; configured Q cooldown.
- **E / Defensive Swarm:** requires at least one companion. Grant the configured number of charges per current companion, lasting up to 15 seconds; configured E cooldown. Companions stop firing while charges remain. Sweep-intercept whole flypaper arrows within radius 85 before player damage, spending one charge per arrow. Tongue, lasers and synthetic enemy shots pass through.

Growth/damage after casting does not change already granted shield charges. Companion layout/rig and bounded visuals follow [rendering](rendering.md).

## CRYO — Cryofly

Actual icy projectile damage adds up to the configured number of Frost stacks independently per boss. Each stack slows that boss's movement/attack clocks by 3%. Without another hit, melt one stack every 60 motion ticks. Projectile style is sampled at birth, so an icy shot keeps its behavior after its owner leaves.

- **Q / Icy Mist:** a cursor-centered radius-155 zone for six seconds; bosses touching the zone are slowed 50%; configured Q cooldown. Clamp the zone center to the arena.
- **E / Deep Freeze:** choose the vulnerable boss with Frost closest to the cursor. Consume its stacks, deal the configured percentage of the target's current-wave maximum HP per stack and apply 10% slow per consumed stack for five seconds; ten or more stacks fully freeze, with freeze power clamped to 100%. Use the configured E cooldown. With no eligible target, reject without cooldown.

## Independent boss time

Frost, mist, Deep Freeze and team Slow Time multiply for each boss independently. A remainder accumulator advances whole boss steps to preserve fixed-step attacks while slowing their clocks. Tongue, kick, beam and active book attacks keep moving-player collision checks on partially slowed skipped steps. Full freeze pauses those attacks. Arena hazard flight follows [items](items.md). [Kirill's phase cycle and body contact](kirill.md) run independently of boss-local time.

The finale's Frost reset belongs to [encounters](encounters.md#encounter-sequence). Cosmetic ice charge/flight and cached effects follow [rendering](rendering.md#energy-and-ice); they never determine damage or speed.
