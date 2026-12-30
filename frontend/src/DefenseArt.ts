import { Assets, Container, Graphics, Sprite, Texture } from 'pixi.js';
import { flyPair } from './Fly';
import { mentorTextures } from './Mentor';
import { brunoTexture } from './Bruno';
import { gothTextures } from './VladGoths';
import { yaroslavTextures } from './Yaroslav';
import { comboIds, categories, towerArt, flies, type FlyClass } from './defense';
import { walkerParts } from './DefenseEnemies';
import { saidPoses } from './DefenseSaid';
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

// Load only the parts used by the TD rigs.
async function parts<T extends string>(prefix: string, names: T[]) {
  const entries = await Promise.all(names.map(async name =>
    [name, await Assets.load<Texture>(`/assets/${prefix}${name}.svg`)] as const));
  return Object.fromEntries(entries) as Record<T, Texture>;
}

export const loadDefenseArt = sharedLoad(async () => {
  const [floor, skins, mentor, timur, kirill, shirt, vlad, bruno, dima, andrey, yarik, car, goth, arthur, nikon,
    vadim, rita, chepukh, ilya, zhabych, yura, said, towers, fire, water, frost, lightning, flood, burn, slow, stun, arm, abilities, fishing, items, effects, bottle, mercs] = await Promise.all([
    Assets.load<Texture>('/assets/arenas/ward_background.webp'),
    Promise.all((Object.keys(flies) as FlyClass[]).map(async id => {
      const pair = await flyPair(flies[id].skin);
      const textures = { ...pair, skins: [] };
      return [id, textures] as const;
    })),
    mentorTextures(),
    Assets.load<Texture>('/assets/timur/character_idle.svg'),
    Assets.load<Texture>('/assets/kirill/character_idle.svg'),
    Assets.load<Texture>('/assets/kirill/hawaiian-shirt.svg'),
    parts('vlad/', ['legback', 'legfront', 'armback', 'torso', 'mhead', 'armfront', 'arm-upper', 'arm-forearm', 'sword', 'combine']),
    brunoTexture(),
    parts('kirill/dima-', ['leg', 'arm', 'torso', 'head']),
    parts('kirill/andrey-', ['leg', 'arm', 'torso', 'head']),
    Assets.load<Texture>('/assets/kirill/yaroslav-driver.svg'),
    yaroslavTextures(),
    gothTextures(),
    parts('td/arthur/', ['legback', 'legfront', 'armback', 'torso', 'head', 'head-blink', 'armfront']),
    parts('td/nikon/', ['wing', 'legback', 'legfront', 'armback', 'torso', 'head', 'head-blink', 'armfront']),
    parts('td/vadim/', ['leg', 'upper', 'lower', 'torso', 'head']),
    parts('td/rita/', ['legleft', 'legright', 'torso', 'wingl', 'wingr', 'details', 'headwalk']),
    parts('td/chepukh/', ['legfar', 'legnear', 'armfar', 'torso', 'armnear', 'head']),
    parts('td/ilya/', ['arm-far', 'fore-far', 'sleeve-far', 'thigh-far', 'shin-far', 'shoe-far', 'thigh-near', 'shin-near',
      'shoe-near', 'torso', 'arm-near', 'fore-near', 'sleeve-near', 'head', 'knife']),
    parts('td/zhabych/', ['cloud', 'body', 'tail', 'head']),
    parts('td/yura/', ['thigh-far', 'shin-far', 'thigh-near', 'shin-near', 'shoe', 'torso', 'head',
      'arm-far', 'fore-far', 'arm-near', 'fore-near']),
    Assets.load<Texture>('/assets/td/said/walk.svg'),
    Promise.all([...categories, ...comboIds].map(async element => [element, await Promise.all(
      [1, 2, 3, 4].map(level => Assets.load<Texture>(towerArt(element, level))))] as const)),
    Assets.load<Texture>('/assets/td/fire-shot.svg'),
    Assets.load<Texture>('/assets/td/water-shot.svg'),
    Assets.load<Texture>('/assets/td/frost-shot.svg'),
    Assets.load<Texture>('/assets/td/lightning.svg'),
    Assets.load<Texture>('/assets/td/flood.svg'),
    Assets.load<Texture>('/assets/td/burn.svg'),
    Assets.load<Texture>('/assets/td/slow.svg'),
    Assets.load<Texture>('/assets/td/stun.svg'),
    Assets.load<Texture>('/assets/kirill/book-arm.svg'),
    parts('td/', ['grave', 'revive', 'guard', 'vitality', 'heal', 'regen', 'rewind']),
    Assets.load<Texture>('/assets/td/fishing.svg'),
    parts('td/items/', ['honey', 'torpedo', 'geyserbeam', 'wrench', 'roadmap']),
    parts('td/effects/', ['bits', 'lock', 'stele', 'stele-cracked', 'smoke', 'fear', 'plating']),
    Assets.load<Texture>('/assets/kirill/bottle.svg'),
    parts('td/', ['bus', 'vat', 'parasite']),
  ]);
  return {
    floor, mercs, flies: Object.fromEntries(skins), glow: lightTexture(), mentor, towers: Object.fromEntries(towers),
    shots: { FIRE: fire, WATER: water, FROST: frost, ELECTRIC: lightning }, flood, burn, slow, stun,
    timur: walkerParts(timur, 100, 180, 51, 134),
    kirill: walkerParts(kirill, 124, 184, 62, 137, shirt), arm, abilities, fishing, items, effects,
    vlad, bruno, dima, bottle, andrey, yarik: walkerParts(yarik, 136, 290, 68, 204), car, goth, arthur, nikon, vadim, rita, chepukh, ilya, zhabych, yura,
    said: saidPoses(said),
  };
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

export function shopIcon() {
  const g = new Graphics();
  g.circle(0, 0, 78).fill(0x152428).stroke({ width: 7, color: 0xffd77e });
  g.roundRect(-45, -16, 90, 62, 6).fill(0xf1ad51);
  g.roundRect(-35, -11, 70, 44, 5).fill(0x452a29);
  for (let i = -2; i <= 2; i++) {
    const x = i * 22;
    const color = i % 2 ? 0xfff0be : 0xe94c4c;
    g.poly([i*17-9,-44, i*17+9,-44, x+11,-16, x-11,-16]).fill(color);
    g.circle(x,-16,11).fill(color);
  }
  g.circle(0, 15, 21).fill(0x82421a).stroke({ width: 4, color: 0xffd77e });
  g.poly([0,0, 10,15, 0,30, -10,15]).fill(0xffe379);
  g.roundRect(-52, 42, 104, 10, 4).fill(0xffd77e);
  return g;
}

export function pedestal() {
  const base = new Graphics();
  base.ellipse(0, 9, 47, 42).fill({ color: 0x060907, alpha: .75 });
  base.regularPoly(0, 0, 45, 8, Math.PI / 8).fill(0x46534c).stroke({ width: 5, color: ink });
  base.circle(0, 0, 35).fill(0x142522).stroke({ width: 3, color: 0x9ca89c });
  for (const x of [-27, 27]) for (const y of [-27, 27]) base.circle(x, y, 3).fill(0xd0d5bd);
  return base;
}

export function turn(current: number, target: number, dt: number) {
  const delta = target - current;
  return current + Math.atan2(Math.sin(delta), Math.cos(delta)) * (1 - Math.exp(-18 * dt));
}
