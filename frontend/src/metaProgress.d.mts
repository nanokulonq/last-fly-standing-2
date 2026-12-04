export type MetaState = { slowTicks: number; shots: number; selected: string; symbioteHeartHealing: number; symbioteHealing: number; symbioteHearts: number; selectedSymbiote: string; voltFullTicks: number; voltDashCharges: number; selectedVolt: string };
export type MetaNode = { id: string; parent: string | null; class: 'CRYO' | 'SYMBIOTE' | 'VOLT'; name: string; icon: string; description: string; metric: 'voltFullTicks' | 'voltDashCharges' | 'slowTicks' | 'shots' | 'symbioteHeartHealing' | 'symbioteHealing' | 'symbioteHearts'; target: number; achievement: string };
export const nodes: MetaNode[];
export const achievements: { id: string; name: string; node: string }[];
export function unlocked(progress: MetaState, id: string): boolean;
export function activePath(selected: string): Set<string>;
