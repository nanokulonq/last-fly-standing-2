# Game loop

These are Classic rules. [Tower Defense](tower-defense.md#waves-and-building) has its own wave clock, rewards and outcomes.

Owns match states, wave boundaries and shared pause/reset semantics. Implementation: [Engine.java](../backend/src/main/java/game/Engine.java), with transport/state broadcasts in [GameServer.java](../backend/src/main/java/game/GameServer.java).

## States and outcomes

- A room begins in `LOBBY`. The host chooses endless waves (default) or a single boss battle, then starts the match, moving it to `PLAYING`. Selection is shared room state, editable only by the host in the lobby; it survives results, restart, lobby entry and host migration. Unknown modes/boss IDs reject the entire selection.
- Only the host may start/restart or return results to the lobby. Starting or returning to the lobby during play is rejected. Settings are locked while playing; see [multiplayer](multiplayer.md).
- In endless mode, defeating an encounter clears its wave, pauses for [personal upgrade choices](upgrades.md), and starts the next wave when every remaining participant is ready. [Waves](waves.md) owns boss ordering, counters and recovery.
- `DEFEAT` occurs when no living connected match participant remains, including after a disconnect. Waiting members do not keep a match alive. If the last fly and boss die in the same step, defeat takes priority.
- Endless matches have no final victory. A boss battle runs the selected registered encounter at base (wave-1) balance, including all lives, transformations and cutscenes. Timur includes Bruno and the shared finale. Completing that encounter ends in `VICTORY`, using the same cleanup and frozen statistics as defeat, without scheduling another encounter or recovery. Elimination and surrender still end in `DEFEAT`.
- During `PLAYING`, the current host may surrender for the whole room, including while dead, spectating or in a cutscene. Surrender uses the same defeat finalization, cleanup and frozen statistics as elimination; it does not inflict artificial damage or alter recorded HP. Reject surrender outside a running match or from a non-host. [UI](ui.md#match-and-results) owns confirmation.
- Results retain the authoritative outcome, reached wave, total elapsed duration and [match statistics](#match-statistics). The host may start a new match or return to `LOBBY`. Waiting members enter combat at the next match start.

## Match statistics

[MatchStatistics.java](../backend/src/main/java/game/MatchStatistics.java) owns in-memory counters on the simulation thread. Capture the starting participants' IDs and names once, keeping at most one entry per allowed [room member](multiplayer.md#membership-and-host) for that room's current match. Waiting spectators never enter this roster. Departed participants remain in the statistics, including credit for their already-fired shots or collected bombs; rejoining creates a new waiting identity under [multiplayer](multiplayer.md).

Damage sums actual rounded boss HP loss across every wave, boss and life. Attribute player and companion projectiles, Cryo bursts and pickup nukes to their immutable owner ID. Ignore protected/zero-damage hits and overkill beyond remaining HP. Do not count damage to hazards.

Survival time sums fixed simulation steps begun while the connected participant is alive. Include cutscenes, the lethal step and all waves; exclude time dead or disconnected. Pickup revival and wave recovery resume the same counter. There is no extra time increment for the wave-initialization step.

Freeze results at match end, exposing the same totals to every room member, including waiting spectators and members joining during results. Preserve them through class/settings edits and membership changes. Lobby entry and a new match clear results; a new match builds a fresh roster. These result rows have no persistent history; separate [lifetime account counters](player-statistics.md) are saved at match end without changing these results. [UI](ui.md#match-and-results) owns rankings and presentation; [networking](networking.md#transport-and-control-messages) owns delivery.

## Initialization and boundaries

Start/restart preserves connected membership, host, settings and class choices, but resets match duration, upgrades and wave progression, and captures membership for [boss HP scaling](waves.md#hp-and-damage-scaling). Wave initialization and the distinction between match and wave state belong to [waves](waves.md#transition-and-recovery).

Every match start/restart immediately initializes the first wave and enters `PLAYING`, with the arena visible during a server-owned countdown: 3, 2, 1, 0, each held for one second of fixed steps. Until all four values finish, freeze simulation/motion ticks, encounters, projectiles, pickups, class timers, elapsed duration and survival statistics; reject movement/fire/dash and skill commands without retaining them. The next step begins normal gameplay. After upgrade choices initialize each subsequent wave, pause again for 1, 0, each held for one second with the same frozen clocks and blocked controls. Settings/start/lobby remain locked and surrender/disconnect keep their ordinary `PLAYING` semantics. A late join sees the current countdown as a waiting spectator. Match end cancels the countdown; restarting always begins at 3. Graphics loading remains independent under [rendering](rendering.md#view-registries).

## Clocks and cutscenes

Outside the [start/wave countdown](#initialization-and-boundaries) and between-wave card choices, simulation/network ticks continue during `PLAYING`, including cutscenes; total match duration includes cutscenes and all waves. Both pauses freeze simulation/motion ticks, duration and survival statistics. Simulation and motion ticks are local to the current wave. The motion tick advances only outside cutscenes and shared pauses. Use motion time for player movement, flight, dash/immunity, stamina regeneration, pickup timers/history and class timers. Boss-local slow scaling is described in [classes](classes.md).

All cutscenes pause controls, movement, dash, firing, damage and motion timers. Entry clears held movement/fire/dash requests so input cannot accumulate through a pause. See [Timur and Bruno](encounters.md), [arena hazards](hazards.md) and [Kirill](kirill.md#final-phase) for flight clearing and absorption. [Music](ui.md#music) uses a separate presentation clock.

## End and cleanup

End clears active projectiles, rain, gates, tongue activity, transient class/pickup state and presentation effects. Preserve final confirmed impacts until their outgoing frame is encoded. Lobby/restart clears pending impacts; non-consuming join snapshots must not replay them. Result HP/outcome display remains authoritative.

Client epoch changes, room changes, lobby, end and disconnect clear relevant render state and event queues. Arena teardown releases owned objects/listeners while retaining shared textures; see [rendering](rendering.md). No match-local buff or timer may leak into a new match.
