# Sound samples

The WAV assets come from user-supplied recordings. Prepared files trim outer silence and downmix to mono at 44.1 kHz/16-bit PCM. One-shots use short edge fades; the laser uses a short crossfade across its loop seam. Game playback uses only these prepared assets; original MP3 files are not required.

The mastering baseline is -16 LUFS integrated (within 0.1 LU) with a maximum true peak of -1 dBTP, measured with FFmpeg's BS.1770 loudness filter. Player shot files (`shot-*.wav`) additionally use a baked-in linear gain of 0.35: their amplitude is 65% lower than the baseline and their shipped level is approximately -25.1 LUFS. Other samples retain the baseline level. Clips shorter than the 400 ms measurement window are zero-padded to that window for measurement only; the stored files retain their original duration. Gain adjustment preserves dynamics where possible; samples that would exceed the peak ceiling use a limiter at 192 kHz before returning to 44.1 kHz. These are per-file levels before the catalog gains, spatial attenuation and simultaneous playback are applied.

Before processing, copy every audio file recursively into the ignored root `sounds_backup/` directory, retaining paths relative to this directory. Keep existing backups intact. Recheck loudness and true peak on the final PCM files and preserve sample rate, channel count and frame count, including the laser loop length. Local backups and measurement reports are not game assets and must not be committed.

| Files | Source and use |
| --- | --- |
| `player-hurt-1.wav` | Single player hurt recording. |
| `timur-hurt-1.wav` through `timur-hurt-6.wav` | Six variants split at the original recording's silent gaps; also used by Kirill. |
| `bruno-hurt.wav` | Unique Bruno hurt recording. |
| `mentor-hurt-1.wav` through `mentor-hurt-6.wav` | Independent unchanged copies of Timur's six hurt variants, reserved for later Mentor-specific replacements. |
| `shot-default.wav` | Shared Ace/Broodmother/Symbiote shot. |
| `shot-ice-1.wav` through `shot-ice-4.wav` | Four frozen-shot recordings. |
| `shot-volt-1.wav` through `shot-volt-4.wav` | Four electric-shot recordings; also used by empowered Volt shots. |
| `bruno-laser.wav` | Sustained, looping twin-laser audio. |
| `timur-tongue.wav` | One-shot tongue extension audio. |

Register files and playback policy in [soundCatalog.mjs](../../../src/soundCatalog.mjs). Shared URLs are downloaded and decoded once. Connect gameplay triggers in [gameSoundEvents.mjs](../../../src/gameSoundEvents.mjs); adding a bank requires no audio-engine changes. Playback, spatial mixing, bounds and lifecycle belong to [the audio specification](../../../../specs/ui.md#sound-effects).
