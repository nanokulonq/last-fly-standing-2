/** Track a spawn slot, since the visible rig can change after a kill or camera pan. */
export class DefenseWalk {
  distance = 0;
  rotation = 0;

  constructor(x, y, facing) {
    this.x = x;
    this.y = y;
    this.facing = facing;
  }

  move(x, y) {
    const dx = x - this.x, dy = y - this.y;
    if (Math.abs(dx) > .0001) this.facing = Math.sign(dx);
    this.distance += Math.hypot(dx, dy);
    this.x = x;
    this.y = y;
  }
}

// The cutter points up in the SVG. Use the route even for a stationary snapshot or a pushback.
export function combineRotation(path, x, y) {
  let corner = 1, nearest = Infinity;
  for (let i = 1; i < path.length; i++) {
    const a = path[i - 1], b = path[i];
    if (x >= Math.min(a.x, b.x) && x <= Math.max(a.x, b.x) &&
        y >= Math.min(a.y, b.y) && y <= Math.max(a.y, b.y))
      return Math.atan2(b.x - a.x, a.y - b.y);
    const distance = (x - b.x) ** 2 + (y - b.y) ** 2;
    if (i < path.length - 1 && distance < nearest) {
      corner = i;
      nearest = distance;
    }
  }
  // On a quadratic bend, distances along the two axes scale as (1-t)² and t².
  const a = path[corner - 1], b = path[corner], c = path[corner + 1];
  const dx = Math.sign(c.x - a.x) * Math.sqrt(Math.abs(x - b.x));
  const dy = Math.sign(c.y - a.y) * Math.sqrt(Math.abs(y - b.y));
  return Math.atan2(dx, -dy);
}
