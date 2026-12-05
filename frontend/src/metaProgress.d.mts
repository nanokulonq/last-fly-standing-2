export type MetaState = { slowTicks: number; shots: number; selected: string; symbioteHeartHealing: number; symbioteHealing: number; symbioteHearts: number; selectedSymbiote: string; voltFullTicks: number; voltDashCharges: number; selectedVolt: string; aceHits: number; aceFullTicks: number; aceFullHits: number; selectedAce: string; aceDashes: number; aceDashHits: number; aceEchoHits: number };
export type MetaNode = { id: string; parent: string | null; class: 'ACE' | 'CRYO' | 'SYMBIOTE' | 'VOLT'; name: string; icon: string; description: string; metric: 'aceHits' | 'aceFullTicks' | 'aceFullHits' | 'aceDashes' | 'aceDashHits' | 'aceEchoHits' | 'voltFullTicks' | 'voltDashCharges' | 'slowTicks' | 'shots' | 'symbioteHeartHealing' | 'symbioteHealing' | 'symbioteHearts'; target: number; achievement: string };
export const nodes: MetaNode[];
export const achievements: { id: string; name: string; node: string }[];
export function unlocked(progress: MetaState, id: string): boolean;
export function activePath(selected: string): Set<string>;
