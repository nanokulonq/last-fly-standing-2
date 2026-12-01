# Multiplayer and rooms

Owns invitations, room membership, host authority and joining/disconnecting. Implementation: [GameServer.java](../backend/src/main/java/game/GameServer.java), room rules in [Engine.java](../backend/src/main/java/game/Engine.java), client connection state in [store.ts](../frontend/src/store.ts).

## Membership and host

Private rooms use six-character invite codes and accept up to eight connected members. Strip nicknames and require 2–20 characters. Reject missing/full rooms. The first member is host; disconnect transfers host to the next connected member, including a waiting member. Delete empty rooms. Rooms are in memory; server replacement loses them. Rejoining creates a new member rather than restoring identity.

Only the host may configure, start/restart, [surrender a running match](game-loop.md#states-and-outcomes) or return results to the lobby. The host chooses the [match mode](game-loop.md#states-and-outcomes) and boss in the lobby. In endless mode the server chooses each encounter through [endless waves](waves.md); the lobby exposes settings for all encounters. All players share one player settings record. Settings lock during play and the server validates them independently of UI limits. Personal [class selection](classes.md#selection-and-casting) is independent of host authority.

There are no accounts or authenticated identities. Codes provide invitations, not authentication. Same-host WebSocket Origin validation is part of [networking](networking.md#transport-and-control-messages).

## Join timing

- In the lobby, join the roster and participate at the next match start.
- During play, reserve a place and watch the live arena as a waiting spectator. The member has no current-round actor participation, input, targeting, collection/revival eligibility or effect on the living-player count.
- During results, receive the authoritative outcome, reached wave, elapsed duration and frozen [match statistics](game-loop.md#match-statistics).
- The next match start includes all connected members at full configured health/stamina. Waiting members may hold the CRYO reservation and may inherit host.

Welcome, room state and the one-time binary snapshot must arrive in order; the snapshot is non-consuming for established peers. Joining during absorption must show the current gate pull, bosses and phase without replaying prior effects. Detailed synchronization belongs to [networking](networking.md#join-and-delta-lifecycle).

## Leave and disconnect

Leave room remains available in lobby/results for host and guests. A connection loss removes membership, class reservation and targeting eligibility. If no living combatant remains during play, finish in defeat regardless of waiting members. Room changes must reset client state even when the new room has the same epoch as the previous one.

Bounds, inactivity handling and slow-client disconnection belong to [architecture](architecture.md#resource-bounds). UI invite creation and missing-room recovery belong to [UI](ui.md#entry-and-lobby).
