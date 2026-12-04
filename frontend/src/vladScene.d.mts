import type { CameraCue } from './arenaGeometry.mjs';
import type { VladFrame, Room } from './store';
export function vladCameraCue(cue: CameraCue, state: VladFrame | null, bossX: number, bossY: number,
  tick: number, extrapolate: number, settings: Room['settings']): boolean;
