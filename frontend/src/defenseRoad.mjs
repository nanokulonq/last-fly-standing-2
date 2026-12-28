/** Mirrors DefenseItems.Stele on the server, with a margin for its rounded corners. */
const REACH = 120, START = 135, END = 260;

function project(path, x, y) {
  let best = null, walked = 0;
  for (let i = 1; i < path.length; i++) {
    const a = path[i - 1], b = path[i];
    const length = Math.hypot(b.x - a.x, b.y - a.y);
    const along = Math.max(0, Math.min(length, ((x - a.x) * (b.x - a.x) + (y - a.y) * (b.y - a.y)) / length));
    const px = a.x + (b.x - a.x) * along / length, py = a.y + (b.y - a.y) * along / length;
    const gap = Math.hypot(px - x, py - y);
    if (!best || gap < best.gap) best = { x: px, y: py, gap, distance: walked + along };
    walked += length;
  }
  return { ...best, length: walked };
}

/** Center of a wall across every route within reach. Null when the point is off the road. */
export function roadSpot(paths, { x, y }) {
  const nearest = paths.map(path => project(path, x, y)).sort((a, b) => a.gap - b.gap)[0];
  if (nearest.gap > REACH) return null;
  const crossed = paths.map(path => project(path, nearest.x, nearest.y)).filter(spot => spot.gap <= REACH);
  return {
    x: crossed.reduce((sum, spot) => sum + spot.x, 0) / crossed.length,
    y: crossed.reduce((sum, spot) => sum + spot.y, 0) / crossed.length,
    points: crossed.map(({ x, y }) => ({ x, y })),
    valid: crossed.every(spot => spot.distance >= START && spot.distance <= spot.length - END),
  };
}
