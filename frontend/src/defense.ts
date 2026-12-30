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
const affinities = {
  ELECTRIC: { key: 'Q', name: 'Electricity', color: 0xffd961, path: 'M14 1 3 14h7l-1 9 12-14h-8z' },
  FROST: { key: 'W', name: 'Frost', color: 0xb9f6ff, path: 'M12 1l2 7 6-2-4 6 4 6-6-2-2 7-2-7-6 2 4-6-4-6 6 2z' },
  FIRE: { key: 'E', name: 'Fire', color: 0xff8953, path: 'M10 1c1 6-6 9-6 14a8 8 0 0 0 16 0c0-3-1-6-4-9l-1 5Q15 4 10 1' },
  WATER: { key: 'R', name: 'Water', color: 0x579eff, path: 'M12 1Q4 10 4 14a8 8 0 0 0 16 0Q20 10 12 1' },
};
export const elements = {
  ...affinities,
  PHYSICAL: { key: 'T', name: 'Physical', color: 0xffbe64, path: 'M6 17V8L10 2H14L18 8V17ZM5 19H19V22H5Z' },
  NEUTRAL: { key: 'Y', name: 'Neutral', color: 0xbceb59, path: 'M8 2h8v3h-1v5l6 9q1 3-2 3H5q-3 0-2-3l6-9V5H8ZM11 5v6l-3 5q2-2 5 0l3-1-3-4V5Z' },
};
export type Affinity = keyof typeof affinities;
export type Element = keyof typeof elements;
export const categories = Object.keys(elements) as Element[];
export const enemyElements = {
  ...affinities,
  NONE: { name: 'No element', color: 0xe1e6e8 },
};
export const flies = {
  VOLT: { name: 'Volt', skin: 'electricfly', element: 'ELECTRIC' },
  CRYO: { name: 'Cryofly', skin: 'cryofly', element: 'FROST' },
  PYROMANCER: { name: 'Pyromancer', skin: 'pyrofly', element: 'FIRE' },
  AQUARIUS: { name: 'Aquarius', skin: 'aquafly', element: 'WATER' },
  ENGINEER: { name: 'Engineer', skin: 'engineerfly', element: 'PHYSICAL' },
  ALCHEMIST: { name: 'Alchemist', skin: 'alchemistfly', element: 'NEUTRAL' },
} as const;
export type FlyClass = keyof typeof flies;
export const itemKeys = ['Z', 'X', 'C'];
export const rewards = ['HONEY', 'TORPEDO', 'INJECTION', 'ORDER', 'HANDS', 'COIN', 'MEDAL', 'ROD', 'DEPOSITS',
  'LOGIC', 'KEYCLOAK', 'STELE', 'GEYSERBEAM', 'CIGAR', 'WRENCH', 'EXCHANGE', 'PLATING', 'ROADMAP'] as const;
export type Reward = typeof rewards[number];
export type Item = Element | Reward;
/** The wrench picks its tower first, then a free cell. */
export type ItemAim = { slot: number; item: Item; from?: { cell: number; level: number } };
export const isOrb = (item: Item): item is Element => item in elementals;
export const itemArt = (item: Item) => '/assets/td/items/' + item.toLowerCase() + '.svg';
export const passive = (item: Item) => ['COIN', 'MEDAL', 'ROD', 'DEPOSITS', 'PLATING', 'ROADMAP'].includes(item);
export const untargeted = (item: Item) => ['KEYCLOAK', 'CIGAR', 'EXCHANGE'].includes(item);
export const towerPrice = (price: number, discount: number) => Math.round(price * (100 - discount) / 100 + 1e-9);
export type ItemCast = Point & { item: 'HONEY' | 'TORPEDO' | 'GEYSERBEAM'; owner: number; fromX: number; fromY: number;
  radius: number; start: number; impact: number; until: number };
export const elementals = {
  FIRE: { model: 'RAGING_VLAD', label: 'Raging Vlad', element: 'FIRE',
    skill: 'After a 10s cooldown, gains a 3s shield if damaged in the last second. Otherwise waits for the next hit.',
    extra: 'Every 10s, plants two giant swords beside random towers without one. A sword stops shots toward its side and breaks after 10 shots from any towers. Puddles do not harm it.' },
  ELECTRIC: { model: 'BRUNO', label: 'Bruno', element: 'ELECTRIC',
    skill: 'Every 10s, eye lasers disable the nearest tower for 3s.' },
  FROST: { model: 'ALEXANDER', label: 'Frostbitten Alexander', element: 'FROST',
    skill: 'Halves tower attack speed within 480 units.',
    extra: 'Every 8s, opens a time portal on the road ahead for 6s. Ordinary enemies killed within 200 units of its center return as copies with 40% HP when it closes. Copies give no gold.' },
  WATER: { model: 'TIMUR', label: 'Timur the Water Carrier', element: 'WATER',
    skill: 'Every 10s, a wave doubles movement speed for 3s.',
    extra: 'Every 7s, sends a huge wave along the route for 3s. It carries ordinary enemies toward the exit at a speed of 500. They can still be damaged.' },
  PHYSICAL: { model: 'COMBINE', label: 'Gomselmash Combine', element: 'PHYSICAL',
    skill: 'Armor · Each projectile or effect deals at most {0}% of max HP per tick.' },
  NEUTRAL: { model: 'MENTOR', label: 'Greedy Mentor', element: 'NEUTRAL' },
} as const;
export const bossElements = Object.keys(elementals) as Element[];
export type EnemyArt = EnemyType | typeof elementals[Element];
export const comboTowers = {
  THERMAL: { name: 'Thermal Shock', others: ['FIRE'] },
  SUPERCONDUCTOR: { name: 'Superconductor', others: ['FROST'] },
  TIDE: { name: 'Ice Tide', others: ['WATER'] },
  PLASMA: { name: 'Plasma Reactor', others: ['FIRE'] },
  STORM: { name: 'Thunderstorm', others: ['ELECTRIC'] },
  STEAM: { name: 'Steam Reactor', others: ['WATER'] },
  FLAMETHROWER: { name: 'Flamethrower', others: ['PHYSICAL'] },
  CRYOCANNON: { name: 'Cryocannon', others: ['FROST'] },
  RAILGUN: { name: 'Railgun', others: ['ELECTRIC'] },
  HYDROCANNON: { name: 'Hydrocannon', others: ['PHYSICAL'] },
  CRUCIBLE: { name: 'Golden Crucible', others: ['NEUTRAL'] },
  STATUE: { name: 'Golden Statue', others: ['NEUTRAL'] },
  ELECTROLYSIS: { name: 'Electrolysis', others: ['NEUTRAL'] },
  ACID: { name: 'Acid Bath', others: ['WATER'] },
  MINT: { name: 'Mint', others: ['NEUTRAL'] },
  INSTABILITY: { name: 'Instability Reactor', others: ['FROST', 'FIRE'] },
  CYCLONE: { name: 'Eye of the Storm', others: ['WATER', 'ELECTRIC'] },
  GEYSER: { name: 'Obsidian Geyser', others: ['FROST', 'WATER'] },
  ION: { name: 'Ion Storm', others: ['FIRE', 'ELECTRIC'] },
  SYNTHESIZER: { name: 'Elemental Synthesizer', others: ['ELECTRIC', 'WATER', 'FIRE'] },
} as const;
export type Combo = keyof typeof comboTowers;
export type Triple = { [K in Combo]: typeof comboTowers[K]['others']['length'] extends 2 ? K : never }[Combo];
type Dual = Exclude<Combo, Triple | 'SYNTHESIZER'>;
export const comboIds = Object.keys(comboTowers) as Combo[];
export const purchaseKeys = ['Q', 'W', 'D', 'F', 'B', 'J', 'A', 'S', 'G', 'H'];

export function comboId(tower: Tower): Combo | undefined {
  return tower.id === 'SYNTHESIZER' ? 'SYNTHESIZER' : tower.dual ?? tower.triple;
}

export function requiredElements(tower: Tower): Element[] {
  const combo = comboId(tower);
  return combo ? [tower.element, ...comboTowers[combo].others] : [tower.element];
}

export function catalog(towers: Tower[], category: Element) {
  return towers.filter(t => requiredElements(t).includes(category));
}

export function missingElement(tower: Tower, unlocked: Element[]) {
  return requiredElements(tower).find(e => !unlocked.includes(e));
}

/** A tower being moved ignores its own old cell. */
export type Placement = Tower & { from?: number };

export function overlapsThermal(room: DefenseRoom, team: number, cell: number, range: number, from?: number) {
  const { cells, balance } = room.rules;
  const p = cells[cell];
  return room.areas[team].towers.some(b => {
    if (b.cell === cell || b.cell === from || b.type !== 'THERMAL') return false;
    const q = cells[b.cell];
    return Math.hypot(p.x - q.x, p.y - q.y) <= range + balance.dual.THERMAL[b.level - 1].range;
  });
}

export type Inspection = { team: number; cell: number };
export type Choice = Element | Tower | Inspection | null;
export function isInspection(choice: Choice): choice is Inspection {
  return choice !== null && typeof choice === 'object' && 'cell' in choice;
}
type Tier = { damage: number; cost: number; range: number; attacksPerSecond: number };
type SkillLevel = Tier & { effectRadius: number };
export type ComboLevel = SkillLevel & { skillDamage: number; burnDamage: number };
export type DefenseBalance = {
  items: { honeyCooldown: number; honeyDuration: number; honeyRadius: number; honeySpeed: number;
    honeySlow: number; honeyVulnerability: number; coinMultiplier: number; medalSeconds: number;
    medalCap: number; rodChance: number; torpedoCooldown: number; torpedoRadius: number; torpedoSpeed: number;
    torpedoDamage: number; injectionCooldown: number; injectionDuration: number; injectionMultiplier: number; discount: number;
    logicCooldown: number; logicDuration: number; logicMultiplier: number; logicChance: number;
    keycloakCooldown: number; keycloakDuration: number; steleCooldown: number; steleHp: number;
    roadmapHp: number; roadmapMultiplier: number; exchangeDuration: number; platingInterval: number; platingHp: number;
    cigarCooldown: number; cigarDuration: number; cigarSlow: number; wrenchCooldown: number;
    geyserbeamCooldown: number; geyserbeamDuration: number; geyserbeamRadius: number };
  neutral: Tier[];
  alchemyGold: Record<'neutral' | 'crucible' | 'statue' | 'electrolysis' | 'mint', number[]>;
  physical: (Tier & { critChance: number; critPercent: number })[];
  synthesizer: (ComboLevel & { auraRadius: number; bonusPercent: number })[];
  triple: Record<Triple, ComboLevel[]>;
  mintPool: { intervalSeconds: number; durationSeconds: number };
  engineerSkills: { napalmPercent: number[]; napalmMaxStacks: number; napalmSeconds: number; pushDistance: number };
  tripleSkills: { cycloneMaxRate: number; ionBonusPercent: number; ionMaxStacks: number; ionPulseTicks: number };
  dual: Record<Dual, ComboLevel[]>;
  enemyHp: number; enemyHpMultiplier: number; enemyGold: number; interestSeconds: number; burnSeconds: number; floodPercent: number; bouncePercent: number;
  orbCosts: number[];
  elementals: Record<Element, { speed: number; damage: number; hpMultiplier: number }>;
  mentorSkills: { hits: number; resistancePercent: number; capPercent: number; resistanceSeconds: number;
    pulseRadius: number; disableSeconds: number; cooldownSeconds: number; jumpTiles: number; revivePercent: number };
  armorPercent: number;
  fire: (Tier & { burnDamage: number; burnRadius: number })[];
  water: SkillLevel[]; electric: SkillLevel[]; frost: SkillLevel[];
};
export type GunLevel = DefenseBalance['physical'][number];
export type TowerLevel = Tier | GunLevel | DefenseBalance['synthesizer'][number] | DefenseBalance['fire'][number] | SkillLevel | ComboLevel;
export const towerKeys = { FIRE: 'fire', WATER: 'water', ELECTRIC: 'electric', FROST: 'frost', PHYSICAL: 'physical', NEUTRAL: 'neutral' } as const;
export function goldRates(balance: DefenseBalance, tower: Element | Combo): number[] | undefined {
  const key = tower.toLowerCase();
  if (key in balance.alchemyGold) return balance.alchemyGold[key as keyof DefenseBalance['alchemyGold']];
}
export const towerArt = (id: Element | Combo, level: number) => '/assets/td/' + id.toLowerCase() + '-' + level + '.svg';
export const comboLevels = (balance: DefenseBalance, combo: Combo) =>
  combo === 'SYNTHESIZER' ? balance.synthesizer :
  combo in balance.dual ? balance.dual[combo as Dual] : balance.triple[combo as Triple];
export function levelsFor(balance: DefenseBalance, tower: Tower): TowerLevel[] {
  const combo = comboId(tower);
  return combo ? comboLevels(balance, combo) : balance[towerKeys[tower.element]];
}
export const enemyModels: Record<WaveDefinition['enemyType'], string> = {
  ANDREY: 'Andrey', MENTOR: 'Mentor', ALEXANDER: 'Alexander', KIRILL: 'Kirill', VLAD: 'Vlad Levchik',
  DIMA: 'Dima', TIMUR: 'Timur', YARIK: 'Yarik', GOTH: 'Goth girl', ARTHUR: 'Arthur', NIKON: 'Nikon',
  VADIM_UA: 'Vadim UA', RITA: 'Rita the Chicken', NIKON_CHEPUKH: 'Nikon Chepukh', ILYA: 'Convict Ilya',
  NSVI_ZHABYCH: 'NSVI Zhabych',
};

export type EnemyGroup = {
  enemyType: EnemyType['model']; element: EnemyType['element'];
  countPerDoor: number; speed: number; spawnIntervalSeconds: number; hpMultiplier: number; goldMultiplier: number;
};
export type WaveDefinition = EnemyGroup & { boss: boolean; mutation?: boolean; additionalEnemies?: EnemyGroup[] };
export const enemyKey = (wave: number, group = 0) => group ? `${wave}:${group}` : wave;
type SavedDefense = { balance: DefenseBalance; waves: WaveDefinition[] };
export const useBalance = create<{ saved: SavedDefense | null; pending: boolean; failed: boolean }>(
  () => ({ saved: null, pending: false, failed: false }));
export type Tower = { triple?: Triple; dual?: Dual; id: string; element: Element; label: string; cost: number; range: number; damage: number; reloadTicks: number };
type Zone = Point & { type: Combo; stacks?: number; previous?: Point; team: number; id: number; radius: number; until: number };
export type DefenseFrame = {
  jets?: { team: number; cell: number; direction: number; heat: number; cooling: number }[];
  zones?: Zone[];
  surges?: (Point & { team: number; id: number; direction: number; radius: number; until: number })[];
  epoch: number; tick: number;
  actors: (Point & { id: number })[];
  enemies: (Point & { team: number; id: number; wave: number; group?: number; route: number; hp: number; burning?: boolean; napalm?: number; obsidian?: boolean; marked?: 1 | 2; golden?: boolean; gilding?: number; corrosion?: number; slowed?: boolean; frozen?: boolean; stunned?: boolean;
    summon?: { owner: number; element: Element; maxHp: number }; laserCell?: number; resistance?: Partial<Record<Affinity, number>>;
    general?: boolean; phased?: boolean; maxHp?: number; barrier?: number; bond?: number; linkUntil?: number;
    unit?: 'DRONE' | 'EGG' | 'MINI'; small?: boolean; atGoal?: boolean; reviveAt?: number; invulnerable?: boolean;
    driving?: boolean; scared?: boolean; bottleUntil?: number; screamUntil?: number; knives?: number; ghostUntil?: number; echo?: boolean; rewind?: Point & { tick: number } })[];
  shots: (Point & { team: number; target: number; cell: number; tick: number; bounty?: number; logic?: number;
    critical?: boolean; phase?: Element; shardRadius?: number; stage?: number; hot?: boolean; burst?: number; links?: (Point & { target: number })[]; floodRadius?: number; healRadius?: number })[];
};
type EnemyType = { model: 'TIMUR' | 'MENTOR' | 'ALEXANDER' | 'KIRILL' | 'VLAD' | 'DIMA' | 'ANDREY' | 'YARIK' | 'GOTH' | 'ARTHUR' | 'NIKON' | 'VADIM_UA' | 'RITA' | 'NIKON_CHEPUKH' | 'ILYA' | 'NSVI_ZHABYCH';
  label: string; element: keyof typeof enemyElements; hp: number };
export type DefenseRoom = {
  music: MusicState | null;
  code: string; host: number; state: 'LOBBY' | 'PLAYING' | 'DEFEAT'; epoch: number; training: boolean;
  mutation?: import('./DefenseMutations').Mutation; nextMutation?: import('./DefenseMutations').Mutation;
  bossWave: boolean; wave: number; waveSize: number; spawnAt: number; waveEndsAt: number; fishGold: number; frame: DefenseFrame;
  enemy: EnemyType | null;
  additionalGroups?: number;
  enemyTypes: Record<string, EnemyType>;
  matchResults?: { id: number; name: string; team: number; damageDealt: number; goldEarned: number;
    catches: number; fishingChances: number }[];
  rules: { strongAgainst: Record<Affinity, Affinity>; columns: number; width: number; height: number; tile: number; paths: Point[][];
    goalHp: number; teamSize: number; steleLimit: number; interestTicks: number; interestPercent: number; cells: Point[]; towers: Tower[]; balance: DefenseBalance };
  players: { id: number; name: string; online: boolean; team: number; gold: number; interest: number; flyClass: FlyClass; charges: number;
    orbPurchases: number; unlocked: Element[]; summoned: Element[]; inventory: (Item | null)[];
    interestStart: number; interestTicks: number; interestPercent: number; discount: number;
    locked?: Item[]; cooldowns?: Partial<Record<Item, number>>; offer?: Reward[];
    spin?: { item: Reward; start: number; until: number } }[];
  areas: { hp: number; kills: number; waveSize: number; group?: number; inverted?: boolean; doubleCatch?: boolean; fullRefund?: boolean; doubleNext?: boolean; casts?: ItemCast[]; lockUntil?: number; smokeUntil?: number;
    beer?: { cell: number; fromX: number; fromY: number; radius: number; start: number; impact: number; until: number }[];
    swords?: (Point & { cell: number; hits: number; start: number })[];
    portals?: (Point & { radius: number; start: number; until: number; souls?: number })[];
    walls?: (Point & { id: number; owner: number; hp: number; maxHp: number })[]; towers: { cell: number; type: string; level: number; owner: number; refund: number;
    metal?: number; targeting?: 'FIRST'; direction?: number; phase?: Element; phaseUntil?: number; resonance?: number; fireResonance?: number;
    injectionUntil?: number; logicUntil?: number; movedAt?: number; disabledUntil?: number; empCharges?: number; beamAt?: number; weakness?: { stacks: number; factor: number; until: number } }[] }[];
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

export const useDefense = create<{ room: DefenseRoom | null; countdown: number; tick: number }>(
  () => ({ room: null, countdown: 0, tick: 0 }));
export const defenseWorld = {
  current: null as DefenseFrame | null, previous: null as DefenseFrame | null, received: 0, joinedAt: 0,
  zones: new Map<number, Zone>(),
  beams: [] as (DefenseFrame['shots'][number] & { started: number })[],
  pulses: [] as (Point & { team: number; radius: number; until: number; kind: 'heal' | 'disable' | 'flood' | 'explosion' })[],
  bounties: [] as (Point & { team: number; label: string; color?: number; until: number })[],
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
  const { room, countdown, tick } = useDefense.getState();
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
  for (const zone of frame.zones ?? []) {
    const key = zone.id * room.areas.length + zone.team;
    const prior = world.zones.get(key);
    if (zone.type === 'CYCLONE' && prior?.type === zone.type && zone.until === prior.until)
      zone.previous = { x: prior.x, y: prior.y };
    world.zones.set(key, zone);
  }
  for (const shot of frame.shots) {
    if (shot.tick <= world.joinedAt) continue;
    const radius = shot.floodRadius ?? shot.healRadius ?? (shot.cell < 0 ? shot.burst : undefined);
    if (radius !== undefined && world.pulses.length < room.areas.length * room.rules.cells.length)
      world.pulses.push({ x: shot.x, y: shot.y, team: shot.team, radius, until: now + FLOOD_MS,
        kind: shot.healRadius ? 'heal' : shot.floodRadius !== undefined ? 'flood' : shot.phase === 'FIRE' ? 'explosion' : 'disable' });
    if ((shot.cell >= 0 || shot.links?.length || shot.shardRadius) && world.beams.length < room.areas.length * room.rules.cells.length)
      world.beams.push({ ...shot, started: now });
    if (shot.logic !== undefined && world.bounties.length < room.areas.length * room.waveSize)
      world.bounties.push({ x: shot.x, y: shot.y - 45, team: shot.team, label: '×' + shot.logic,
        color: shot.logic ? 0x6dffb0 : 0xff7b7b, until: now + BOUNTY_MS });
    if (shot.bounty && world.bounties.length < room.areas.length * room.waveSize) {
      world.bounties.push({ x: shot.x, y: shot.y, team: shot.team, label: '+' + formatAmount(shot.bounty), until: now + BOUNTY_MS });
    }
  }
  const deadline = room.spawnAt || room.waveEndsAt;
  const seconds = Math.max(0, Math.ceil((deadline - frame.tick) / 60));
  if (countdown !== seconds || frame.tick !== tick) useDefense.setState({ countdown: seconds, tick: frame.tick });
}
