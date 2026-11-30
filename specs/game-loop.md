# Game loop

Owns match states, wave boundaries and shared pause/reset semantics. Implementation: [Engine.java](../backend/src/main/java/game/Engine.java), with transport/state broadcasts in [GameServer.java](../backend/src/main/java/game/GameServer.java).

## States and outcomes

- A room begins in `LOBBY`. The host starts an endless match, moving it to `PLAYING`.
- Only the host may start/restart or return results to the lobby. Starting or returning to the lobby during play is rejected. Settings are locked while playing; see [multiplayer](multiplayer.md).
- Defeating an encounter clears its wave and automatically starts the next wave. [Waves](waves.md) owns boss ordering, counters and recovery.
- `DEFEAT` occurs when no living connected match participant remains, including after a disconnect. Waiting members do not keep a match alive. If the last fly and boss die in the same step, defeat takes priority.
- Endless matches have no final victory. The `VICTORY` ordinal remains reserved for wire compatibility.
- Results retain the authoritative outcome, reached wave and total elapsed duration. The host may start a new match or return to `LOBBY`. Waiting members enter combat at the next match start.

## Initialization and boundaries

Start/restart preserves connected membership, host, settings and class choices, but resets match duration, upgrades and wave progression. Wave initialization and the distinction between match and wave state belong to [waves](waves.md#transition-and-recovery).

## Clocks and cutscenes

Simulation/network ticks continue during `PLAYING`, including cutscenes; total match duration includes those pauses and all waves. Simulation and motion ticks are local to the current wave. The motion tick advances only outside cutscenes. Use motion time for player movement, flight, dash/immunity, stamina regeneration, pickup timers/history and class timers. Boss-local slow scaling is described in [classes](classes.md).

All cutscenes pause controls, movement, dash, firing, damage and motion timers. Entry clears held movement/fire/dash requests so input cannot accumulate through a pause. See [Timur and Bruno](encounters.md), [arena hazards](hazards.md) and [Kirill](kirill.md#final-phase) for flight clearing and absorption. Music continues throughout a connected active match, including wave transitions; see [UI](ui.md#music).

## End and cleanup

End clears active projectiles, rain, gates, tongue activity, transient class/pickup state and presentation effects. Preserve final confirmed impacts until their outgoing frame is encoded. Lobby/restart clears pending impacts; non-consuming join snapshots must not replay them. Result HP/outcome display remains authoritative.

Client epoch changes, room changes, lobby, end and disconnect clear relevant render state and event queues. Arena teardown releases owned objects/listeners while retaining shared textures; see [rendering](rendering.md). No match-local buff or timer may leak into a new match.
