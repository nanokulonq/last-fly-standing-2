import { CanvasSource, Container, Rectangle, Sprite, Texture } from 'pixi.js';
import { energyTextures } from './EnergyTextures';
import { EffectPool, recoilAt } from './energyMotion.mjs';
import { sharedLoad } from './sharedLoad.mjs';
import type { Impact } from './store';

const assets = ['symbiote_charge', 'slime_droplet', 'slime_puddle', 'slime_splash', 'symbiote_blob'] as const;
type Art = Record<typeof assets[number], Texture>;

/** Supplied SVG artwork is baked once; arena teardown retains the shared atlas. */
export const symbioteTextures = sharedLoad((): Promise<Art> =>
  Promise.all(assets.map(name => new Promise<HTMLImageElement>((resolve, reject) => {
    const image = new Image(); image.onload = () => resolve(image);
    image.onerror = () => reject(new Error(`Unable to load Symbiote ${name}`));
    image.src = `/assets/symbiote/${name}.svg`;
  }))).then(images => {
    const canvas = document.createElement('canvas'); canvas.width = 1024; canvas.height = 256;
    const ctx = canvas.getContext('2d')!; ctx.scale(2, 2);
    const source = new CanvasSource({ resource: canvas, resolution: 2 });
    const art = {} as Art; let x = 2;
    images.forEach((image, i) => {
      ctx.drawImage(image, x, 2, image.width, image.height);
      art[assets[i]] = new Texture({ source, frame: new Rectangle(x, 2, image.width, image.height) });
      x += image.width + 4;
    });
    source.update(); return art;
  }));

const clamp = (x: number) => Math.max(0, Math.min(1, x));
const ease = (x: number) => 1 - (1 - clamp(x)) ** 3;
function sprite(texture: Texture) { const s = new Sprite(texture); s.anchor.set(.5); return s; }
function pose(s: Sprite, x: number, y: number, scale: number, rotation: number, alpha: number) {
  s.position.set(x, y); s.scale.set(scale); s.rotation = rotation; s.alpha = clamp(alpha);
}
type Muzzle = { root: Container; charge: Sprite; drops: Sprite[]; owner: number; angle: number; age: number };
type Burst = { root: Container; splash: Sprite; puddle: Sprite; drops: Sprite[]; label: Container; glyphs: Sprite[]; age: number };

/** Reference slime charge, wobble, splat and spreading; all flight/collisions stay authoritative. */
export class SymbioteVfx {
  readonly layer = new Container();
  readonly options = { chargeDuration: .23, recoilDuration: .15, recoilDistance: 5, recoilDegrees: 7, impactDuration: .54, scale: 1 };
  private readonly muzzles: EffectPool<Muzzle>;
  private readonly bursts: EffectPool<Burst>;
  private readonly recoil = new Map<number, number>();
  constructor(private readonly art: Art) {
    this.layer.eventMode = 'none'; this.layer.label = 'symbiote-vfx';
    this.muzzles = new EffectPool(32, () => {
      const root = new Container(), charge = sprite(art.symbiote_charge), drops = this.drops(4);
      root.addChild(charge, ...drops); this.layer.addChild(root);
      return { root, charge, drops, owner: 0, angle: 0, age: 0 };
    });
    this.bursts = new EffectPool(96, () => {
      const root = new Container(), splash = sprite(art.slime_splash), puddle = sprite(art.slime_puddle), drops = this.drops(12);
      const label = new Container(), glyphs = Array.from({ length: 12 }, () => sprite(energyTextures().glyphs.get('0')!.texture));
      label.addChild(...glyphs); root.addChild(puddle, splash, ...drops, label); this.layer.addChild(root);
      return { root, splash, puddle, drops, label, glyphs, age: 0 };
    });
  }
  private drops(count: number) { return Array.from({ length: count }, () => sprite(this.art.slime_droplet)); }
  createProjectile() {
    const root = new Container(); root.eventMode = 'none';
    const blob = sprite(this.art.symbiote_blob); blob.anchor.set(62 / 94, .5);
    root.addChild(blob, ...this.drops(7)); return root;
  }
  updateProjectile(root: Container, age: number, speed: number) {
    const t = 230 + age * 1000, stretch = 1 + Math.sin(t / 22) * .06;
    const blob = root.children[0] as Sprite;
    blob.position.set(0, Math.sin(t / 34) * 2.6); blob.rotation = Math.sin(t / 30) * 3 * Math.PI / 180;
    blob.scale.set(stretch, 1 - (stretch - 1) * .5);
    // Seven repeating trailing droplets follow the authoritative shot without leaving world entities.
    for (let i = 0; i < 7; i++) {
      const drop = root.children[i + 1] as Sprite, local = Math.max(0, age - i * .022) % .25 / .25;
      pose(drop, -18 - i * 4 - speed * .08 * local, Math.sin((t - i * 15) / 34) * 3 + i * 1.5,
        .32 + i * .05, (-22 + i * 9) * Math.PI / 180, age > i * .022 ? (1 - local) * (1 - i * .08) : 0);
    }
  }
  fire(owner: number, x: number, y: number, angle: number, age = 0) {
    if (!owner || age >= this.options.chargeDuration || this.muzzles.active.some(m => m.owner === owner)) return;
    const m = this.muzzles.acquire(); if (!m) return;
    m.owner = owner; m.angle = angle; m.age = Math.max(0, age);
    m.root.visible = true; m.root.position.set(x, y); m.root.rotation = angle;
  }
  hit(hit: Impact, age = 0, bossX = hit.x, bossY = hit.y) {
    if (age >= this.options.impactDuration) return;
    const b = this.bursts.acquire(); if (!b) return;
    b.age = Math.max(0, age); b.root.visible = true; b.root.position.set(hit.x, hit.y);
    b.puddle.position.set(Math.cos(hit.angle) * 35 - Math.sin(hit.angle) * 18, Math.sin(hit.angle) * 35 + Math.cos(hit.angle) * 18);
    b.puddle.rotation = hit.angle;
    b.label.position.set(bossX - hit.x, bossY - hit.y - 51); b.label.visible = hit.damage > 0;
    const text = `−${hit.damage.toFixed(1)}`;
    b.glyphs.forEach((g, i) => {
      g.visible = i < text.length; g.tint = 0xe9bbff;
      if (g.visible) { g.texture = energyTextures().glyphs.get(text[i])!.texture; g.x = (i - (text.length - 1) / 2) * 15; }
    });
  }
  update(dt: number, actors: ReadonlyMap<number, { body: Container; visual?: Container }>) {
    const o = this.options;
    for (const [owner, age] of this.recoil) {
      if (!actors.has(owner) || age + dt >= o.recoilDuration) this.recoil.delete(owner);
      else this.recoil.set(owner, age + dt);
    }
    for (let i = this.muzzles.active.length - 1; i >= 0; i--) {
      const m = this.muzzles.active[i]; m.age += dt; const actor = actors.get(m.owner);
      if (!actor || actor.body.alpha < .5 || m.age >= o.chargeDuration) {
        if (actor && m.age >= o.chargeDuration && m.age < o.chargeDuration + o.recoilDuration)
          this.recoil.set(m.owner, m.age - o.chargeDuration);
        this.muzzles.release(i).root.visible = false; continue;
      }
      m.root.position.set(actor.body.x + (actor.visual?.x ?? 0) + Math.cos(m.angle) * 35, actor.body.y + (actor.visual?.y ?? 0) + Math.sin(m.angle) * 35);
      const c = clamp(m.age / o.chargeDuration), t = m.age * 1000;
      pose(m.charge, 0, 0, .45 + .65 * ease(c) + Math.sin(t / 48) * .03, Math.sin(t / 80) * 3 * Math.PI / 180, c);
      for (let j = 0; j < m.drops.length; j++) {
        const a = j / 4 * Math.PI * 2 + t * .005, r = 12 + Math.sin(t / 70 + j) * 2;
        pose(m.drops[j], Math.cos(a) * r, Math.sin(a) * r, .34 + j * .06, a, .75 * c);
      }
    }
    for (let i = this.bursts.active.length - 1; i >= 0; i--) {
      const b = this.bursts.active[i]; b.age += dt;
      if (b.age >= o.impactDuration) { this.bursts.release(i).root.visible = false; continue; }
      const h = clamp(b.age / .22), p = clamp((b.age - .06) / .48), splat = clamp(b.age / .42);
      pose(b.splash, 0, 0, .52 + ease(h) * 1.15, Math.sin((470 + b.age * 1000) / 35) * 2 * Math.PI / 180, (1 - h) * 1.25);
      b.puddle.scale.set(.65 + p * .3); b.puddle.alpha = Math.sin(p * Math.PI) * .8;
      for (let j = 0; j < b.drops.length; j++) {
        const a = j / 12 * Math.PI * 2 - .2, r = 10 + ease(splat) * (20 + j % 4 * 8);
        pose(b.drops[j], Math.cos(a) * r, Math.sin(a) * r + (j % 2 ? -10 : -4) * splat,
          .34 + j % 3 * .12, a + splat * 80 * Math.PI / 180, (1 - splat) * (j < 8 ? 1 : .7));
      }
      b.label.pivot.y = h * 18; b.label.alpha = Math.min(1, h * 7, (1 - h) * 2.4);
    }
  }
  recoilFor(owner: number) { return recoilAt(this.recoil.get(owner) ?? -1, this.options.recoilDuration); }
  reset() {
    for (const m of this.muzzles.active) m.root.visible = false;
    for (const b of this.bursts.active) b.root.visible = false;
    this.muzzles.clear(); this.bursts.clear(); this.recoil.clear();
  }
  get stats() { return { impacts: this.bursts.active.length, impactAllocated: this.bursts.allocated, muzzles: this.muzzles.active.length, muzzleAllocated: this.muzzles.allocated }; }
}
