import { ARENA_WIDTH, ARENA_HEIGHT } from './arenaGeometry.mjs';

/** Arrival staging margins match VladGoths; keep all three arrivals in one shot. */
export function vladCameraCue(cue, state, bossX, bossY, tick, extrapolate, settings) {
  if (!state || state.phase !== 1 && state.phase !== 3 && state.phase !== 5) return false;
  const arrival = state.phase === 3;
  cue.key = `vlad-scene-${state.phase}`;
  cue.age = (tick - state.started) / 60 + extrapolate;
  cue.duration = state.phase === 1 ? settings.vladTransformationDuration
    : arrival ? settings.vladGothArrivalDuration : settings.vladFinaleDuration;
  cue.x = arrival ? Math.max(860, Math.min(ARENA_WIDTH - 860, bossX)) : bossX;
  cue.y = arrival ? Math.max(440, Math.min(ARENA_HEIGHT - 440, bossY)) : bossY;
  cue.hold = false;
  return true;
}
