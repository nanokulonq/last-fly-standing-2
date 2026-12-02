# Arena and camera

Owns world dimensions, boundaries, the visible viewport and camera transitions. Server geometry: [ArenaBounds.java](../backend/src/main/java/game/ArenaBounds.java). Client geometry and camera math: [arenaGeometry.mjs](../frontend/src/arenaGeometry.mjs). Integration and layers: [Arena.tsx](../frontend/src/Arena.tsx).

## World and viewport

The authoritative arena is 3840 × 2160 world units. The fixed logical viewport is 1920 × 1080: world objects retain their original logical scale. Stretch that viewport independently to the browser's width and height under [UI layout](ui.md#match-and-results). Resizing does not change the logical visible extent or zoom. There is no letterboxing, manual camera control, dynamic zoom or off-screen indicator.

Each client smoothly follows its own displayed actor center, including predicted movement, forced movement, dash, Blink and Rewind. Use time-based exponential damping with the response defined in [the controller](../frontend/src/arenaGeometry.mjs), independent of frame rate. The actor may temporarily move away from screen center while the camera catches up, including after an instantaneous Blink; large positional changes do not bypass damping. Do not clamp the camera to world bounds. Cosmetic fly bob/recoil does not move its target. A dead participant's camera settles on their actor's final position; revival resumes following. A waiting spectator without an actor smoothly follows the primary boss. Initial room/wave placement and epoch/room resets snap the camera to the new target so old follow state cannot leak into a new scene; results settle on the participant's position.

The server clamps player centers to collision-radius margins inside the arena. Boss clearance, spawns, drop placement, beam endpoints, projectile expiry and distance-based effects use the same world bounds, independently of any client's camera. Speeds, attack radii, spawn cadence and the player spawn-ring radius do not scale with the arena. Bruno pursues across the arena under his [encounter rules](encounters.md#brunos-twin-lasers), with hitbox clearance at every wall.

## Boundaries and aiming

The active encounter's [background artwork](rendering.md#arena-backgrounds) covers the floor and ends at a visible wall on the arena boundary. Beyond it is an empty, impassable visual void, large enough to fill the viewport even when a player stands at a corner. The void is background, not extra simulated terrain. Clip world presentation to the floor boundary, including outside hazard births and departures; draw the wall outside that clipped content. Hazards still cross the boundary according to their normal server rules. [Rendering ownership](rendering.md#ownership-and-cleanup) applies to the camera container and mask.

Convert the last screen cursor through the current canvas rectangle and actual camera position on every render and immediately before sending input or casting. Update the camera from the displayed actor center before computing that frame's local facing and effects; never substitute the actor position for a lagging camera. A stationary mouse must continue to point at the same screen location while the camera moves or the browser resizes. Movement aim may point into the void: retain its direction rather than clamping the point to a wall; the server bounds extreme coordinates. Aimed abilities independently clamp their destinations to their existing legal arena margins. HUD remains in screen space and never pans. Existing world target labels are hidden when their target is outside the viewport.

## Cutscenes

Encounter views supply a focus, phase age and duration to a shared camera controller. Pan with smooth easing from the current camera to the scene focus on entry. Return during the final part of the shared pause so that the actor is centered when combat resumes. Pan duration is defined in [the controller](../frontend/src/arenaGeometry.mjs) and shortens to at most half the scene duration. No client-only gameplay pause or network camera messages are introduced.

Timur's Bruno intro/outro and absorption focus Timur. Absorption holds its focus through its end, then smoothly transfers to Bruno for revival, without an intermediate return to the player. Revival returns to the player before the joint finale. Kirill's transformation focuses Kirill and returns before his final combat phase. A spectator returns to the primary-boss fallback. Existing [shared clocks and pauses](game-loop.md#clocks-and-cutscenes), dialogue and scene durations remain authoritative and unchanged.
