import type { Room, Settings } from './store';
import { defaultClassSettings } from './ClassBalanceSettings';

export type UpgradeCard = { id: string; title: string; description: string; rarity: 'COMMON' | 'RARE'; unit: string; current: number; next: number; stacks: number;
  secondary?: { current: number; next: number; unit: string } };
export type Progression = {
  stacks: Record<string, number>; stats: Partial<Settings>; classes: Partial<Settings['classes']>;
  common: UpgradeCard[]; rare: UpgradeCard[]; commonPick: string; rarePick: string; ready: boolean;
  inertiaSeconds: number; afterburnSpeedPercent: number; overloadMaxSeconds: number;
  mistSeconds: number; freezeSeconds: number; healingReceivedPercent: number; pickupRadius: number;
  afterburnSeconds: number; mistRadius: number; frostSeconds: number; frostDamagePercent: number; fallenDamagePercent: number;
  beamWidth?: number; arcWidth?: number; arcReach?: number; returnPercent?: number;
  sporeDamagePercent?: number; sporeSeconds?: number; sporeRadius?: number;
  aceGuideRange?: number; aceTracerChancePercent?: number; aceFanMarkSeconds?: number;
  aceDiscOrbitRadius?: number; aceDiscLaunchDamagePercent?: number; aceDiscReturnRange?: number; aceDiscSawDamagePercent?: number;
  queenGuideRange?: number; queenAutoRate?: number; queenArmorPercent?: number; queenLastStandSeconds?: number;
};
const cache = new WeakMap<Room, Map<number, Settings>>();
/** Use authoritative permanent values for HUD, descriptions and prediction. */
export function playerSettings(room: Room, id: number): Settings {
  let players = cache.get(room);
  if (!players) { players = new Map(); cache.set(room, players); }
  let settings = players.get(id);
  if (!settings) {
    const progress = room.players.find(p => p.id === id)?.upgrades;
    settings = progress ? { ...room.settings, ...progress.stats, classes: { ...(room.settings.classes ?? defaultClassSettings), ...progress.classes } } : room.settings;
    players.set(id, settings);
  }
  return settings;
}
