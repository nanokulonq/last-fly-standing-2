import { Container, Rectangle, Sprite, Texture, type Graphics } from 'pixi.js';

// The sheet holds the 24 poses of one walk cycle, then the standing pose, on a shared canvas.
const COLUMNS = 5, WIDTH = 176, HEIGHT = 344, POSES = 24;
// Hip axis and mid-height of the figure within one cell. The soles are 164 units below the pivot.
const PIVOT_X = 86, PIVOT_Y = 173, SCALE = .36;
// The planted foot covers 45 units per cycle. A slightly longer cycle keeps the steps from looking hectic.
const CYCLE = 54;
const GROWTH = .1, GULP = .55;

export function saidPoses(sheet: Texture) {
  const scale = sheet.width / (WIDTH * COLUMNS);
  return Array.from({ length: POSES + 1 }, (_, i) => new Texture({
    source: sheet.source,
    frame: new Rectangle(i % COLUMNS * WIDTH * scale, Math.floor(i / COLUMNS) * HEIGHT * scale, WIDTH * scale, HEIGHT * scale),
  }));
}

export function saidWalk(root: Container, poses: Texture[]) {
  const figure = root.addChild(new Sprite(poses[POSES]));
  figure.anchor.set(PIVOT_X / WIDTH, PIVOT_Y / HEIGHT);
  figure.setSize(WIDTH * SCALE, HEIGHT * SCALE);
  return (distance: number, moving: boolean) => {
    figure.texture = poses[moving ? Math.floor(distance / CYCLE * POSES) % POSES : POSES];
  };
}

export const saidSize = (absorbed = 0) => 1 + GROWTH * absorbed;

/** Eases growth and stretches the stride with it. The first sample shows the current size without effects. */
export class Feast {
  size: number;
  /** Distance in strides of the current size. Accumulated, so growing never makes the legs jump. */
  distance: number;
  private started = -Infinity;
  private time: number;

  constructor(private absorbed: number, private walked: number, time: number) {
    this.size = saidSize(absorbed);
    this.distance = walked / this.size;
    this.time = time;
  }

  update(absorbed: number, walked: number, time: number) {
    if (absorbed > this.absorbed) this.started = time;
    this.absorbed = absorbed;
    this.size += (saidSize(absorbed) - this.size) * (1 - Math.exp(-9 * Math.max(0, time - this.time)));
    this.distance += (walked - this.walked) / this.size;
    this.walked = walked;
    this.time = time;
  }

  /** Remains spiral into the body. */
  draw(g: Graphics, x: number, y: number, time: number) {
    const age = (time - this.started) / GULP;
    if (age < 0 || age >= 1) return;
    for (let i = 0; i < 9; i++) {
      const angle = i * Math.PI * 2 / 9 + age * 2.4, r = 118 * this.size * (1 - age) ** 1.4;
      g.circle(x + r * Math.cos(angle), y + r * .8 * Math.sin(angle), (9 - 4 * age) * Math.sqrt(this.size))
        .fill({ color: i % 3 ? 0xc93a4f : 0xffd2b0, alpha: Math.min(1, age * 5) });
    }
    g.ellipse(x, y, 52 * this.size * (.8 + .5 * age), 66 * this.size * (.8 + .5 * age))
      .stroke({ color: 0xff7a86, width: 5 * (1 - age), alpha: .6 * (1 - age) });
  }
}
