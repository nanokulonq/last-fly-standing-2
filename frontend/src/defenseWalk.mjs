/** Track a spawn slot, since the visible rig can change after a kill or camera pan. */
export class DefenseWalk {
  distance = 0;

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
