export function tongueSample<T extends { phase: number; attackId: number; time: number }>(current: T, previous: T, alpha: number): T;
