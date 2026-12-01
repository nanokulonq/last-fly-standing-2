# Ability icon sources

This document records asset provenance. Current ability behavior belongs to [classes](../specs/classes.md); runtime asset ownership and effects belong to [rendering](../specs/rendering.md).

Generated with the built-in imagegen tool, then resized to 256 × 256 PNG for the game. The final assets are in `frontend/public/assets/skills/`.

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

Volt adds three 256 × 256 PNG icons using the built-in imagegen tool. These requests used this full shared prompt, inserting each subject below:

> Use case: stylized-concept. Asset type: one square fantasy action game ability icon for the Volt fly class. {subject} Hand-painted crisp cartoon game art, strong readable silhouette, dark brown-black background, high contrast, restrained painterly detail, centered close-up, full bleed square, no text, no letters, no UI frame, no watermark. Designed to remain clear at 64 pixels. This icon belongs to a coherent existing set for a cartoon fly bullet-hell game. Palette: golden yellow and white electricity, blue fly body, subtle cyan wing highlights. Create exactly one icon, not a contact sheet.

| Asset | Subject |
| --- | --- |
| [capacitor.png](../frontend/public/assets/skills/capacitor.png) | A close-up blue cartoon fly thorax acting as an electrical capacitor, two bright gold charge cells on its abdomen, compact yellow-white lightning sparks around it, pale cyan wings. |
| [blink.png](../frontend/public/assets/skills/blink.png) | A blue cartoon fly instantly teleporting between two compact gold-white electric rings, a fading fly silhouette at the left and a solid fly arriving at the right, a short broken lightning streak between them. |
| [overvoltage.png](../frontend/public/assets/skills/overvoltage.png) | A blue cartoon fly with pale cyan wings saturated with blazing yellow-white electricity, a brilliant charged abdomen and a crown of strong golden lightning bolts, powerful sustained electrical overcharge. |

Volt skill animations compose the supplied electric SVG atlas procedurally in the renderer; they are separate from these icons.

Ice combat textures reproduce the supplied ice-shot reference paths and snowflake/particle shapes in a shared canvas atlas; they are separate from these menu/HUD icons. Flight always uses server-configured projectile speed.
