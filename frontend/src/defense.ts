import { create } from 'zustand';
import type { MusicState } from './store';

export type Point = { x: number; y: number };
export const BEAM_MS = 190;
export const elements = {
  ELECTRIC: { key: 'Q', name: 'Electricity', color: 0xffd961, path: 'M14 1 3 14h7l-1 9 12-14h-8z' },
  FROST: { key: 'W', name: 'Frost', color: 0xb9f6ff, path: 'M12 1l2 7 6-2-4 6 4 6-6-2-2 7-2-7-6 2 4-6-4-6 6 2z' },
  FIRE: { key: 'E', name: 'Fire', color: 0xff8953, path: 'M10 1c1 6-6 9-6 14a8 8 0 0 0 16 0c0-3-1-6-4-9l-1 5Q15 4 10 1' },
  WATER: { key: 'R', name: 'Water', color: 0x579eff, path: 'M12 1Q4 10 4 14a8 8 0 0 0 16 0Q20 10 12 1' },
};
export type Element = keyof typeof elements;
export const categories = Object.keys(elements) as Element[];
export const flies = {
  VOLT: { name: 'Volt', skin: 'electricfly', element: 'ELECTRIC' },
  CRYO: { name: 'Cryofly', skin: 'cryofly', element: 'FROST' },
  PYROMANCER: { name: 'Pyromancer', skin: 'pyrofly', element: 'FIRE' },
  AQUARIUS: { name: 'Aquarius', skin: 'aquafly', element: 'WATER' },
} as const;
export type FlyClass = keyof typeof flies;
export type Choice = Element | Tower | null;
export type Tower = { id: string; element: Element; label: string; cost: number; range: number; damage: number; reloadTicks: number };
export type DefenseFrame = {
  epoch: number; tick: number;
  actors: (Point & { id: number })[];
  enemies: (Point & { team: number; id: number; route: number; hp: number })[];
  shots: (Point & { team: number; target: number; cell: number; tick: number })[];
};
export type DefenseRoom = {
  music: MusicState | null;
  code: string; host: number; state: 'LOBBY' | 'PLAYING' | 'DEFEAT'; epoch: number;
  wave: number; spawnAt: number; frame: DefenseFrame;
  enemy: { model: 'TIMUR' | 'MENTOR' | 'ALEXANDER' | 'KIRILL'; label: string; element: Element; hp: number } | null;
  rules: { strongAgainst: Record<Element, Element>; columns: number; width: number; height: number; tile: number; paths: Point[][];
    goalHp: number; teamSize: number; cells: Point[]; towers: Tower[] };
  players: { id: number; name: string; team: number; gold: number; flyClass: FlyClass }[];
  areas: { hp: number; towers: { cell: number; type: string }[] }[];
};

export const useDefense = create<{ room: DefenseRoom | null; countdown: number }>(() => ({ room: null, countdown: 0 }));
export const defenseWorld = {
  current: null as DefenseFrame | null, previous: null as DefenseFrame | null, received: 0, joinedAt: 0,
  beams: [] as (DefenseFrame['shots'][number] & { until: number })[],
};

export function receiveDefense(room: DefenseRoom | null) {
  const prior = useDefense.getState().room;
  if (!room || prior?.code !== room.code || prior.epoch !== room.epoch || room.state !== 'PLAYING') {
    defenseWorld.previous = defenseWorld.current = null;
    defenseWorld.joinedAt = room?.frame.tick ?? 0;
    defenseWorld.beams.length = 0;
  }
  useDefense.setState({ room, countdown: 0 });
  if (room) receiveFrame(room.frame);
}

export function receiveFrame(frame: DefenseFrame) {
  const { room, countdown } = useDefense.getState();
  if (!room || room.epoch !== frame.epoch) return;
  const world = defenseWorld;
  if (world.current?.tick !== frame.tick) {
    world.previous = world.current;
    world.received = performance.now();
  }
  world.current = frame;
  const now = performance.now();
  while (world.beams.length && world.beams[0].until <= now) world.beams.shift();
  for (const shot of frame.shots) {
    if (shot.tick <= world.joinedAt) continue;
    if (world.beams.length < room.areas.length * room.rules.cells.length) world.beams.push({ ...shot, until: now + BEAM_MS });
  }
  const seconds = Math.max(0, Math.ceil((room.spawnAt - frame.tick) / 60));
  if (countdown !== seconds) useDefense.setState({ countdown: seconds });
}
