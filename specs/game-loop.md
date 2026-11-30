# Game loop

Owns room-level states, round boundaries and shared pause/reset semantics. Implementation: [Engine.java](../backend/src/main/java/game/Engine.java), with transport/state broadcasts in [GameServer.java](../backend/src/main/java/game/GameServer.java).

## States and outcomes

- A room begins in `LOBBY`. The host starts a round, moving it to `PLAYING`.
- Only the host may start/restart or return results to the lobby. Starting during play and returning to the lobby during play are rejected. Settings are locked while playing; see [multiplayer](multiplayer.md).
- `VICTORY` requires both bosses defeated in the [Timur and Bruno finale](encounters.md) or Kirill defeated after his [transformation](kirill.md#final-phase).
- `DEFEAT` occurs when no living connected participant remains, including after a disconnect. Waiting members do not keep a round alive.
- Results retain the authoritative outcome and elapsed duration. The host may start another round in the same room or return to `LOBBY`. A waiting member joins combat at the next start.

## Round initialization

Start/restart preserves connected membership, host, settings, encounter and class choices. It increments the epoch and resets combat state, including player control effects, projectile/hazard deltas and pending impacts. Reset stamina and player HP to their configured maxima. Place the primary boss at the world center and players evenly on a radius-400 circle around him.

Input from a previous epoch cannot affect the new round. Client sequences remain monotonic across restarts even though the server resets its per-round accepted sequence; see [networking](networking.md).

## Clocks and cutscenes

The fixed simulation/network tick continues during `PLAYING`, including cutscenes; elapsed duration includes those pauses. The motion tick advances only outside cutscenes. Use motion time for player movement, flight, dash/immunity, stamina regeneration, pickup timers/history and class timers. Boss-local slow scaling is described in [classes](classes.md).

All cutscenes pause controls, movement, dash, firing, damage and motion timers. Entry clears held movement/fire/dash requests so input cannot accumulate through a pause. See [Timur and Bruno](encounters.md), [arena hazards](hazards.md) and [Kirill](kirill.md#final-phase) for flight clearing and absorption. Music continues during a connected active match. See [UI](ui.md#music).

## End and cleanup

End clears active projectiles, rain, gates, tongue activity, transient class/pickup state and their presentation effects. Preserve the final confirmed impact until its outgoing frame is encoded. Lobby/restart clears pending impacts; the non-consuming join snapshot must not replay them. Result HP/outcome display remains authoritative.

Client epoch changes, room changes, lobby, end and disconnect clear relevant render state and event queues. Arena teardown releases owned objects/listeners while retaining shared textures; see [rendering](rendering.md). No round-local buff or timer may leak into a restart.
