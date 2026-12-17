import { Assets, Container, Graphics, Sprite, Texture } from 'pixi.js';
import { flyTextures } from './Fly';
import { sharedLoad } from './sharedLoad.mjs';
import type { DefenseRoom, Point } from './defense';

export const ink = 0x101715;
export const PAD = 94;
export const colors = [0xc6f481, 0x7adcf5, 0xffc478, 0xe6a8ff, 0x8ff2cb, 0xff9ca0];

function lightTexture() {
  const canvas = document.createElement('canvas');
  canvas.width = canvas.height = 128;
  const ctx = canvas.getContext('2d')!;
  const glow = ctx.createRadialGradient(64, 64, 0, 64, 64, 64);
  glow.addColorStop(0, '#fff');
  glow.addColorStop(.32, '#ffffff70');
  glow.addColorStop(1, '#ffffff00');
  ctx.fillStyle = glow;
  ctx.fillRect(0, 0, 128, 128);
  return Texture.from(canvas);
}

export const loadDefenseArt = sharedLoad(async () => {
  const [floor, flies] = await Promise.all([
    Assets.load<Texture>('/assets/arenas/ward_background.webp'), flyTextures(),
  ]);
  return { floor, flies, glow: lightTexture() };
});
export type DefenseArt = Awaited<ReturnType<typeof loadDefenseArt>>;

function light(texture: Texture, x: number, y: number, w: number, h: number, tint: number) {
  const sprite = new Sprite(texture);
  sprite.anchor.set(.5);
  sprite.position.set(x, y);
  sprite.width = w;
  sprite.height = h;
  sprite.tint = tint;
  sprite.blendMode = 'add';
  return sprite;
}

export class Ward extends Container {
  private alarms: Sprite[];
  private thresholds: Sprite[];
  private exit: Sprite;
  private impact: Sprite;
  private lamps: Sprite[];
  private hp: number;
  private hit = -Infinity;

  constructor(art: DefenseArt, rules: DefenseRoom['rules'], hp: number) {
    super();
    this.hp = hp;
    const floor = this.addChild(new Sprite(art.floor));
    floor.width = rules.width;
    floor.height = rules.height;
    const { paths, width, height } = rules;
    const fixture = (x: number, y: number, w: number, h: number, tint: number) =>
      this.addChild(light(art.glow, x, y * height / 1123, w, h, tint));
    this.alarms = paths.map(([door]) => fixture(door.x, 19, 300, 180, 0xff4a21));
    this.thresholds = paths.map(([door]) => fixture(door.x, 96, 266, 300, 0xff5926));
    this.exit = fixture(width / 2, 19, 300, 180, 0xbaff83);
    this.impact = fixture(width / 2, 88, 350, 285, 0xff4821);
    this.lamps = [[197, 12], [510, 12], [887, 12], [1197, 12], [339, 1043], [1048, 1043]]
      .map(([x, y]) => fixture(x * width / 1400, y, 390, 180, 0xffefa8));
  }

  update(time: number, hp: number, spawning: boolean) {
    if (hp < this.hp) this.hit = time;
    this.hp = hp;
    const flash = Math.max(0, 1 - (time - this.hit) * 2.8);
    const pulse = .5 + .5 * Math.sin(time * 10);
    for (const alarm of this.alarms) alarm.alpha = spawning ? .3 + .6 * pulse : .2 + .08 * Math.sin(time * 3);
    for (const threshold of this.thresholds) threshold.alpha = spawning ? .12 + .3 * pulse : 0;
    this.exit.tint = flash > 0 ? 0xff4930 : 0xbaff83;
    this.exit.alpha = .25 + flash * .7 + .05 * Math.sin(time * 2);
    this.impact.alpha = flash * .85;
    this.lamps.forEach((lamp, i) => {
      lamp.alpha = .13 + .025 * Math.sin(time * 2 + i) + .015 * Math.sin(time * 19 + i * 5);
    });
    return flash;
  }
}

export function pad(g: Graphics, { x, y }: Point, color: number) {
  g.roundRect(x - PAD / 2, y - PAD / 2, PAD, PAD, 12)
    .fill({ color, alpha: .12 }).stroke({ color, alpha: .76, width: 3 });
  g.moveTo(x - 13, y).lineTo(x + 13, y).moveTo(x, y - 13).lineTo(x, y + 13)
    .stroke({ color, width: 4, cap: 'round' });
}

// The pedestal and head are shared graphics contexts. Only the head tracks the enemy.
export function turretParts(color: number) {
  const base = new Graphics();
  base.ellipse(0, 9, 47, 42).fill({ color: 0x060907, alpha: .75 });
  base.regularPoly(0, 0, 45, 8, Math.PI / 8).fill(0x46534c).stroke({ width: 5, color: ink });
  base.circle(0, 0, 35).fill(0x142522).stroke({ width: 3, color: 0x9ca89c });
  for (const x of [-27, 27]) for (const y of [-27, 27]) base.circle(x, y, 3).fill(0xd0d5bd);
  const head = new Graphics();
  head.roundRect(16, -10, 34, 20, 4).fill(0x819388).stroke({ width: 4, color: ink });
  head.rect(40, -11, 10, 22).fill(ink);
  head.rect(44, -7, 5, 14).fill(color);
  head.circle(0, 0, 27).fill(0x394943).stroke({ width: 4, color: ink });
  head.arc(0, 0, 22, .7, 2 * Math.PI - .7).stroke({ color, width: 4, cap: 'round' });
  head.circle(0, 0, 14).fill(ink);
  head.circle(0, 0, 10).fill(color);
  head.circle(2, -3, 5).fill(0xffffff);
  return { base, head };
}

export function turn(current: number, target: number, dt: number) {
  const delta = target - current;
  return current + Math.atan2(Math.sin(delta), Math.cos(delta)) * (1 - Math.exp(-18 * dt));
}

/** A mechanical insect with three opposing pairs of legs and a warning light. */
export class Crawler extends Container {
  private legs: Graphics[] = [];
  private shell: Graphics;
  private eye: Sprite;

  constructor(glow: Texture) {
    super();
    for (const side of [-1, 1]) for (let i = -1; i <= 1; i++) {
      const leg = this.addChild(new Graphics());
      leg.position.set(i * 16, side * 13);
      leg.moveTo(0, 0).lineTo(i * 12, side * 15).lineTo(i * 15 - 5, side * 28)
        .stroke({ width: 8, color: ink, join: 'round', cap: 'round' });
      leg.circle(i * 12, side * 15, 3).fill(0xb78a60);
      this.legs.push(leg);
    }
    const body = this.shell = this.addChild(new Graphics());
    body.ellipse(-4, 0, 36, 26).fill(0x552820).stroke({ color: ink, width: 5 });
    for (const x of [-21, -10, 1]) {
      body.roundRect(x - 6, -21, 12, 42, 6).fill(0xab4930).stroke({ color: 0x3e201b, width: 3 });
      body.rect(x - 3, -15, 6, 8).fill(0xee9a63);
    }
    body.circle(18, 0, 22).fill(0x323d38).stroke({ color: ink, width: 5 });
    body.circle(22, 0, 14).fill(0x451b14).stroke({ color: 0xff9365, width: 3 });
    body.circle(24, 0, 9).fill(0xff4626);
    body.circle(26, -2, 5).fill(0xffecb0);
    this.eye = this.addChild(light(glow, 24, 0, 86, 86, 0xff4526));
  }

  update(time: number, direction: number, dt: number, hit: boolean, arrival: number, attacking: boolean, flash: number) {
    this.rotation = this.visible ? turn(this.rotation, direction, dt) : direction;
    this.visible = true;
    const stride = attacking ? .2 * Math.sin(time * 5) : Math.sin(time * 18);
    this.legs.forEach((leg, i) => { leg.rotation = (i % 2 ? 1 : -1) * stride * .32; });
    this.shell.x = stride * 1.5 + (attacking ? 16 * flash : 0);
    this.eye.x = 24 + this.shell.x;
    this.eye.alpha = hit ? 1 : .62 + .18 * Math.sin(time * 6);
    this.shell.tint = hit ? 0xff967e : 0xffffff;
    this.scale.set(Math.min(1, .4 + arrival / 50) * (hit ? .93 : 1));
  }
}

export function shot(g: Graphics, from: Point, to: Point, fade: number, color: number) {
  const angle = Math.atan2(to.y - from.y, to.x - from.x);
  const x = from.x + Math.cos(angle) * 48, y = from.y + Math.sin(angle) * 48;
  g.moveTo(x, y).lineTo(to.x, to.y).stroke({ width: 15, color, alpha: .32 * fade });
  g.moveTo(x, y).lineTo(to.x, to.y).stroke({ width: 5, color: 0xfffce0, alpha: fade });
  g.circle(x, y, 16 * fade).fill({ color, alpha: fade });
  g.circle(to.x, to.y, 13 + 36 * (1 - fade)).stroke({ width: 5, color: 0xffda8b, alpha: fade });
  for (let i = 0; i < 7; i++) {
    const a = i * Math.PI * 2 / 7 + angle, r = (1 - fade) * (46 + i * 4);
    g.circle(to.x + Math.cos(a) * r, to.y + Math.sin(a) * r, 5 * fade).fill(0xffedb5);
  }
}
