# Sound samples

The WAV assets come from user-supplied recordings. Prepared files trim outer silence and downmix to mono at 44.1 kHz/16-bit PCM. One-shots use short edge fades; the laser uses a short crossfade across its loop seam. Game playback uses only these prepared assets; original MP3 files are not required.

| Files | Source and use |
| --- | --- |
| `player-hurt-1.wav` | Single player hurt recording. |
| `timur-hurt-1.wav` through `timur-hurt-6.wav` | Six variants split at the original recording's silent gaps; also used by Kirill. |
| `bruno-hurt.wav` | Unique Bruno hurt recording. |
| `shot-default.wav` | Shared Ace/Broodmother shot. |
| `shot-ice-1.wav` through `shot-ice-4.wav` | Four frozen-shot recordings. |
| `shot-volt-1.wav` through `shot-volt-4.wav` | Four electric-shot recordings; also used by empowered Volt shots. |
| `bruno-laser.wav` | Sustained, looping twin-laser audio. |
| `timur-tongue.wav` | One-shot tongue extension audio. |

Register files and playback policy in [soundCatalog.mjs](../../../src/soundCatalog.mjs). Shared URLs are downloaded and decoded once. Connect gameplay triggers in [gameSoundEvents.mjs](../../../src/gameSoundEvents.mjs); adding a bank requires no audio-engine changes. Playback, spatial mixing, bounds and lifecycle belong to [the audio specification](../../../../specs/ui.md#sound-effects).
