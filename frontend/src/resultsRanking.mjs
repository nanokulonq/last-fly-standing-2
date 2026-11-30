/** @param {number} seconds */
export function survivalTime(seconds) {
  const tenths = Math.floor(seconds * 10 + 1e-8);
  const minutes = Math.floor(tenths / 600).toString().padStart(2, '0');
  const remainder = (Math.floor(tenths / 10) % 60).toString().padStart(2, '0');
  return `${minutes}:${remainder}.${tenths % 10}`;
}

/**
 * @param {import('./store').MatchResult[]} results
 * @param {'damage' | 'survivalSeconds'} metric
 */
export function rankResults(results, metric) {
  const sorted = [...results].sort((a, b) => b[metric] - a[metric] || a.id - b.id);
  let rank = 0;
  return sorted.map((player, index) => {
    if (index === 0 || player[metric] !== sorted[index - 1][metric]) rank = index + 1;
    return { ...player, rank };
  });
}
