/// <reference types="vite/client" />

import { useEffect, useRef } from 'react';
import { createMusicPlayer } from './music.mjs';
import type { MusicState } from './store';

const tracks = Object.fromEntries(Object.entries(import.meta.glob<string>([
  '../../music/**/*.[mM][pP]3',
  '../../music/**/*.[oO]{[gG][gGaA],[pP][uU][sS]}',
  '../../music/**/*.[wW]{[aA][vV],[eE][bB][mM]}',
  '../../music/**/*.[fF][lL][aA][cC]',
  '../../music/**/*.{[mM]4[aA],[aA][aA][cC]}',
], { eager: true, query: '?url&no-inline', import: 'default' })).map(([path, url]) => [path.slice('../../music/'.length), url]));

export const DEFAULT_MUSIC_VOLUME = 5;

export function useBackgroundMusic(state: MusicState | null | undefined, volume: number) {
  const player = useRef<ReturnType<typeof createMusicPlayer>>(undefined);
  useEffect(() => {
    if (Object.keys(tracks).length === 0) return;
    const music = createMusicPlayer(new Audio(), tracks, window);
    player.current = music;
    const timer = window.setInterval(music.refresh, 1000);
    document.addEventListener('visibilitychange', music.refresh);
    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', music.refresh);
      music?.dispose();
      player.current = undefined;
    };
  }, []);
  useEffect(() => { player.current?.setVolume(volume / 100); }, [volume]);
  useEffect(() => {
    player.current?.sync(state);
  }, [state]);
}
