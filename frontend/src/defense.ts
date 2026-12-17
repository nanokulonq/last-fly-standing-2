import { create } from 'zustand';

export type Point = { x: number; y: number };
export const BEAM_MS = 190;
export type Tower = { id: string; label: string; cost: number; range: number; damage: number; reloadTicks: number };
export type DefenseFrame = {
  epoch: number; tick: number;
  actors: (Point & { id: number })[];
  enemies: (Point & { team: number; route: number; type: string; hp: number; maxHp: number })[];
  shots: (Point & { team: number; route: number; cell: number; tick: number })[];
};
export type DefenseRoom = {
  code: string; host: number; state: 'LOBBY' | 'PLAYING' | 'DEFEAT'; epoch: number;
  wave: number; spawnAt: number; frame: DefenseFrame;
  rules: { columns: number; width: number; height: number; tile: number; paths: Point[][];
    goalHp: number; teamSize: number; cells: Point[]; towers: Tower[] };
  players: { id: number; name: string; team: number; gold: number; skin: number }[];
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
