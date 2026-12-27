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

// Each layout has uniform rows. The first row can be scrolled behind the sticky header.
export function waveDrop(x, y, bounds, headerHeight, first, count) {
  const top = bounds.top + headerHeight;
  if (x < bounds.left || x > bounds.right || y < bounds.top || y > bounds.bottom || !first.height)
    return { index: -1, scroll: 0 };
  const row = Math.floor((Math.max(y, top) - first.top) / first.height);
  const edge = Math.min(32, (bounds.bottom - top) / 4);
  const scroll = Math.max(0, y - (bounds.bottom - edge)) - Math.max(0, top + edge - y);
  return { index: Math.max(0, Math.min(row, count - 1)), scroll: Math.max(-edge, scroll) };
}
