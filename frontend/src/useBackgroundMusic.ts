/// <reference types="vite/client" />

import { useEffect, useRef } from 'react';
import { createMusicPlayer } from './music.mjs';
import type { Room } from './store';

const tracks = Object.values(import.meta.glob<string>([
  '../../music/**/*.[mM][pP]3',
  '../../music/**/*.[oO]{[gG][gGaA],[pP][uU][sS]}',
  '../../music/**/*.[wW]{[aA][vV],[eE][bB][mM]}',
  '../../music/**/*.[fF][lL][aA][cC]',
  '../../music/**/*.{[mM]4[aA],[aA][aA][cC]}',
], { eager: true, query: '?url&no-inline', import: 'default' }));

export function useBackgroundMusic(state: Room['state'] | undefined, volume: number) {
  const player = useRef<ReturnType<typeof createMusicPlayer>>(undefined);
  useEffect(() => {
    if (tracks.length === 0) return;
    const music = createMusicPlayer(new Audio(), tracks, window);
    player.current = music;
    return () => {
      music?.dispose();
      player.current = undefined;
    };
  }, []);
  useEffect(() => { player.current?.setVolume(volume / 100); }, [volume]);
  useEffect(() => {
    player.current?.setActive(state === 'PLAYING');
    if (state === 'DEFEAT') player.current?.rewind();
  }, [state]);
}
