/// <reference types="vite/client" />

import { useEffect } from 'react';
import { startMusic } from './music.mjs';

const tracks = Object.values(import.meta.glob<string>([
  '../../music/**/*.[mM][pP]3',
  '../../music/**/*.[oO]{[gG][gGaA],[pP][uU][sS]}',
  '../../music/**/*.[wW]{[aA][vV],[eE][bB][mM]}',
  '../../music/**/*.[fF][lL][aA][cC]',
  '../../music/**/*.{[mM]4[aA],[aA][aA][cC]}',
], { eager: true, query: '?url&no-inline', import: 'default' }));

export function useBackgroundMusic() {
  useEffect(() => {
    if (tracks.length === 0) return;
    const audio = new Audio();
    audio.volume = .35;
    return startMusic(audio, tracks, window);
  }, []);
}
