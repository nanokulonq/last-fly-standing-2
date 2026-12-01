// World bounds match ArenaBounds.java; the viewport retains the original scale.
export const ARENA_WIDTH = 3840, ARENA_HEIGHT = 2160;
export const CENTER_X = ARENA_WIDTH / 2, CENTER_Y = ARENA_HEIGHT / 2;
export const VIEW_WIDTH = 1920, VIEW_HEIGHT = 1080;

export function cursorWorldX(clientX, rect, cameraX) {
  return cameraX + ((clientX - rect.left) / rect.width - .5) * VIEW_WIDTH;
}

export function cursorWorldY(clientY, rect, cameraY) {
  return cameraY + ((clientY - rect.top) / rect.height - .5) * VIEW_HEIGHT;
}

const smooth = value => { const t = Math.max(0, Math.min(1, value)); return t * t * (3 - 2 * t); };
export const CAMERA_PAN_SECONDS = .4;

/** Gameplay follows the displayed actor exactly; only cutscenes interpolate. */
export class ArenaCamera {
  x = CENTER_X;
  y = CENTER_Y;
  scene = '';
  fromX = CENTER_X;
  fromY = CENTER_Y;

  reset(x = CENTER_X, y = CENTER_Y) {
    this.x = this.fromX = x; this.y = this.fromY = y; this.scene = '';
  }

  update(playerX, playerY, cue) {
    if (!cue) { this.reset(playerX, playerY); return; }
    if (this.scene !== cue.key) {
      this.scene = cue.key; this.fromX = this.x; this.fromY = this.y;
    }
    const pan = Math.min(CAMERA_PAN_SECONDS, cue.duration / 2);
    const enter = smooth(cue.age / pan);
    const leave = cue.hold ? 0 : smooth((cue.age - cue.duration + pan) / pan);
    this.x = (this.fromX + (cue.x - this.fromX) * enter) * (1 - leave) + playerX * leave;
    this.y = (this.fromY + (cue.y - this.fromY) * enter) * (1 - leave) + playerY * leave;
  }
}
