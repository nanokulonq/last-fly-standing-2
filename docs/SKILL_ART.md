# Ability icon sources

This document records asset provenance. Current ability behavior belongs to [classes](../specs/classes.md); runtime asset ownership and effects belong to [rendering](../specs/rendering.md).

Generated with the built-in imagegen tool, then resized to 256 × 256 PNG for the game. The six final assets are in `frontend/public/assets/skills/`.

Each request used this shared prompt, inserting the subject below:

> Use case: stylized-concept. Asset type: one square fantasy action game ability icon. {subject} Hand-painted crisp cartoon game art, strong readable silhouette, dark brown-black background, high contrast, restrained painterly detail, centered close-up, full bleed square, no text, no letters, no UI frame, no watermark. Designed to remain clear at 64 pixels. This icon is part of a coherent set for a cartoon fly bullet-hell game.

| Asset | Subject |
| --- | --- |
| `afterburner.png` | A cartoon fly surging forward with bright amber jet-like streaks behind its wings, energetic speed burst. |
| `overload.png` | A cartoon fly thorax overcharged with violet electricity, three bright cyan bolts erupting forward. |
| `focus.png` | Three small cartoon flies aligned side by side aiming cyan energy shots toward a single red crosshair. |
| `swarm.png` | Three cartoon flies circling protectively around a green shield, a tan sticky flypaper arrow shattering against the shield. |
| `mist.png` | A spreading swirling pool of blue-white icy mist with a bright snowflake above it. |
| `freeze.png` | A large angular blue ice crystal encasing a shadow of a boss, exploding white snowflake at center. |

Ice combat textures reproduce the supplied ice-shot reference paths and snowflake/particle shapes in a shared canvas atlas; they are separate from these menu/HUD icons. Flight always uses server-configured projectile speed.
