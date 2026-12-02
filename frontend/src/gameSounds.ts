import { createSfxPlayer } from './sfx.mjs';
import { soundCatalog } from './soundCatalog.mjs';
import { createGameSoundEvents } from './gameSoundEvents.mjs';
import type { decodeFrame } from './protocol.mjs';

export const DEFAULT_SOUND_VOLUME = 50;
let player: ReturnType<typeof createSfxPlayer> | undefined;
let events: ReturnType<typeof createGameSoundEvents> | undefined;
let playing = false, volume = DEFAULT_SOUND_VOLUME;

export function mountGameSounds() {
  const audio = createSfxPlayer({ catalog: soundCatalog, activationTarget: window });
  player = audio; events = createGameSoundEvents(audio);
  audio.setVolume(volume / 100);
  void audio.preload();
  const visibility = () => {
    audio.setActive(playing && !document.hidden);
    events?.suspend();
  };
  document.addEventListener('visibilitychange', visibility);
  visibility();
  return () => {
    document.removeEventListener('visibilitychange', visibility);
    audio.dispose();
    if (player === audio) { player = undefined; events = undefined; }
  };
}

export function resetGameSounds(active: boolean) {
  playing = active;
  events?.reset(); player?.reset();
  player?.setActive(active && !document.hidden);
}

export function setSoundVolume(value: number) {
  volume = value;
  player?.setVolume(value / 100);
}

export function receiveGameSounds(frame: ReturnType<typeof decodeFrame>, localId: number, baseline: number, encounter: string) {
  if (player && playing && !document.hidden) events?.receive(frame, localId, baseline, encounter);
}
