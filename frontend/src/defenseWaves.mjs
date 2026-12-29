/** @template T
 * @param {T[]} rows
 * @param {number} from
 * @param {number} to Final position, including when moving down.
 */
export function moveWave(rows, from, to) {
  if (from === to || to < 0 || to >= rows.length) return rows;
  const next = rows.slice();
  next.splice(to, 0, ...next.splice(from, 1));
  return next;
}

// Mixed waves have different heights. Use the actual bottom of each wave, including scroll offset.
export function waveDrop(x, y, bounds, headerHeight, bottoms) {
  const top = bounds.top + headerHeight;
  if (x < bounds.left || x > bounds.right || y < bounds.top || y > bounds.bottom || !bottoms.length)
    return { index: -1, scroll: 0 };
  const row = bottoms.findIndex(bottom => bottom > Math.max(y, top));
  const edge = Math.min(32, (bounds.bottom - top) / 4);
  const scroll = Math.max(0, y - (bounds.bottom - edge)) - Math.max(0, top + edge - y);
  return { index: row < 0 ? bottoms.length - 1 : row, scroll: Math.max(-edge, scroll) };
}
