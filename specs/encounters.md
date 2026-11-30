# Encounters

Owns the Timur and Bruno encounter, the default choice for a new room. Implementation: [Engine.java](../backend/src/main/java/game/Engine.java) and [Bruno.java](../backend/src/main/java/game/Bruno.java). Host-configurable HP, movement, tongue and tracking values/bounds belong to [Settings.java](../backend/src/main/java/game/Settings.java). See [Kirill Zhukov](kirill.md) for the other encounter and [game loop](game-loop.md#clocks-and-cutscenes) for shared cutscene pause semantics.

## Encounter sequence

| Stage | Boss behavior and transition |
| --- | --- |
| Opening / Timur | Timur pursues and attacks. The first hit taking him to half maximum HP or less starts Bruno's intro. A lethal opening hit leaves up to 1 HP, at most half maximum, so it cannot skip the encounter. |
| Bruno intro | 180 simulation ticks. Timur raises a pen/certificate and begins writing; Bruno enters from the side nearest Timur. |
| Bruno solo | Bruno is vulnerable; Timur stays still writing and shatters shots for zero damage. Bruno's first defeat clears arrows/shots and starts his outro. |
| Bruno outro | Four seconds, split evenly between Timur's two subtitle lines. Then Timur resumes at his remaining HP. |
| Turnstiles | Timur uses a fixed 0.5-second tongue cooldown. Gates replace arrows. Reaching zero HP starts absorption instead of victory. |
| Absorption | Four seconds. Shots/rain clear; remaining gates are drawn harmlessly into Timur. His HP rises linearly from zero to full, including with no gates. |
| Revival | Bruno returns at full HP at top center during a three-second pause. Both bosses have fresh Frost before the finale. |
| Final | Both bosses are independently vulnerable and attack together. Timur uses the configured normal tongue cooldown and final rain intensity. Defeated bosses stop attacking/blocking shots; victory requires both at zero. |

Engine encounter phases (`OPENING`, `TURNSTILES`, `ABSORPTION`, `REVIVAL`, `FINAL`) coexist with Bruno's phases (`DORMANT`, `INTRO`, `APPROACH`, `WARNING`, `FIRING`, `COOLDOWN`, `OUTRO`, `COMPLETE`, `REVIVING`). Do not treat Bruno's first `COMPLETE` as round victory. Rain/gate lifecycle is specified in [hazards](hazards.md).

## Timur's tongue

Timur only attacks with his tongue. During cooldown he pursues the nearest living connected fly to his mouth; during the entire attack he stands still. Cooldown runs at round start and after each full retraction.

`IDLE → WARNING → EXTENDING → CHASING → RETRACTING → IDLE`:

- Select the nearest eligible fly at attack start, overridden by an eligible [decoy](items.md#decoy-targeting). Keep that target through the attack.
- Warning lasts 0.6 seconds, tracking until the exact sampled strike point locks for the last 0.18 seconds. Phase transitions are quantized to fixed steps.
- Extend over the configured lunge duration, then chase for 0.65 seconds at configured absolute `tongueChaseSpeed`, independently of player speed. Do not restore the former multiplier setting.
- Retract harmlessly over 0.25 seconds. A lost/dead target cancels into retraction; never transfer the attack to another fly.
- Sweep the curved shaft and tip against moving players. Each fly can take damage once per attack, including extension; the boss body has no contact damage.

## Bruno's twin lasers

Bruno moves only on the top lane; his body is passable. `APPROACH` moves to center, selects the nearest living fly (or preferred decoy), then enters `WARNING`. During cooldown he patrols the lane and reverses immediately at each end. After five seconds he approaches center again.

Warning tracks for 0.42 seconds and locks the exact sampled point for the final 0.18 seconds. At `FIRING`, both eyes aim directly at that point, allowing damage on the first firing tick. Never sweep from the previous/downward angles on that opening tick. Fire for three seconds, tracking the same target at the configured speed. If the target is lost, keep the last warning point or firing directions; do not retarget.

Sweep both beams to the arena bounds against every living fly, including brief crossings. First contact can damage immediately; either beam shares a 0.5-second per-fly damage interval. [Class time scaling](classes.md#independent-boss-time) preserves contact checks during partial slow and pauses them during full freeze.

## Presentation contract

Preserve the Russian cutscene dialogue and Timur speaker attribution, including the revival line. Canonical text is in [Cutscene in main.tsx](../frontend/src/main.tsx). Timur animates his mouth for that line. Boss HUD visibility belongs to [UI](ui.md#match-and-results); art/animation belongs to [rendering](rendering.md#bosses).
