# Tower Defense

Tower Defense is a separate room type. [GameServer](../backend/src/main/java/game/GameServer.java) shares the authenticated socket, invite codes, connection budgets, host migration, explicit leave and simulation thread with [Classic](multiplayer.md). [TowerDefense](../backend/src/main/java/game/TowerDefense.java) owns the fixed-step simulation. Classic class mechanics, settings, bosses, countdown pauses, binary frames, account statistics and achievements do not apply.

## Membership and outcomes

The lobby and defeat screen allow each member, including waiting spectators, to choose a Tower Defense class for the next match. Volt (electricity) is the default. Cryofly (frost), Pyromancer (fire) and Aquarius (water) complete the roster. Choices persist through team changes, shuffle and restart for that membership. Duplicate classes are unrestricted. Every class has the full tower catalog. Class affinity grants no damage bonus or Classic kit.

A room has six teams of two and accepts up to twelve connected members including spectators. Lobby joins take the first free slot in team order. Any member may switch to a team with space before start. Host start requires no minimum team size. An empty team has no active goal, enemy or influence on waves. A solo player can defend an area alone.

Only the current host can use **Shuffle** in the lobby. The server randomly pairs all members including the host, filling teams in order with one final solo team for odd rosters. With at least three members, each shuffle changes at least one pairing. The host and succession order stay unchanged. Members can still switch manually after a shuffle.

Joining during play or results gives a waiting spectator no team, actor, income or build rights. Leaving removes the actor immediately. A remaining teammate retains the goal and all towers. Losing the last participant in an area deactivates it. A destroyed goal eliminates its entire team. Both events remove all enemies from that area and immediately re-evaluate the wave. Eliminated players can continue watching. Play continues through the last defending team until none remain or the host confirms surrender. Defeat freezes the match. Host authority remains independent of participation.

Host restart or lobby entry preserves existing team assignments and seats waiting members in remaining slots. A fresh match resets all goals, towers, enemies, balances and inputs. It increments the epoch. Nobody joins a wave in progress.

## Waves and building

[DefenseMap](../backend/src/main/java/game/DefenseMap.java) uses a uniform scale for the 1400 × 1123 [ward artwork](../frontend/public/assets/arenas/ward_background.webp) repeated for all teams. The painted floor bounds player movement. Measured columns and rows locate 288 independent build slots, one per cross. The two outer red doors are entrances. Mirrored routes follow the arrows and run side by side up the central corridor to the same green exit. The server samples quadratic bends and measures cumulative distance along each route.

[DefenseContent](../backend/src/main/java/game/DefenseContent.java) defines the tower catalog, economy, enemy models and goal health. Preparation starts immediately and previews the upcoming enemy. Movement and building remain available throughout preparation and combat. On each release, one enemy emerges at each door of every active area. Each advances at constant speed along its route, carrying any remaining distance through turns. On arrival each stays at the exit and damages the shared goal after each full attack interval.

Maximum HP is 75 × 1.168^(n − 1) using the one-based match wave, including after the rotation wraps. Keep fractional HP in combat. Only a fresh match resets the exponent.

Starting on the tick after emergence, move each enemy before targeting. Each ready tower fires once at the nearest living enemy within Euclidean range. Ties favor earlier spawns, then the left entrance. Resolve instant damage in cell order before enemies attack the goal that tick. A dead enemy disappears. Once the final pair has spawned and all active routes are clear, grant the reward once to each surviving player and begin the next shared preparation period. Goals keep their damage. There is no final victory.

Each of the four elements has one basic tower. Apply the tower's element against the enemy element independently of the builder and enemy model. Fire deals double damage to frost, frost to electricity, electricity to water and water to fire. Reversed pairs deal half damage. All other pairs use base damage. Enemies with no element take each tower's base damage (×1). Only enemies can use `NONE`, which has no entry in `strongAgainst`.

Any active teammate may buy a tower in any vacant build cell in their own area. The server validates epoch, area, cell, catalog ID, occupancy and personal balance before charging only the builder. The first accepted placement wins a race for a cell. Orders do not depend on avatar proximity.

### Wave configuration

[DefenseWaves](../backend/src/main/java/game/DefenseWaves.java) reads [content/td/waves.json](../content/td/waves.json) relative to the application working directory once at startup, before the simulation starts. A missing external file selects the copy packaged in the JAR. An invalid or unreadable file fails startup. All rooms and match restarts share the loaded rotation until the application restarts.

Use a non-empty JSON array. Add one object per wave in play order. The list repeats from the beginning with no fixed number of entries. Each object requires exactly these five fields.

| Field | Meaning |
| --- | --- |
| `countPerDoor` | Positive integer releases per entrance, bounded by [MAX_PER_DOOR](../backend/src/main/java/game/DefenseWaves.java). Each team faces twice this many enemies. |
| `enemyType` | Model ID, one of `timur`, `mentor`, `alexander`, `kirill`. |
| `element` | Independent of the model, one of `none`, `electric`, `frost`, `fire`, `water`. Use `none` for an ordinary enemy. |
| `speed` | Positive finite movement speed in map units per second. |
| `spawnIntervalSeconds` | Seconds between releases, rounded to the nearest simulation tick. Allow at least one tick and keep the release schedule within the simulation clock. The first pair appears as preparation ends. |

### Gold

At each match start, seat waiting players first and calculate starting gold separately for each team. A solo player receives 500 gold. Each member of a pair receives 250. A teammate leaving during play does not change the starting allocation. Each basic tower costs 175. [DefenseContent](../backend/src/main/java/game/DefenseContent.java) owns the economy and tower catalog.

All classes have Interest. Every 10 seconds of match time, each active player earns 2% of their current personal balance, including fractional gold and previously earned interest. The clock starts with the first preparation and runs continuously across waves and breaks. The server samples the balance after accepted purchases and before combat and wave rewards on that tick. Waiting spectators and eliminated teams earn nothing. Defeat stops the clock and a new match starts it from zero.

For match wave n, the base reward is G(n) = 60 × 1.10^(n − 1). The exponent continues across rotation boundaries. At shared clearance each surviving team receives two shares of G(n). Each member of a pair receives one share. A player alone at clearance receives both.

Each kill immediately credits G(n) / `countPerDoor` to the builder of the tower that dealt the lethal hit. A departed builder's towers remain active without paying another player. Removing enemies on elimination awards nothing. Personal balances retain fractional earnings across kills, purchases and waves. Only whole gold is displayed and spendable. A new match resets both the balance and its fractional remainder.

## Presentation and controls

The wave preview and combat HUD use the same localized enemy label. The model supplies the base name. Electricity adds “AI”, frost adds “Frostbitten”, fire adds “Hot” and water adds “the Diver” to any model. Ordinary enemies keep their base name, show “No element” in the HUD and have a neutral health bar without an elemental emblem, glow or particles.

The wave panel tracks the team's kills against all enemies from both doors. Only lethal hits count. Before clearance the panel shows the personal reward for the current team size. During the next preparation it retains the completed count and actual payout, even if a teammate leaves. The counter resets with the next wave's first pair. The tower toolbar shows personal gold, the Interest rate, estimated next payment, a countdown and a progress bar driven by server ticks. Display reward amounts to at most two decimal places. Yellow numbers rise and fade at paid kills in all visible areas. They show the bounty paid to the tower owner, independent of the viewer.

[Music and volume](ui.md#music) use the shared room player and the Tower Defense playlist rules.

[Play](../frontend/src/Home.tsx) selects Classic by default or Tower Defense before room creation. Joining by code follows the room type. [TowerDefense.tsx](../frontend/src/TowerDefense.tsx) owns the team lobby, personal HUD, observation and results. [DefenseArena](../frontend/src/DefenseArena.ts) owns input and camera. [DefenseView](../frontend/src/DefenseView.ts) draws the common three-column map. [DefenseArt](../frontend/src/DefenseArt.ts) preloads one shared background, glow, fly pairs and enemy artwork in the lobby and awaits them on mount, including direct spectator entry. The [fly rig](rendering.md#flies) uses the Classic Volt and Cryofly skins or the dedicated Pyromancer and Aquarius SVG body and wing pairs. [Enemy rigs](../frontend/src/DefenseEnemies.ts) animate Timur and Hawaiian-shirt Kirill with separate legs and share the Classic Mentor walk and Alexander flight. A separate glow and particle layer follows the enemy element. Visible enemies reuse a bounded pool within the wave. The HUD identifies the enemy and its element. Tower previews, turrets and shots use the tower element color. Both entrance lights pulse during preparation and emergence. Goal damage triggers a flash and an attack motion at the exit. Heading, flapping, construction, recoil, sparks and per-target hit flashes are cosmetic. The join snapshot initializes existing towers without replaying construction. Each epoch owns its display objects and reuses cached textures across remounts.

- Right-click to fly to a point. Hold the right button to steer toward the cursor. [Movement input](../frontend/src/defenseMovement.mjs) sends the initial destination immediately, samples the latest camera projection at up to 20 Hz and sends a changed destination on release, including a quick drag. Unchanged points produce no repeated network traffic. Leaving the canvas, focus loss, pointer cancellation, entering placement or losing control ends the hold without a final order. The server moves at constant speed to the latest valid destination and stops there, clamping border destinations to the interior with an avatar margin. Clicks in other areas are ignored.
- The [camera](../frontend/src/defenseCamera.mjs) starts with both entrances and the goal in view, fitting the width of one area up to the close zoom limit. Scroll down to zoom out smoothly up to a full view of the area under the camera center. Scroll up to zoom in toward the pointer, limited to the original 1600 × 900 reference scale. The fit adapts to viewport size. Movement and build clicks use the displayed transform throughout. Hold the middle mouse button and drag the map to pan across all teams. Release, focus loss or pointer cancellation ends the drag. Numbered map buttons focus an area. Spectators have the same camera access.
- Q, W, E and R open the electricity, frost, fire and water catalogs respectively. The toolbar offers the same choices. Select a tower to enter placement. Hover previews range. Left-click a free highlighted cell to build. Escape or right-click cancels the catalog or placement without changing the movement destination. Surrender confirmation blocks new local commands.

## Network and extension points

The [room selector](networking.md#transport-and-control-messages) routes commands by room type. Tower Defense accepts shared host and connection commands, lobby `team` with zero-based team index, `class` with a Tower Defense class name in `class` (`VOLT`, `CRYO`, `PYROMANCER` or `AQUARIUS`) before play or after defeat, host-only `shuffle` without payload, and `build` with epoch, team, cell index and tower ID. Each movement order sends one `move` with epoch, increasing `seq` and finite team-local `x` and `y`. Ignore stale, out-of-area or inactive-player orders. Reject Classic-only commands.

The `room` JSON snapshot contains `game: TOWER_DEFENSE`, code, host, state, epoch, nullable [music sample](networking.md#music-synchronization), reached wave, next spawn tick (zero during combat), rules, roster with personal gold, `flyClass` and team (−1 for waiting), areas with goal HP and built cells, and a non-consuming frame. The shared `enemy` describes the upcoming or active model, label, element, maximum HP and combat values (null in lobby). Rules include elemental towers, the `strongAgainst` map, tile size, `paths` with ordered route anchors before rounding (left then right, each from entrance to goal) and indexed build cell centers. Refresh the snapshot on membership, phase, economy, goal and construction changes. Ordinary `defense` JSON frames at 20 Hz contain epoch, tick, live actor positions, active enemy state and new shots only. Actors, enemies and shot endpoints carry both `x` and `y` local to their area. Enemy samples include `route`, remaining HP and a stable zero-based spawn slot `id` within the wave. Match shots by `team` and `target` (the same slot). Interpolate by team and slot across frames, including after earlier enemies disappear. Shot decoration is bounded by the map's cell count per broadcast. [Client state](../frontend/src/defense.ts) interpolates samples, suppresses shots at or before the join tick and clears on room/epoch changes.

For the [economy HUD](#presentation-and-controls), rules include `interestTicks` and `interestPercent`. Each player includes the projected `interest` payment and each area includes `kills` and personal `waveGold`. The shared `waveSize` is the denominator of the displayed kill count. A paid lethal shot includes `bounty` only in live frames. Keep the shot's original amount and location across the transition to preparation. Apply the same join and epoch filtering as for beams and reuse a bounded pool of labels.

Add a tower definition with a stable ID, element and localized label to the catalog. Cost, range, damage and reload apply without transport changes. Add waves using the [rotation file](#wave-configuration). A new model requires a server definition, localized label and client artwork and rig. New attack mechanics require simulation logic. [Verification](verification.md#automated-suites) covers catalog substitution and shared room behavior.
