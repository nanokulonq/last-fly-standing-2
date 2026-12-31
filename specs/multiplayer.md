# Multiplayer and rooms

Owns invitations, room membership, host authority and joining/disconnecting. Implementation: [GameServer.java](../backend/src/main/java/game/GameServer.java), room rules in [Engine.java](../backend/src/main/java/game/Engine.java), client connection state in [store.ts](../frontend/src/store.ts).

## Membership and host

[Telegram invitations](telegram-bot.md#one-message-per-room) can reserve a code and mode before a room exists. The first successful join creates the actual room. Thereafter the same rules apply to all invitations.

Private rooms use six-character invite codes. Classic accepts up to ten connected members (`Engine.MAX_PLAYERS`). [Tower Defense](tower-defense.md#membership-and-outcomes) defines its own capacity, team assignments, late joins and outcomes. Require a completed [authenticated profile](authentication.md) and use its username, never a name from `create`/`join`. Reject missing/full rooms and another connection of the same account in one room. The first member is host; disconnect transfers host to the next connected member, including a waiting member. Delete empty rooms. Server replacement loses rooms. Rejoining creates a new game member unless the account has a [reserved Tower Defense seat](tower-defense.md#membership-and-outcomes).

Only the host may start/restart, [surrender a running match](game-loop.md#states-and-outcomes) or return results to the lobby. In Classic, a host of either account role chooses [waves or a specific boss](game-loop.md#states-and-outcomes) in the lobby. Shared balance editing requires the [settings permission](authentication.md#roles). In endless mode the server chooses each encounter through [endless waves](waves.md); the lobby exposes settings for all encounters. All players share one player settings record. Personal [class selection](classes.md#selection-and-casting) is independent of host authority.

Codes provide invitations; [sign-in and session validation](authentication.md) provide authentication. Session expiry/logout use ordinary disconnect cleanup.

## Join timing

Classic follows these timing rules. For team rooms see [Tower Defense](tower-defense.md#membership-and-outcomes).

- In the lobby, join the roster and participate at the next match start.
- During play, reserve a place and watch the live arena as a waiting spectator. The member has no current-round actor participation, input, targeting, collection/revival eligibility or effect on the living-player count.
- During results, receive the authoritative outcome, reached wave, elapsed duration and frozen [match statistics](game-loop.md#match-statistics).
- The next match start includes all connected members at full configured health/stamina. Waiting members may hold the CRYO reservation and may inherit host.

Welcome, room state and the one-time binary snapshot must arrive in order; the snapshot is non-consuming for established peers. Joining during absorption must show the current gate pull, bosses and phase without replaying prior effects. Detailed synchronization belongs to [networking](networking.md#join-and-delta-lifecycle).

## Leave and disconnect

Leave room remains available in lobby/results for host and guests. In Classic, a connection loss removes membership, class reservation and targeting eligibility. If no living combatant remains during play, finish in defeat regardless of waiting members. Room changes must reset client state even when the new room has the same epoch as the previous one.

The client sends explicit `leave` before closing its socket. On the simulation thread, detach that peer under the mode's membership rules, release its arsenal lock, migrate the host or delete the empty room, and finalize a last-participant Classic match once. Only then acknowledge with private `left` and end the peer output. The client closes transport after acknowledgement, with a one-second fallback and listener/timer cleanup for stalled or already-closed connections. Normal close/timeout cleanup remains idempotent and uses the same membership rules. Room lifetime and arsenal availability do not wait for the close handshake or inactivity timeout.

Bounds, inactivity handling and slow-client disconnection belong to [architecture](architecture.md#resource-bounds). UI invite creation and missing-room recovery belong to [UI](ui.md#entry-and-lobby).
