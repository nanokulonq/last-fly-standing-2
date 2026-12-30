export type ChatScope = 'ALL' | 'TEAM';
export const CHAT_LENGTH: number;
export const CHAT_PAUSE_MS: number;
export function appendChat<T extends object, L extends T & { key: number; at: number }>(lines: L[], line: T, now: number): L[];
export const recentChat: { <L extends { at: number }>(lines: L[], now: number): L[]; duration: number };
export function chatHotkey(event: KeyboardEvent): boolean;
