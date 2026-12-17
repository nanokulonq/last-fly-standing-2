/** Camera and click projection use the same CSS-pixel viewport, even while focusing a team. */
export class DefenseCamera {
  constructor({ width, height, columns }, teams, first) {
    this.width = width;
    this.height = height;
    this.columns = columns;
    this.rows = Math.ceil(teams / columns);
    this.center = this.teamCenter(first);
    this.scale = 1;
    this.left = this.top = 0;
    this.reset();
  }

  teamCenter(team) {
    return { x: (team % this.columns + .5) * this.width, y: (Math.floor(team / this.columns) + .5) * this.height };
  }

  reset() { this.drag = this.focus = null; }

  grab(x, y) {
    this.focus = null;
    this.drag = { x, y };
  }

  pan(x, y) {
    if (!this.drag) return;
    const { width, height, columns, rows, center, drag, scale } = this;
    center.x = Math.max(width / 2, Math.min((columns - .5) * width, center.x + (drag.x - x) / scale));
    center.y = Math.max(height / 2, Math.min((rows - .5) * height, center.y + (drag.y - y) / scale));
    drag.x = x;
    drag.y = y;
  }

  update(screen, dt) {
    if (this.focus) {
      const ease = 1 - Math.exp(-12 * dt);
      this.center.x += (this.focus.x - this.center.x) * ease;
      this.center.y += (this.focus.y - this.center.y) * ease;
    }
    this.scale = Math.min(screen.width / this.width, screen.height / this.height);
    this.left = this.center.x - screen.width / (2 * this.scale);
    this.top = this.center.y - screen.height / (2 * this.scale);
  }

  local(team, point) {
    return {
      x: this.left + point.x / this.scale - team % this.columns * this.width,
      y: this.top + point.y / this.scale - Math.floor(team / this.columns) * this.height,
    };
  }
}
