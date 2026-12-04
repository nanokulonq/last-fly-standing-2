# Multiplayer and rooms

Owns invitations, room membership, host authority and joining/disconnecting. Implementation: [GameServer.java](../backend/src/main/java/game/GameServer.java), room rules in [Engine.java](../backend/src/main/java/game/Engine.java), client connection state in [store.ts](../frontend/src/store.ts).

## Membership and host

Private rooms use six-character invite codes and accept up to ten connected members (`Engine.MAX_PLAYERS`). Require a completed [authenticated profile](authentication.md) and use its username, never a name from `create`/`join`. Reject missing/full rooms and another connection of the same account in one room. The first member is host; disconnect transfers host to the next connected member, including a waiting member. Delete empty rooms. Server replacement loses rooms. Rejoining creates a new game member, while the persistent account remains the same.

Only the host may start/restart, [surrender a running match](game-loop.md#states-and-outcomes) or return results to the lobby. A host of either account role chooses [waves or a specific boss](game-loop.md#states-and-outcomes) in the lobby. Shared balance editing is restricted to [admin members](authentication.md#roles), including admins who are not host; hosting alone grants no balance-editing permission. In endless mode the server chooses each encounter through [endless waves](waves.md); the lobby exposes settings for all encounters. All players share one player settings record. Settings lock during play and the server validates them independently of UI limits. Personal [class selection](classes.md#selection-and-casting) is independent of host authority.

Codes provide invitations; [Telegram login and session validation](authentication.md) provide authentication. Host migration does not grant admin permissions. Session expiry/logout use ordinary disconnect cleanup.

## Join timing

- In the lobby, join the roster and participate at the next match start.
- During play, reserve a place and watch the live arena as a waiting spectator. The member has no current-round actor participation, input, targeting, collection/revival eligibility or effect on the living-player count.
- During results, receive the authoritative outcome, reached wave, elapsed duration and frozen [match statistics](game-loop.md#match-statistics).
- The next match start includes all connected members at full configured health/stamina. Waiting members may hold the CRYO reservation and may inherit host.

Welcome, room state and the one-time binary snapshot must arrive in order; the snapshot is non-consuming for established peers. Joining during absorption must show the current gate pull, bosses and phase without replaying prior effects. Detailed synchronization belongs to [networking](networking.md#join-and-delta-lifecycle).

## Leave and disconnect

Leave room remains available in lobby/results for host and guests. A connection loss removes membership, class reservation and targeting eligibility. If no living combatant remains during play, finish in defeat regardless of waiting members. Room changes must reset client state even when the new room has the same epoch as the previous one.

The client sends explicit `leave` before closing its socket. On the simulation thread, remove that peer's membership, release its arsenal lock, migrate the host or delete the empty room, and finalize a last-participant match once; only then acknowledge with private `left` and end the peer output. The client closes transport after acknowledgement, with a one-second fallback and listener/timer cleanup for stalled or already-closed connections. Normal close/timeout cleanup remains idempotent and uses the same membership removal. Room lifetime and arsenal availability do not wait for the close handshake or inactivity timeout.

Bounds, inactivity handling and slow-client disconnection belong to [architecture](architecture.md#resource-bounds). UI invite creation and missing-room recovery belong to [UI](ui.md#entry-and-lobby).
