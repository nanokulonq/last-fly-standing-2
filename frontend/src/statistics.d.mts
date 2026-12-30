export type Statistics = { maxWave: number; totalWaves: number; damage: number; deaths: number; kills: number };
export type DefenseStatistics = { maxWave: number; totalWaves: number; damage: number; gold: number; catches: number; matches: number };
export type StatisticMetric = keyof Statistics | keyof DefenseStatistics | 'kd';
export const killDeathRatio: (stats: Statistics) => number;
export const statisticValue: (stats: Statistics | DefenseStatistics, metric: StatisticMetric) => number;
export function formatStatistic(value: number, metric: StatisticMetric, compact?: boolean): string;
export function parseRoomCode(input: string): string | null;
