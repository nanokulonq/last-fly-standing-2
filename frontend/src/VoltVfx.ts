import { CanvasSource, Container, Rectangle, Sprite, Texture } from 'pixi.js';
import { energyTextures } from './EnergyTextures';
import { EffectPool, recoilAt } from './energyMotion.mjs';
import type { Impact } from './store';
import { projectileDefinition } from './projectiles.mjs';
import { sharedLoad } from './sharedLoad.mjs';

const assets = ['plasma_core', 'plasma_charge', 'electric_arc', 'impact_flash', 'shock_ring', 'spark'] as const;
type Art = Record<typeof assets[number], Texture>;

/** Rasterize the supplied SVGs once into a shared atlas, retained across arenas. */
export const voltTextures = sharedLoad((): Promise<Art> =>
  Promise.all(assets.map(name => new Promise<HTMLImageElement>((resolve, reject) => {
    const image = new Image(); image.onload = () => resolve(image); image.onerror = () => reject(new Error(`Unable to load Volt ${name}`));
    image.src = `/assets/volt/${name}.svg`;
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
type Muzzle = { root: Container; charge: Sprite; arcs: Sprite[]; owner: number; angle: number; age: number };
type Burst = { root: Container; flash: Sprite; ring: Sprite; arcs: Sprite[]; sparks: Sprite[]; label: Container; glyphs: Sprite[]; age: number };

/** Reference electric_shot choreography on bounded reusable sprites; flight stays authoritative. */
export class VoltVfx {
  readonly layer = new Container();
  readonly options = { chargeDuration: .21, recoilDuration: .15, recoilDistance: 6, recoilDegrees: 7, impactDuration: .43, scale: 1 };
  private readonly muzzles: EffectPool<Muzzle>;
  private readonly bursts: EffectPool<Burst>;
  private readonly recoil = new Map<number, number>();
  constructor(private readonly art: Art) {
    this.layer.eventMode = 'none';
    this.muzzles = new EffectPool(32, () => {
      const root = new Container(), charge = sprite(art.plasma_charge), arcs = this.arcs(4);
      root.addChild(charge, ...arcs); this.layer.addChild(root);
      return { root, charge, arcs, owner: 0, angle: 0, age: 0 };
    });
    this.bursts = new EffectPool(96, () => {
      const root = new Container(), flash = sprite(art.impact_flash), ring = sprite(art.shock_ring), arcs = this.arcs(5);
      const sparks = Array.from({ length: 12 }, () => sprite(art.spark));
      const label = new Container(), glyphs = Array.from({ length: 12 }, () => sprite(energyTextures().glyphs.get('0')!.texture));
      label.addChild(...glyphs); root.addChild(flash, ring, ...arcs, ...sparks, label); this.layer.addChild(root);
      return { root, flash, ring, arcs, sparks, label, glyphs, age: 0 };
    });
  }
  private arcs(count: number) {
    return Array.from({ length: count }, () => { const s = sprite(this.art.electric_arc); s.anchor.set(3 / 52, .5); return s; });
  }
  createProjectile() {
    const root = new Container(); root.eventMode = 'none';
    const core = sprite(this.art.plasma_core); core.anchor.set(54 / 80, .5);
    root.addChild(core, ...this.arcs(3), ...Array.from({ length: 5 }, () => sprite(this.art.spark)));
    root.addChild(sprite(this.art.shock_ring));
    return root;
  }
  updateProjectile(root: Container, age: number, speed = 151 / .24, empowered = false) {
    const t = 210 + age * 1000, step = Math.floor(t / 48), pulse = .95 + .1 * Math.sin(t * .07);
    const core = root.children[0] as Sprite;
    const power = empowered ? 1.45 : 1;
    core.scale.set(pulse * power, power / pulse);
    const halo = root.children[9] as Sprite;
    halo.visible = empowered; halo.scale.set(.6 + .1 * Math.sin(t * .04)); halo.alpha = .8;
    for (let i = 0; i < 8; i++) {
      const s = root.children[i + 1] as Sprite;
      if (i < 3) pose(s, -5, 0, (.45 + i % 2 * .13) * power, (step * 67 + i * 120) * Math.PI / 180, .55 + .4 * Math.sin(t * .06 + i) ** 2);
      else { const j = i - 3; pose(s, -24 - j * (speed * .025 + 3), Math.sin(j * 3 + t * .03) * 8, .65 - j * .07, 0, age > j * .025 ? 1 - j * .15 : 0); }
    }
  }
  fire(owner: number, x: number, y: number, angle: number, age = 0) {
    if (!owner || age >= .21 || this.muzzles.active.some(m => m.owner === owner)) return;
    const m = this.muzzles.acquire(); if (!m) return;
    m.owner = owner; m.angle = angle; m.age = Math.max(0, age); m.root.visible = true; m.root.position.set(x, y); m.root.rotation = angle;
  }
  hit(hit: Impact, age = 0, bossX = hit.x, bossY = hit.y) {
    if (age >= .43) return;
    const b = this.bursts.acquire(); if (!b) return;
    const power = projectileDefinition(hit.kind).empowered ? 1.3 : 1; b.root.scale.set(power);
    b.age = Math.max(0, age); b.root.visible = true; b.root.position.set(hit.x, hit.y);
    b.label.position.set((bossX - hit.x) / power, (bossY - hit.y - 51) / power); b.label.visible = hit.damage > 0;
    const text = `−${hit.damage.toFixed(1)}`;
    b.glyphs.forEach((g, i) => { g.visible = i < text.length; if (g.visible) { g.texture = energyTextures().glyphs.get(text[i])!.texture; g.x = (i - (text.length - 1) / 2) * 15; } });
  }
  update(dt: number, actors: ReadonlyMap<number, { body: Container; visual?: Container }>) {
    for (const [owner, age] of this.recoil) {
      if (!actors.has(owner) || age + dt >= .15) this.recoil.delete(owner); else this.recoil.set(owner, age + dt);
    }
    for (let i = this.muzzles.active.length - 1; i >= 0; i--) {
      const m = this.muzzles.active[i]; m.age += dt; const actor = actors.get(m.owner);
      if (!actor || actor.body.alpha < .5 || m.age >= .21) {
        if (actor && m.age >= .21 && m.age < .36) this.recoil.set(m.owner, m.age - .21);
        this.muzzles.release(i).root.visible = false; continue;
      }
      m.root.position.set(actor.body.x + (actor.visual?.x ?? 0) + Math.cos(m.angle) * 35, actor.body.y + (actor.visual?.y ?? 0) + Math.sin(m.angle) * 35);
      const c = clamp(m.age / .21), t = m.age * 1000, step = Math.floor(t / 48);
      pose(m.charge, 0, 0, (.3 + .7 * ease(c)) * (.95 + .1 * Math.sin(t * .07)), 0, c);
      for (let j = 0; j < m.arcs.length; j++) {
        const a = (j * 90 + step * 37) * Math.PI / 180, r = 13 + 10 * (1 - c);
        pose(m.arcs[j], Math.cos(a) * r, Math.sin(a) * r, .32 + .1 * c, a + 150 * Math.PI / 180, c * (.5 + .5 * Math.sin(t * .08 + j * 2) ** 2));
      }
    }
    for (let i = this.bursts.active.length - 1; i >= 0; i--) {
      const b = this.bursts.active[i]; b.age += dt; const h = b.age / .43;
      if (h >= 1) { this.bursts.release(i).root.visible = false; continue; }
      pose(b.flash, 0, 0, .55 + ease(h) * 1.25, 0, (1 - h) ** 3);
      pose(b.ring, 0, 0, .35 + ease(h) * 1.5, 0, (1 - h) * .65);
      const step = Math.floor((450 + b.age * 1000) / 48);
      for (let j = 0; j < b.arcs.length; j++) {
        const a = (j * 72 + step * 29) * Math.PI / 180;
        pose(b.arcs[j], Math.cos(a) * 6, Math.sin(a) * 6, .55 + ease(h) * .7, a, (step + j) % 3 ? (1 - h) ** 1.4 : 0);
      }
      for (let j = 0; j < b.sparks.length; j++) {
        const a = j * 2.399963, r = 7 + ease(h) * (28 + j % 5 * 7);
        pose(b.sparks[j], Math.cos(a) * r, Math.sin(a) * r + h * h * 9, (.45 + j % 3 * .15) * (1 - h * .65), a, 1 - h);
      }
      b.label.pivot.y = h * 24; b.label.alpha = Math.min(1, h * 10, (1 - h) * 3);
    }
  }
  recoilFor(owner: number) { return recoilAt(this.recoil.get(owner) ?? -1, .15); }
  reset() {
    for (const m of this.muzzles.active) m.root.visible = false;
    for (const b of this.bursts.active) b.root.visible = false;
    this.muzzles.clear(); this.bursts.clear(); this.recoil.clear();
  }
  get stats() { return { impacts: this.bursts.active.length, impactAllocated: this.bursts.allocated, muzzles: this.muzzles.active.length, muzzleAllocated: this.muzzles.allocated }; }
}
