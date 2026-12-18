import { create } from 'zustand';
import type { MusicState } from './store';
import { getLanguage } from './i18n.mjs';

export type Point = { x: number; y: number };
export const PROJECTILE_MS = 240;
export const FLOOD_MS = 480;
export const BOUNTY_MS = 1150;
const amountFormats = {
  ru: new Intl.NumberFormat('ru', { maximumFractionDigits: 2 }),
  en: new Intl.NumberFormat('en', { maximumFractionDigits: 2 }),
};
export const formatAmount = (value: number) => amountFormats[getLanguage()].format(value);
export const elements = {
  ELECTRIC: { key: 'Q', name: 'Electricity', color: 0xffd961, path: 'M14 1 3 14h7l-1 9 12-14h-8z' },
  FROST: { key: 'W', name: 'Frost', color: 0xb9f6ff, path: 'M12 1l2 7 6-2-4 6 4 6-6-2-2 7-2-7-6 2 4-6-4-6 6 2z' },
  FIRE: { key: 'E', name: 'Fire', color: 0xff8953, path: 'M10 1c1 6-6 9-6 14a8 8 0 0 0 16 0c0-3-1-6-4-9l-1 5Q15 4 10 1' },
  WATER: { key: 'R', name: 'Water', color: 0x579eff, path: 'M12 1Q4 10 4 14a8 8 0 0 0 16 0Q20 10 12 1' },
};
export type Element = keyof typeof elements;
export const categories = Object.keys(elements) as Element[];
export const enemyElements = {
  ...elements,
  NONE: { name: 'No element', color: 0xe1e6e8 },
};
export const flies = {
  VOLT: { name: 'Volt', skin: 'electricfly', element: 'ELECTRIC' },
  CRYO: { name: 'Cryofly', skin: 'cryofly', element: 'FROST' },
  PYROMANCER: { name: 'Pyromancer', skin: 'pyrofly', element: 'FIRE' },
  AQUARIUS: { name: 'Aquarius', skin: 'aquafly', element: 'WATER' },
} as const;
export type FlyClass = keyof typeof flies;
export const orbKeys = ['Z', 'X', 'C'];
export const elementals = {
  FIRE: { model: 'RAGING_VLAD', label: 'Raging Vlad', element: 'FIRE',
    skill: 'Becomes invulnerable for 3s after each 10s cooldown.' },
  ELECTRIC: { model: 'BRUNO', label: 'Bruno', element: 'ELECTRIC',
    skill: 'Every 10s, eye lasers disable the nearest tower for 3s.' },
  FROST: { model: 'ALEXANDER', label: 'Frostbitten Alexander', element: 'FROST',
    skill: 'Halves tower attack speed within 480 units.' },
  WATER: { model: 'TIMUR', label: 'Timur the Water Carrier', element: 'WATER',
    skill: 'Every 10s, a wave doubles movement speed for 3s.' },
} as const;
export type EnemyArt = EnemyType | typeof elementals[Element];
export const dualTowers = {
  THERMAL: { name: 'Thermal Shock', other: 'FIRE' },
  SUPERCONDUCTOR: { name: 'Superconductor', other: 'FROST' },
  TIDE: { name: 'Ice Tide', other: 'WATER' },
  PLASMA: { name: 'Plasma Reactor', other: 'FIRE' },
  STORM: { name: 'Thunderstorm', other: 'ELECTRIC' },
  STEAM: { name: 'Steam Reactor', other: 'WATER' },
} as const;
export type Dual = keyof typeof dualTowers;
export const dualIds = Object.keys(dualTowers) as Dual[];
export const purchaseKeys = ['Q', 'W', 'D', 'F'];

export function catalog(towers: Tower[], category: Element) {
  return towers.filter(t => t.element === category || t.dual && dualTowers[t.dual].other === category);
}

export function missingElement(tower: Tower, unlocked: Element[]) {
  if (!unlocked.includes(tower.element)) return tower.element;
  const other = tower.dual && dualTowers[tower.dual].other;
  return other && !unlocked.includes(other) ? other : null;
}

export function overlapsThermal(room: DefenseRoom, team: number, cell: number, range: number) {
  const { cells, balance } = room.rules;
  const p = cells[cell];
  return room.areas[team].towers.some(b => {
    if (b.cell === cell || b.type !== 'THERMAL') return false;
    const q = cells[b.cell];
    return Math.hypot(p.x - q.x, p.y - q.y) <= range + balance.dual.THERMAL[b.level - 1].range;
  });
}

export type Choice = Element | Tower | number | null;
type Tier = { damage: number; cost: number; range: number; attacksPerSecond: number };
type SkillLevel = Tier & { effectRadius: number };
export type DualLevel = SkillLevel & { skillDamage: number; burnDamage: number };
export type DefenseBalance = {
  dual: Record<Dual, DualLevel[]>;
  enemyHp: number; enemyHpMultiplier: number; interestSeconds: number; burnSeconds: number; floodPercent: number; bouncePercent: number;
  orbCosts: number[];
  elementals: Record<Element, { speed: number; damage: number; hpMultiplier: number }>;
  fire: (Tier & { burnDamage: number; burnRadius: number })[];
  water: SkillLevel[]; electric: SkillLevel[]; frost: SkillLevel[];
};
export type TowerLevel = DefenseBalance['fire'][number] | SkillLevel | DualLevel;
export const towerKeys = { FIRE: 'fire', WATER: 'water', ELECTRIC: 'electric', FROST: 'frost' } as const;
export const towerArt = (id: Element | Dual, level: number) => '/assets/td/' + id.toLowerCase() + '-' + level + '.svg';
export const levelsFor = (balance: DefenseBalance, tower: Tower): TowerLevel[] =>
  tower.dual ? balance.dual[tower.dual] : balance[towerKeys[tower.element]];
export type WaveDefinition = {
  enemyType: EnemyType['model']; element: EnemyType['element'];
  countPerDoor: number; speed: number; spawnIntervalSeconds: number;
};
type SavedDefense = { balance: DefenseBalance; waves: WaveDefinition[] };
export const useBalance = create<{ saved: SavedDefense | null; pending: boolean; failed: boolean }>(
  () => ({ saved: null, pending: false, failed: false }));
export type Tower = { dual?: Dual; id: string; element: Element; label: string; cost: number; range: number; damage: number; reloadTicks: number };
type Zone = Point & { type: Dual; team: number; id: number; radius: number; until: number };
export type DefenseFrame = {
  zones?: Zone[];
  epoch: number; tick: number;
  actors: (Point & { id: number })[];
  enemies: (Point & { team: number; id: number; wave: number; route: number; hp: number; burning?: boolean; slowed?: boolean; stunned?: boolean;
    summon?: { owner: number; element: Element; maxHp: number }; laserCell?: number;
    small?: boolean; atGoal?: boolean; reviveAt?: number; invulnerable?: boolean; driving?: boolean; rewind?: Point & { tick: number } })[];
  shots: (Point & { team: number; target: number; cell: number; tick: number; bounty?: number;
    hot?: boolean; burst?: number; links?: (Point & { target: number })[]; floodRadius?: number; healRadius?: number })[];
};
type EnemyType = { model: 'TIMUR' | 'MENTOR' | 'ALEXANDER' | 'KIRILL' | 'VLAD' | 'DIMA' | 'ANDREY' | 'YARIK' | 'GOTH' | 'ARTHUR' | 'NIKON';
  label: string; element: keyof typeof enemyElements; hp: number };
export type DefenseRoom = {
  music: MusicState | null;
  code: string; host: number; state: 'LOBBY' | 'PLAYING' | 'DEFEAT'; epoch: number; training: boolean;
  wave: number; waveSize: number; spawnAt: number; waveEndsAt: number; fishGold: number; frame: DefenseFrame;
  enemy: EnemyType | null;
  enemyTypes: Record<number, EnemyType>;
  rules: { strongAgainst: Record<Element, Element>; columns: number; width: number; height: number; tile: number; paths: Point[][];
    goalHp: number; teamSize: number; interestTicks: number; interestPercent: number; cells: Point[]; towers: Tower[]; balance: DefenseBalance };
  players: { id: number; name: string; team: number; gold: number; interest: number; flyClass: FlyClass; charges: number;
    orbPurchases: number; unlocked: Element[]; summoned: Element[]; inventory: (Element | null)[] }[];
  areas: { hp: number; kills: number; waveGold: number; towers: { cell: number; type: string; level: number; owner: number; refund: number;
    targeting?: 'FIRST';
    disabledUntil?: number; weakness?: { stacks: number; factor: number; until: number } }[] }[];
};

/** A server-rolled sweep. Speeds are bar widths per second, one per segment; the needle starts at the left. */
export type FishingOffer = { epoch: number; attempt: number; biteMs: number; zone: number; width: number; segmentMs: number; speeds: number[] };
export type FishingResult = { attempt: number; caught: boolean; gold: number };
export const useFishing = create<{ offer: FishingOffer | null; received: number; result: FishingResult | null; pending: boolean }>(
  () => ({ offer: null, received: 0, result: null, pending: false }));
export const fishingDuration = (offer: FishingOffer) => offer.speeds.length * offer.segmentMs;
/** Mirrors DefenseFishing.Attempt.position on the server. */
export function fishPosition(offer: FishingOffer, ms: number) {
  let travelled = 0;
  for (let i = 0; i < offer.speeds.length && ms > 0; i++) {
    const span = Math.min(ms, offer.segmentMs);
    travelled += offer.speeds[i] * span / 1000;
    ms -= span;
  }
  const phase = travelled % 2;
  return phase <= 1 ? phase : 2 - phase;
}
// To the right of the exit door on the ward wall, in team-local units.
export const fishingSpot = (rules: DefenseRoom['rules']) =>
  ({ x: rules.width * 800 / 1400, y: rules.height * 62 / 1123, radius: 84 });

export const shopSpot = (rules: DefenseRoom['rules']) => {
  const spot = fishingSpot(rules);
  return { ...spot, x: rules.width - spot.x };
};

export const useDefense = create<{ room: DefenseRoom | null; countdown: number; interestTick: number }>(
  () => ({ room: null, countdown: 0, interestTick: 0 }));
export const defenseWorld = {
  current: null as DefenseFrame | null, previous: null as DefenseFrame | null, received: 0, joinedAt: 0,
  zones: new Map<number, Zone>(),
  beams: [] as (DefenseFrame['shots'][number] & { started: number })[],
  pulses: [] as (Point & { team: number; radius: number; until: number; healing: boolean })[],
  bounties: [] as (Point & { team: number; label: string; until: number })[],
};

export function receiveDefense(room: DefenseRoom | null) {
  const prior = useDefense.getState().room;
  if (!room || prior?.code !== room.code || room.state === 'PLAYING' && prior?.state !== 'PLAYING')
    useBalance.setState({ saved: null, pending: false, failed: false });
  if (!room || prior?.code !== room.code || prior.epoch !== room.epoch || room.state !== 'PLAYING') {
    defenseWorld.previous = defenseWorld.current = null;
    defenseWorld.joinedAt = room?.frame.tick ?? 0;
    defenseWorld.beams.length = 0;
    defenseWorld.pulses.length = 0;
    defenseWorld.bounties.length = 0;
    useFishing.setState({ offer: null, result: null, pending: false });
  }
  defenseWorld.zones.clear();
  useDefense.setState({ room, countdown: 0 });
  if (room) receiveFrame(room.frame);
}

export function receiveFrame(frame: DefenseFrame) {
  const { room, countdown, interestTick } = useDefense.getState();
  if (!room || room.epoch !== frame.epoch) return;
  const world = defenseWorld;
  if (world.current?.tick !== frame.tick) {
    world.previous = world.current;
    world.received = performance.now();
  }
  world.current = frame;
  const now = performance.now();
  while (world.beams.length && world.beams[0].started + PROJECTILE_MS <= now) world.beams.shift();
  while (world.pulses.length && world.pulses[0].until <= now) world.pulses.shift();
  while (world.bounties.length && world.bounties[0].until <= now) world.bounties.shift();
  for (const [id, zone] of world.zones) if (zone.until <= frame.tick) world.zones.delete(id);
  for (const zone of frame.zones ?? []) world.zones.set(zone.id * room.areas.length + zone.team, zone);
  for (const shot of frame.shots) {
    if (shot.tick <= world.joinedAt) continue;
    const radius = shot.floodRadius ?? shot.healRadius;
    if (radius !== undefined && world.pulses.length < room.areas.length * room.rules.cells.length)
      world.pulses.push({ x: shot.x, y: shot.y, team: shot.team, radius, until: now + FLOOD_MS, healing: !!shot.healRadius });
    if ((shot.cell >= 0 || shot.links?.length) && world.beams.length < room.areas.length * room.rules.cells.length)
      world.beams.push({ ...shot, started: now });
    if (shot.bounty && world.bounties.length < room.areas.length * room.waveSize) {
      world.bounties.push({ x: shot.x, y: shot.y, team: shot.team, label: '+' + formatAmount(shot.bounty), until: now + BOUNTY_MS });
    }
  }
  const deadline = room.spawnAt || room.waveEndsAt;
  const seconds = Math.max(0, Math.ceil((deadline - frame.tick) / 60));
  const elapsed = frame.tick % room.rules.interestTicks;
  if (countdown !== seconds || elapsed !== interestTick) useDefense.setState({ countdown: seconds, interestTick: elapsed });
}
