# Tower Defense

Tower Defense is a separate room type. [GameServer](../backend/src/main/java/game/GameServer.java) shares the authenticated socket, invite codes, connection budgets, host migration, explicit leave and simulation thread with [Classic](multiplayer.md). [TowerDefense](../backend/src/main/java/game/TowerDefense.java) owns the fixed-step simulation. Classic classes, settings, bosses, countdown pauses, music, binary frames, account statistics and achievements do not apply.

## Membership and outcomes

A room has six teams of two and accepts up to twelve connected members including spectators. Lobby joins take the first free slot in team order. Any member may switch to a team with space before start. Host start requires no minimum team size. An empty team has no active goal, enemy or influence on waves. A solo player can defend an area alone.

Only the current host can use **Shuffle** in the lobby. The server randomly pairs all members including the host, filling teams in order with one final solo team for odd rosters. With at least three members, each shuffle changes at least one pairing. The host and succession order stay unchanged. Members can still switch manually after a shuffle.

Joining during play or results gives a waiting spectator no team, actor, income or build rights. Leaving removes the actor immediately. A remaining teammate retains the goal and all towers. Losing the last participant in an area deactivates it. A destroyed goal eliminates its entire team. Both events remove that area's enemy and immediately re-evaluate the wave. Eliminated players can continue watching. Play continues through the last defending team until none remain or the host confirms surrender. Defeat freezes the match. Host authority remains independent of participation.

Host restart or lobby entry preserves existing team assignments and seats waiting members in remaining slots. A fresh match resets all goals, towers, enemies, balances and inputs. It increments the epoch. Nobody joins a wave in progress.

## Waves and building

[DefenseContent](../backend/src/main/java/game/DefenseContent.java) defines geometry, starting gold, goal health, intermission, reward and combat values. The first preparation period starts immediately. Movement and building remain available throughout preparation and combat. At the deadline the server spawns one enemy per active area. Each advances along the straight centerline. On reaching the goal it stays there and attacks after each full attack interval.

Towers fire independently when ready and in range, resolving instant damage in cell order before goal damage that tick. A dead enemy disappears. Once all active corridors are clear, grant the reward once to each surviving player and begin the next shared preparation period. Goals keep their damage. No wave scaling or final victory applies to the prototype.

Any active teammate may buy a tower in any vacant build cell on either side of their own corridor. The server validates epoch, area, cell, catalog ID, occupancy and personal balance before charging only the builder. The first accepted placement wins a race for a cell. Orders do not depend on avatar proximity.

## Presentation and controls

[Play](../frontend/src/Home.tsx) selects Classic by default or Tower Defense before room creation. Joining by code follows the room type. [TowerDefense.tsx](../frontend/src/TowerDefense.tsx) owns the team lobby, personal HUD, observation and results. [DefenseArena](../frontend/src/DefenseArena.ts) owns input and camera. [DefenseView](../frontend/src/DefenseView.ts) draws the common three-column map with texture-free Pixi shapes, reusable labels and bounded beam effects.

- Right-click within the team's area to walk to a point. The server moves at constant speed to the latest valid destination and stops there, respecting the avatar margin. Clicks in other areas are ignored.
- The [camera](../frontend/src/defenseCamera.mjs) starts centered on the team at area scale. Hold the middle mouse button and drag the map to pan across all teams. Release, focus loss or pointer cancellation ends the drag. Numbered map buttons focus an area. Spectators have the same camera access.
- Q selects the first tower. The toolbar also offers all registered towers. Hover previews range. Left-click a free highlighted cell to build. Escape or right-click cancels placement without changing the movement destination. Surrender confirmation blocks new local commands.

## Network and extension points

The [room selector](networking.md#transport-and-control-messages) routes commands by room type. Tower Defense accepts shared host and connection commands, lobby `team` with zero-based team index, host-only `shuffle` without payload, and `build` with epoch, team, cell index and tower ID. Each movement order sends one `move` with epoch, increasing `seq` and finite team-local `x` and `y`. Ignore stale, out-of-area or inactive-player orders. Reject Classic-only commands.

The `room` JSON snapshot contains `game: TOWER_DEFENSE`, code, host, state, epoch, reached wave, next spawn tick (zero during combat), rules, roster with personal gold and team (−1 for waiting), areas with goal HP and built cells, and a non-consuming frame. Refresh it on membership, phase, economy, goal and construction changes. Ordinary `defense` JSON frames at 20 Hz contain epoch, tick, live actor positions, active enemy state and new shots only. Coordinates are local to the corresponding area. Shot decoration is bounded by the map's cell count per broadcast. [Client state](../frontend/src/defense.ts) interpolates samples, suppresses shots at or before the join tick and clears on room/epoch changes.

Add a tower definition with a stable ID and localized label to the catalog. Cost, range, damage and reload apply without transport changes. The wave selector maps the one-based wave to an enemy definition, including a boss with different health, speed or attack values. New attack mechanics require simulation logic. Distinct artwork can dispatch on the transmitted type IDs. [Verification](verification.md#automated-suites) covers catalog substitution and shared room behavior.
