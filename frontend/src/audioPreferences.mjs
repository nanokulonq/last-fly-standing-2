// Per-browser volume preferences. Storage is optional: failures keep the in-memory value for this page.
export const MUSIC_VOLUME_KEY = 'fly-music-volume';
export const SOUND_VOLUME_KEY = 'fly-sound-volume';

export function loadVolume(key, fallback, storage = globalThis.localStorage) {
  try {
    const stored = storage?.getItem(key);
    const value = stored === null || stored === undefined || stored.trim() === '' ? NaN : Number(stored);
    return Number.isFinite(value) ? Math.round(Math.max(0, Math.min(100, value))) : fallback;
  } catch { return fallback; }
}

export function saveVolume(key, value, storage = globalThis.localStorage) {
  try { storage?.setItem(key, String(value)); } catch { /* Keep the in-memory preference. */ }
}
