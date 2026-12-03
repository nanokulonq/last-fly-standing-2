export type MetaState = { slowTicks: number; shots: number; selected: string };
export type MetaNode = { id: string; parent: string | null; name: string; icon: string; description: string; metric: 'slowTicks' | 'shots'; target: number; achievement: string };
export const nodes: MetaNode[];
export const achievements: { id: string; name: string; node: string }[];
export function unlocked(progress: MetaState, id: string): boolean;
export function activePath(selected: string): Set<string>;
