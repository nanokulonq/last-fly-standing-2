type VolumeStorage = Pick<Storage, 'getItem' | 'setItem'> | null | undefined;
export const MUSIC_VOLUME_KEY: string;
export const SOUND_VOLUME_KEY: string;
export function loadVolume(key: string, fallback: number, storage?: VolumeStorage): number;
export function saveVolume(key: string, value: number, storage?: VolumeStorage): void;
