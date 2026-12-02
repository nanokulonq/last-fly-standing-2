import { createSfxPlayer, enqueueDamageFrame } from './sfx.mjs';
import type { decodeFrame } from './protocol.mjs';

const root = '/assets/sfx/';
const timur = Array.from({ length: 6 }, (_, index) => `${root}timur-hurt-${index + 1}.wav`);
// Separate banks allow unique Bruno/Kirill recordings later, sharing buffers/downloads for now.
const samples = { player: [`${root}player-hurt-1.wav`], boss0: timur, boss1: [...timur], boss2: [...timur] };
let player: ReturnType<typeof createSfxPlayer> | undefined;
let playing = false;

export function mountDamageSounds() {
  const audio = createSfxPlayer({ samples, activationTarget: window });
  player = audio;
  audio.setActive(playing);
  void audio.preload();
  const visibility = () => { audio.setActive(playing && !document.hidden); };
  document.addEventListener('visibilitychange', visibility);
  visibility();
  return () => {
    document.removeEventListener('visibilitychange', visibility);
    audio.dispose();
    if (player === audio) player = undefined;
  };
}

export function resetDamageSounds(active: boolean) {
  playing = active;
  player?.reset();
  player?.setActive(active && !document.hidden);
}

export function setSoundVolume(volume: number) {
  player?.setVolume(volume / 100);
}

export function receiveDamageSounds(frame: ReturnType<typeof decodeFrame>, localId: number, baseline: number) {
  if (player && playing) enqueueDamageFrame(player, frame, localId, baseline);
}
