export const HEART_PATH = 'M12 21C10 19.2 2 14 2 8.5C2 3 8.5 1 12 6C15.5 1 22 3 22 8.5C22 14 14 19.2 12 21Z';
export const HEART_FULL = '#f17b87', HEART_EMPTY = '#3c2725', HEART_OUTLINE = '#bb827d';

/** Shared HUD/arena rule: 2 HP per heart; above 10 maximum HP use one icon and numbers. */
export function healthDisplay(hp, maxHp) {
  const maximum = Math.max(0, Number.isFinite(maxHp) ? Math.round(maxHp * 10) / 10 : 0);
  const current = Math.max(0, Math.min(maximum, Number.isFinite(hp) ? Math.round(hp * 10) / 10 : 0));
  const numeric = maximum > 10;
  const fills = Array.from({ length: numeric ? 1 : Math.ceil(maximum / 2) }, (_, i) =>
    numeric ? Number(current > 0) : Math.max(0, Math.min(1, (current - i * 2) / 2)));
  const label = `${current.toFixed(1)}/${maximum.toFixed(1)} HP`;
  return { fills, numeric, label };
}
