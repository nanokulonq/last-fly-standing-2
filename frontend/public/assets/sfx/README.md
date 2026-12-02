# Damage samples

The user-supplied [player recording](../../../../player_hurt.mp3) contains one hurt sound. The [Timur recording](../../../../timur_hurt.mp3) contains six hurt variants separated by silence. The runtime WAV files trim those pauses, downmix to mono at 44.1 kHz/16-bit PCM and use short edge fades to avoid clicks. Original recordings are preserved unchanged.

`player-hurt-1.wav` is the player bank; `timur-hurt-1.wav` through `timur-hurt-6.wav` are the Timur variants. Bruno and Kirill currently share these same files through separate banks in [damageSounds.ts](../../../src/damageSounds.ts). Replace those bank URLs when unique recordings are available; no duplicate download or decode is needed for shared URLs.

Playback, spatial mixing, bounds and lifecycle belong to [the audio specification](../../../../specs/ui.md#damage-sounds).
