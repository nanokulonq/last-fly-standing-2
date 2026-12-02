# Interface and audio

Owns user-facing layout, input affordances, health display and audio. Implementation: [main.tsx](../frontend/src/main.tsx), [style.css](../frontend/src/style.css), [Classes.tsx](../frontend/src/Classes.tsx), [Pickups.tsx](../frontend/src/Pickups.tsx). Later scoped CSS overrides compact base rules; review the full cascade when changing selectors.

## Entry and lobby

Entering the lobby starts [shared game graphics loading](rendering.md#view-registries) in the background without disabling lobby controls or changing match-start permissions.

Use a dark, readable cartoon UI with concise factual copy, without marketing slogans, decorative captions or promotional footer. The header pairs the title with [the angled fly emblem](../frontend/public/assets/last-fly-mark.svg). Occupied slots use the menu fly on the existing colored backgrounds; empty slots show a plus.

Invite pages allow both joining and creating a new room using the entered nickname. A missing-room error must not prevent creation with a fresh invite. Keep the invite field selectable when clipboard access is unavailable. The lobby shows the roster, a host-only match-mode selector shared with all members, personal class selection/descriptions, host settings and start controls. The default **Your class** section contains personal selection and ability descriptions. **Match settings** contains only room balance controls, navigated by category buttons (Players, Classes, Boss combat, Timur / Kirill, Bruno, Arrow rain and Drops); only the selected category is visible. **How to play** contains controls, the waves explanation and the Hearts & upgrades guide. Keep roster/invites and Start match separate from these sections, with responsive layouts and visible keyboard focus. The always-visible selector offers **Endless waves** and **Boss battle**, with **Timur (with Bruno)** or **Kirill** in boss mode. Guests see disabled selectors reflecting the host choice. Start match names the selected mode/boss. Endless boss ordering is automatic under [waves](waves.md). Boss battle runs all phases; switching modes or bosses requires returning to the lobby. Settings apply on blur/Enter as individual field patches and are validated by the server. [Canonical content descriptors](content-settings.md) generate types, defaults, ranges and shared field controls; fixed parameters are excluded from editing. Keep an actively edited field intact when acknowledgements for other fields arrive. Movement remains shared for the primary bosses, with separate Timur/Bruno attack controls. Kirill timings/radii and all turnstile parameters are fixed and have no editing controls. Class balance controls follow [classes](classes.md#room-balance), and all class descriptions, cooldown tooltips and passive counters reflect the room values. **Boss combat** groups independent base HP and per-wave growth by boss and base damage/growth by attack, including sticky tapes and coconut blasts; turnstiles keep fixed balance. Explain compounded growth from wave 2 and permit zero growth or damage.

## Controls

| Input | Action |
| --- | --- |
| WASD or arrow keys | Move |
| Mouse | Aim independently of movement |
| Hold left mouse button | Fire |
| Shift | Fresh-press dash |
| Q / E or HUD buttons | Immediate class abilities; aimed abilities use the last arena cursor point |
| F3 | Toggle diagnostics |

Focus loss clears gameplay input; action eligibility belongs to [player](player.md). Tooltips must work on hover/focus, and labels/controls must remain accessible.

## Match and results

During play, only the current host sees **Surrender** in the top-right corner, also when dead or spectating. Keep it clear of boss health on narrow screens. Clicking opens a modal confirmation with **Keep playing** focused by default; cancel or Escape sends no command. Only confirming **Surrender** requests [standard defeat](game-loop.md#states-and-outcomes) for everyone. Opening confirmation clears held local controls and blocks new gameplay input until it closes; the shared match continues. The dialog closes if the match ends or host authority is lost.

The arena fills the entire browser content area in both dimensions during play/results, hiding the ordinary header/footer. Stretch the fixed logical viewport independently to width and height: no fixed 16:9 CSS constraint, letterboxing or black bars. The larger world pans behind the screen-space HUD under [arena and camera](arena.md), which owns visible extents, boundaries, cursor conversion and cutscene transitions. Cutscene subtitles sit below the central scene focus, retaining Russian dialogue and speaker attribution.

HUD floats over the arena and shows the authoritative current wave above boss health in endless mode, or **Boss battle** in single-boss mode. Aim and fire pass through informational elements. Buttons remain clickable. Each boss entry shows name, numeric current/maximum HP and a health bar using the server-supplied maximum for the current wave. Timur's health-dependent costumes use that same maximum. Show Timur in Bruno's intro, Bruno from his first fight through outro, Timur through absorption and both from revival through the finale. Preserve [cutscene dialogue and attribution](encounters.md#presentation-contract). Kirill's HUD also shows the current combat phase in Russian.

The bottom HUD shows local HP, green authoritative stamina, centered ability icons with cooldown/active timers and tooltips, and compact accessible music/SFX sliders. Keep controls inside narrow viewports. Waiting-member spectator status sits below the boss HUD. Class descriptions are available in lobby and after victory/defeat. Cryo shows separate Frost counts for both living finale bosses; E availability uses eligible Frost on either boss. Its tooltip describes the simultaneous cast and shared cooldown under [classes](classes.md#cryo--cryofly). Volt uses generated Capacitor/Blink/Overvoltage icons, a charge counter against the configured cap and an active E timer. Blink tooltips and cooldown shading reflect its shorter cooldown during Overvoltage. Descriptions and balance fields reflect every configured Volt parameter.

Results show authoritative outcome/duration, **Waves reached** in endless mode or the chosen boss in boss mode, and expandable settings. After victory or defeat, every member sees two complete participant rankings: **Top damage** and **Top survival time**, using the server's frozen [match statistics](game-loop.md#match-statistics). Rank each metric descending, share competition ranks for equal totals and order ties by player ID. Show damage to one decimal and survival time as minutes:seconds.tenths, highlighting the local player. Departed players retain their recorded names; waiting spectators are not ranked. Rankings remain visible until lobby entry, restart or leaving the room, and never appear at a wave transition. Tables sit side by side on wide screens and stack on narrow screens inside the scrollable results panel. Host-only restart/lobby controls remain permission-aware; Leave room is available to all members in lobby/results. Returning to lobby restores ordinary page layout.

## Health display

HUD and overhead player health share [healthDisplay.mjs](../frontend/src/healthDisplay.mjs), [HealthHearts.tsx](../frontend/src/HealthHearts.tsx) and [PlayerHealth.ts](../frontend/src/PlayerHealth.ts). Each heart represents 2 HP; 1 HP is half. Show at most five slots, including empty slots. If configured maximum HP exceeds 10, always show one heart plus current/maximum numbers, even after current HP falls below 10. Keep fractional health truthful and labels accessible; boss health remains numeric with a bar.

Use one decimal in numeric HP/damage values. Keep the tongue warning's target label above name/hearts, or below the target near the top boundary. Overhead rendering caches/crop cleanup belong to [rendering](rendering.md#health).

## Items and feedback

Collectible world drops show only their supplied icons: no surrounding bubbles, ground labels, healing labels or pickup-name toasts. Provide the Hearts & upgrades guide and accessible effect HUD descriptions/timers. Effect overlays let aiming/shooting pass through. World decoy/nuke/trail views are bounded under [rendering](rendering.md#hazards). Mechanics belong to [items](items.md).

## Music

[useBackgroundMusic.ts](../frontend/src/useBackgroundMusic.ts) discovers root `music/` recursively at build time; [music.mjs](../frontend/src/music.mjs) owns shuffled playback. Recognize MP3, Ogg, Opus, WAV, WebM, FLAC, M4A and AAC. With no readable tracks, remain silent. Skip unreadable files and retry blocked playback on interaction. Avoid immediate repetition across shuffle-cycle boundaries when alternatives exist.

Play only during a connected active match, including cutscenes and wave transitions. Start each match with a fresh shuffled cycle: play every readable track once before reshuffling, or repeat the only readable track from the beginning. On results, lobby entry or disconnect, stop playback and discard the current position and remaining queue. Restarting starts a fresh cycle from time zero; when alternatives exist, its first track differs from the last selected track of the previous match. Per-tab volume starts at 5%, permits 0–100%, and is available at the top of lobby, on results and in the arena. Dispose listeners/audio on teardown. Playlist build/restart instructions belong to [README](../README.md#development).

## Damage sounds

[sfx.mjs](../frontend/src/sfx.mjs) owns Web Audio playback; [damageSounds.ts](../frontend/src/damageSounds.ts) binds its lifetime and sample banks. Preload and decode all unique samples when the app mounts, sharing concurrent loads and retaining successful buffers. Retry failed samples on interaction without decoding successful siblings again. Pointer/keyboard interaction unlocks the single AudioContext. Until decoding/unlocking completes, drop events rather than replaying old damage later. SFX use no HTMLAudioElement and do not depend on the music player.

Consume accepted authoritative player-hit and positive-damage boss-impact deltas in [store.ts](../frontend/src/store.ts), outside the renderer. Include lethal hits and all shared skill/nuke impacts. Ignore zero-damage deflections, join-snapshot history, stale frames and hits for absent actors. The server sends gameplay events only, with no audio commands or protocol changes. Shooting has no SFX yet.

Personal damage is centered at full relative gain. Teammate and boss damage is quieter, fades radially to silence with distance and pans by horizontal offset from the local actor's authoritative position. Dead actors retain their position as listener; spectators without an actor use the primary boss. The drawing's example percentages are illustrative. Limits, attenuation and throttle parameters are canonical in `SFX_LIMITS` in [sfx.mjs](../frontend/src/sfx.mjs).

Use a fixed voice pool with permanent gain/panner chains and shared decoded AudioBuffers. Each playback creates a one-shot AudioBufferSourceNode; completion or interruption disconnects it and clears references. A bounded microtask queue coalesces hit bursts by sample bank/personal channel, retaining the loudest. Personal damage takes precedence in the queue and evicts foreign voices first; foreign events never interrupt or throttle personal voices. Throttle each bank and each shared sample independently of render/network frequency, with separate personal/world clocks. Boss banks choose a random available variant. Bruno and Kirill currently alias Timur's six trimmed recordings, sharing downloads and buffers while retaining separate replaceable banks. [Sample provenance](../frontend/public/assets/sfx/README.md) records the source assets.

An independent **Sound volume** slider starts at 100%, permits 0–100%, and retains its value within the tab across matches and room changes. Show both volume controls in lobby/results and compact labeled Music/SFX controls in the HUD, including narrow screens. It controls the SFX master gain only; zero also clears pending/active sounds. Music volume remains independent. Epoch/room changes, results, lobby, disconnect and hidden-tab transitions clear pending events, active voices and throttles, retaining buffers for reuse. Returning to a visible active match accepts new events. App teardown aborts loads, removes listeners, disconnects nodes and closes the context.
