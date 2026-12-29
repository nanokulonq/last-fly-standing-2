const clamp = (value, min, max) => Math.max(min, Math.min(max, value));
// Preserve the original TD framing at the closest distance.
const CLOSE_WIDTH = 1600, CLOSE_HEIGHT = 900;

/** Camera and click projection use the same CSS-pixel viewport, even while focusing a team. */
export class DefenseCamera {
  constructor({ width, height, columns }, teams, first) {
    this.width = width;
    this.height = height;
    this.columns = columns;
    this.rows = Math.ceil(teams / columns);
    this.center = this.teamCenter(first);
    this.initial = true;
    this.zoom = this.target = 0;
    this.anchor = null;
    this.scale = 1;
    this.left = this.top = 0;
    this.reset();
  }

  teamCenter(team) {
    return { x: (team % this.columns + .5) * this.width, y: (Math.floor(team / this.columns) + .5) * this.height };
  }

  reset() {
    this.target = this.zoom;
    this.anchor = this.drag = this.focus = null;
  }

  wheel(delta, x, y) {
    if (this.drag || !delta) return;
    this.target = clamp(this.target + delta / 600, 0, 1);
    this.focus = null;
    this.anchor = delta < 0 ? { x, y } : null;
    if (this.target === 1) {
      const col = Math.floor(this.center.x / this.width), row = Math.floor(this.center.y / this.height);
      this.focus = this.teamCenter(row * this.columns + col);
    }
  }

  grab(x, y) {
    this.reset();
    this.drag = { x, y };
  }

  pan(x, y) {
    if (!this.drag) return;
    const { center, drag, scale } = this;
    center.x += (drag.x - x) / scale;
    center.y += (drag.y - y) / scale;
    drag.x = x;
    drag.y = y;
  }

  update(screen, dt) {
    const ease = 1 - Math.exp(-12 * dt);
    const close = Math.min(screen.width / CLOSE_WIDTH, screen.height / CLOSE_HEIGHT);
    const far = Math.min(screen.width / this.width, screen.height / this.height);
    // Show both entrances on the first frame, preserving the original close zoom for building.
    if (this.initial) {
      this.initial = false;
      const start = Math.min(close, screen.width / this.width);
      this.zoom = this.target = far < close ? Math.log(start / close) / Math.log(far / close) : 0;
      this.center.y -= Math.max(0, this.height - screen.height / start) / 2;
    }
    const before = close * (far / close) ** this.zoom;
    this.zoom += (this.target - this.zoom) * ease;
    if (Math.abs(this.zoom - this.target) < .001) this.zoom = this.target;
    this.scale = close * (far / close) ** this.zoom;
    if (this.anchor) {
      const shift = 1 / before - 1 / this.scale;
      this.center.x += (this.anchor.x - screen.width / 2) * shift;
      this.center.y += (this.anchor.y - screen.height / 2) * shift;
    }
    if (this.focus) {
      this.center.x += (this.focus.x - this.center.x) * ease;
      this.center.y += (this.focus.y - this.center.y) * ease;
    }
    const halfW = screen.width / (2 * this.scale), halfH = screen.height / (2 * this.scale);
    const dx = Math.min(halfW, this.width / 2), dy = Math.min(halfH, this.height / 2);
    this.center.x = clamp(this.center.x, dx, this.columns * this.width - dx);
    this.center.y = clamp(this.center.y, dy, this.rows * this.height - dy);
    this.left = this.center.x - halfW;
    this.top = this.center.y - halfH;
  }

  teamAt(point) {
    const col = Math.floor((this.left + point.x / this.scale) / this.width);
    const row = Math.floor((this.top + point.y / this.scale) / this.height);
    return col < 0 || col >= this.columns || row < 0 || row >= this.rows ? -1 : row * this.columns + col;
  }

  local(team, point) {
    return {
      x: this.left + point.x / this.scale - team % this.columns * this.width,
      y: this.top + point.y / this.scale - Math.floor(team / this.columns) * this.height,
    };
  }
}
