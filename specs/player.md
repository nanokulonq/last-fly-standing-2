# Player

Owns movement, input, dash, stamina, health and death. Implementation: [Engine.java](../backend/src/main/java/game/Engine.java), input/prediction in [Arena.tsx](../frontend/src/Arena.tsx) and [protocol.mjs](../frontend/src/protocol.mjs). Configurable values and validation belong to [Settings.java](../backend/src/main/java/game/Settings.java); do not maintain a second balance table here.

## Movement and input

World dimensions, camera following and screen-to-world aiming belong to [arena and camera](arena.md). The server normalizes diagonal input and clamps player centers inside its collision-radius margins. WASD/arrow keys move independently of mouse aim. Aim changes facing immediately on the local client; remote facing follows authoritative aim. Holding fire emits according to [combat](combat.md).

Timur's [tongue pull and kick](encounters.md#timurs-kick) temporarily override ordinary movement with authoritative displacement; a successful dash breaks it.

Only living current-round actors may act. Reject stale epochs/sequences and non-finite input. Focus loss sends neutral input immediately; the server also clears movement/fire/pending dash after 500 ms without updates. Late joiners have membership but no active combat participation; see [multiplayer](multiplayer.md).

[Kirill's stun and coconut pull](kirill.md) temporarily override movement. Use authoritative actor positions while either effect locks local movement prediction. Keep local movement prediction outside [Kirill's solid body](kirill.md#body-contact).

## Dash and stamina

- A fresh dash-key press (Shift by default, [rebindable](ui.md#key-bindings)) locks the normalized movement direction. When stationary, use the direction toward the cursor; if that vector is also zero, use current facing.
- Dash movement lasts 30 motion ticks; immunity to every damage source lasts 60 motion ticks from dash start. Hitting an arena boundary does not cancel protection.
- Use personal upgraded absolute dash speed, stamina capacity/cost and continuous regeneration. Regeneration clamps at capacity and composes with [class](classes.md) and [item](items.md) multipliers.
- Reject a press during an active dash or without enough stamina. Do not queue it for later. Holding the dash key cannot repeat; a cost above capacity disables dashing, while a zero cost is allowed.
- Cutscenes pause dash, immunity and regeneration. Rounds reset dash state and refill stamina. Rewind/revival can also change protection and dash state under [items](items.md).

[Volt Blink](classes.md#volt--volt) is an instantaneous teleport. A Blink serial change snaps the displayed player directly to the destination for local and remote views, regardless of distance; it never becomes a predicted dash or a position lerp. Holding movement resumes ordinary motion from the arrival point.

Client dash/movement prediction is cosmetic. Stamina, protection and collisions remain authoritative. Keep input rising-edge handling and stale-input handling consistent so a rejected or held press does not become a delayed dash.

## Health and death

All HP settings, health mutations and actual damage round to one decimal. Healing cannot exceed personal maximum HP, including [attempt upgrades](upgrades.md). The received-healing modifier composes with the source ability before HP rounding; revival, Rewind and wave recovery keep their explicit restoration rules. Shared [combat protection](combat.md#damage-and-protection) precedes damage; Rewind intercepts an otherwise lethal hit before health is reduced.

At zero HP, a player cannot move, shoot, cast or collect. The player remains a room member and watches the arena. Connected dead combatants can be revived; waiting spectators cannot. The match ends when nobody eligible is alive, so revival cannot rescue it after defeat. Changing class after defeat applies to the next match. Health/stamina reset on match start and between [waves](waves.md#transition-and-recovery), reviving dead match participants.

Health presentation, accessible labels and the maximum-HP-based numeric threshold belong to [UI](ui.md#health-display); sprite geometry must not change the collision center, as specified in [rendering](rendering.md#flies).
