import { getLanguage } from './i18n.mjs';

export const killDeathRatio = ({ kills, deaths }) => kills / Math.max(deaths, 1);
export const statisticValue = (stats, metric) => metric === 'kd' ? killDeathRatio(stats) : stats[metric];

export function formatStatistic(value, metric, compact = true) {
  return new Intl.NumberFormat(getLanguage() === 'ru' ? 'ru-RU' : 'en-US', {
    notation: compact && value >= 1_000_000 ? 'compact' : 'standard',
    maximumFractionDigits: metric === 'kd' ? 2 : metric === 'damage' || metric === 'gold' || compact && value >= 1_000_000 ? 1 : 0,
    minimumFractionDigits: metric === 'kd' ? 2 : 0,
  }).format(value);
}

export function parseRoomCode(input) {
  const value = input.trim();
  try {
    const code = /^https?:\/\//i.test(value) ? new URL(value).searchParams.get('room') : value;
    return /^[A-Z0-9]{6}$/i.test(code ?? '') ? code.toUpperCase() : null;
  } catch { return null; }
}
