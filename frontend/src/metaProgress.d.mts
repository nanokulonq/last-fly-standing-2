export type MetaState = { slowTicks: number; shots: number; selected: string; symbioteHeartHealing: number; symbioteHealing: number; symbioteHearts: number; selectedSymbiote: string; voltFullTicks: number; voltDashCharges: number; selectedVolt: string; aceHits: number; aceFullTicks: number; aceFullHits: number; selectedAce: string; aceDashes: number; aceDashHits: number; aceEchoHits: number; queenCompanionHits: number; queenEmptyHits: number; queenFullTicks: number; queenSurvivedHits: number; selectedQueen: string; aceOrbitHits: number; aceLaunchHits: number; aceFullSalvos: number };
type Counter = { [K in keyof MetaState]: MetaState[K] extends number ? K : never }[keyof MetaState];
export type MetaNode = { id: string; parent: string | null; class: 'ACE' | 'QUEEN' | 'CRYO' | 'SYMBIOTE' | 'VOLT'; name: string; branch?: string; icon: string; description: string; metric: Counter; target: number; achievement: string };
export const nodes: MetaNode[];
export const achievements: { id: string; name: string; node: string }[];
export function unlocked(progress: MetaState, id: string): boolean;
export function activePath(selected: string): Set<string>;
