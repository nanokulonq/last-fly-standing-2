import type { Settings, SettingsField } from './generated/settings.mjs';
export function settingValue(values: Partial<Settings>, path: string): number;
export function settingPatch(path: string, value: number): Record<string, number | Record<string, number>>;
export function settingError(field: SettingsField, text: string, values: Partial<Settings>): string | null;
export function createSettingsAccess(defaults: object, constraints: { left: string; right: string; message: string }[]): {
  settingValue(values: object, path: string): number;
  settingPatch: typeof settingPatch;
  settingError(field: SettingsField, text: string, values: object): string | null;
};
