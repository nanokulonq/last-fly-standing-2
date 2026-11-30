import { Container, Sprite } from 'pixi.js';
import { energyTextures, frostTextures } from './EnergyTextures';
import { chargeAt, EffectPool, energyDefaults, recoilAt } from './energyMotion.mjs';
import type { Impact } from './store';

export type EnergyOptions = {
  chargeDuration: number; chargeRamp: number; recoilDuration: number;
  recoilDistance: number; recoilDegrees: number; impactDuration: number;
  scale: number; particles: number; maxImpacts: number; maxMuzzles: number; damageNumbers: boolean;
};
type Muzzle = { root: Container; charge: Sprite; rings: Sprite[]; owner: number; age: number; angle: number };
type Burst = { root: Container; ring: Sprite; star: Sprite; core: Sprite; particles: Sprite[]; label: Container; glyphs: Sprite[]; age: number };

/** Sprite-only combat decoration. Never changes authority, hitboxes or fire cadence. */
export class CombatVfx {
  readonly layer = new Container();
  readonly options: EnergyOptions;
  private readonly textures: ReturnType<typeof energyTextures>;
  private readonly muzzles: EffectPool<Muzzle>;
  private readonly bursts: EffectPool<Burst>;
  private readonly recoil = new Map<number, { age: number }>();

  constructor(options: Partial<EnergyOptions> = {}, readonly ice = false) {
    this.textures = ice ? frostTextures() : energyTextures();
    this.options = { ...energyDefaults, ...(ice ? { chargeDuration: .22, chargeRamp: .22, recoilDuration: .17, impactDuration: .53, particles: 20 } : {}), ...options };
    const o = this.options;
    for (const key of ['chargeDuration', 'chargeRamp', 'recoilDuration', 'impactDuration', 'scale'] as const)
      if (!Number.isFinite(o[key]) || o[key] <= 0) throw new Error(`Invalid energy VFX ${key}`);
    for (const key of ['recoilDistance', 'recoilDegrees'] as const)
      if (!Number.isFinite(o[key]) || o[key] < 0) throw new Error(`Invalid energy VFX ${key}`);
    for (const key of ['maxImpacts', 'maxMuzzles', 'particles'] as const)
      if (!Number.isInteger(o[key]) || o[key] < 0 || o[key] > (key === 'particles' ? (ice ? 20 : 10) : 256)) throw new Error(`Invalid energy VFX ${key}`);
    this.layer.eventMode = 'none'; this.layer.label = 'combat-vfx';
    this.muzzles = new EffectPool(o.maxMuzzles, () => {
      const root = new Container(), charge = this.sprite(this.textures.charge.texture);
      const rings = Array.from({length: ice ? 3 : 0}, () => this.sprite(this.textures.rings[0].texture));
      root.addChild(charge, ...rings); this.layer.addChild(root); return { root, charge, rings, owner: 0, age: 0, angle: 0 };
    });
    this.bursts = new EffectPool(o.maxImpacts, () => {
      const root = new Container(), ring = this.sprite(this.textures.rings[0].texture), star = this.sprite(this.textures.star.texture), core = this.sprite(this.textures.core.texture);
      const particles = Array.from({ length: o.particles }, (_, i) => {
        const sprite = this.sprite(ice && i >= 7 ? this.textures.frostParticle.texture : this.textures.particle.texture); sprite.tint = ice ? 0xffffff : i % 2 ? 0x7dd3fc : 0x0284c7; return sprite;
      });
      const label = new Container(), glyphs = Array.from({ length: 12 }, () => this.sprite(this.textures.glyphs.get('0')!.texture));
      label.addChild(...glyphs); root.addChild(ring, star, core, ...particles, label); this.layer.addChild(root);
      return { root, ring, star, core, particles, label, glyphs, age: 0 };
    });
  }

  private sprite(texture: Sprite['texture']) { const s = new Sprite(texture); s.anchor.set(.5); return s; }

  createProjectile() {
    const sprite = this.sprite(this.textures.bolt.texture);
    // Texture center is 23 units behind the reference origin; white core is x=3.
    sprite.anchor.set(this.ice ? .73 : (36 + 23) / 72, .5); return sprite;
  }

  fire(owner: number, x: number, y: number, angle: number, age = 0) {
    if (age >= this.options.chargeDuration || owner === 0) return;
    // At high fire rates coalesce muzzle glows; never restart their ramp forever.
    if (this.muzzles.active.some(m => m.owner === owner)) return;
    const m = this.muzzles.acquire(); if (!m) return;
    m.root.visible = true; m.root.position.set(x, y); m.root.rotation = angle;
    m.owner = owner; m.age = Math.max(0, age); m.angle = angle;
  }

  hit(hit: Impact, age = 0, bossX = hit.x, bossY = hit.y) {
    if (age >= this.options.impactDuration) return;
    const b = this.bursts.acquire(); if (!b) return;
    b.age = Math.max(0, age); b.root.visible = true; b.root.position.set(hit.x, hit.y); b.root.scale.set(this.options.scale);
    b.label.position.set((bossX - hit.x) / this.options.scale, (bossY - hit.y) / this.options.scale - 51);
    const text = `−${hit.damage.toFixed(1)}`;
    b.label.visible = this.options.damageNumbers && hit.damage > 0;
    for (let i = 0; i < b.glyphs.length; i++) {
      const glyph = b.glyphs[i]; glyph.visible = i < text.length;
      if (glyph.visible) { glyph.texture = this.textures.glyphs.get(text[i])!.texture; glyph.x = (i - (text.length - 1) / 2) * 15; }
    }
  }

  update(dt: number, actors: ReadonlyMap<number, { body: Container; visual?: Container }>) {
    const o = this.options;
    for (const [owner, r] of this.recoil) {
      r.age = Math.min(o.recoilDuration, r.age + dt);
      if (!actors.has(owner)) this.recoil.delete(owner);
    }
    for (let i = this.muzzles.active.length - 1; i >= 0; i--) {
      const m = this.muzzles.active[i]; m.age += dt;
      const actor = actors.get(m.owner);
      if (!actor || actor.body.alpha < .5) { this.muzzles.release(i).root.visible = false; continue; }
      if (m.age >= o.chargeDuration) {
        const r = this.recoil.get(m.owner);
        if (r) r.age = m.age - o.chargeDuration;
        else this.recoil.set(m.owner, { age: m.age - o.chargeDuration });
        this.muzzles.release(i).root.visible = false; continue;
      }
      m.root.position.set(actor.body.x + (actor.visual?.x ?? 0) + Math.cos(m.angle) * 35, actor.body.y + (actor.visual?.y ?? 0) + Math.sin(m.angle) * 35);
      const charge = chargeAt(m.age, o.chargeDuration, o.chargeRamp);
      m.charge.alpha = charge; m.charge.scale.set((.35 + .65 * charge) * o.scale);
      if (this.ice) m.charge.rotation=charge*80*Math.PI/180;
      for (let j=0;j<m.rings.length;j++) {
        const t = Math.max(0, Math.min(1, (m.age - j*.045)/.18));
        m.rings[j].scale.set((.55+t*1.3)*o.scale); m.rings[j].alpha = (1-t)*.9;
      }
    }
    for (let i = this.bursts.active.length - 1; i >= 0; i--) {
      const b = this.bursts.active[i]; b.age += dt; const h = b.age / o.impactDuration;
      if (h >= 1) { this.bursts.release(i).root.visible = false; continue; }
      const hit = this.ice ? Math.min(1,b.age/.28) : h;
      const scale = this.ice ? .55+(1-(1-hit)**3)*1.45 : .5+h*1.5, opacity = this.ice ? (1-hit)**2 : Math.max(0,1-h*1.6);
      b.ring.texture = this.textures.rings[Math.min(31, Math.round((this.ice ? 1-(1-hit)**3 : h)*31))].texture;
      b.ring.scale.set(this.ice ? 1 : scale); b.star.scale.set(scale); b.core.scale.set(scale);
      b.ring.alpha = this.ice ? (1-hit)*.48 : opacity; b.star.alpha = b.core.alpha = opacity;
      for (let j = 0; j < b.particles.length; j++) {
        const p = b.particles[j], angle = this.ice ? j * 2.399963 + .35 : j / b.particles.length * Math.PI * 2;
        const r = this.ice ? 5 + (1-(1-h)**3) * (j<7 ? 26+j%4*9 : 18+j%5*8) : 12 + h * (35+j*4);
        p.position.set(Math.cos(angle)*r+(this.ice ? 9*h : 0), Math.sin(angle)*r-(this.ice ? 12*h*h : 0)); p.rotation = angle + (this.ice ? h*(j%2 ? 1.48 : -1.13) : 0);
        p.scale.set(this.ice ? (j<7 ? .46+j%3*.14 : .65+j%4*.21)*(1-.25*h) : 1-h*.7); p.alpha = (1-h)**(this.ice ? .85 : 1);
      }
      // Keep the original upward damage-number drift independent of burst scale.
      b.label.pivot.y = h * 30; b.label.alpha = Math.min(1, (1 - h) * 2);
    }
  }

  recoilFor(owner: number) { const r = this.recoil.get(owner); return r ? recoilAt(r.age, this.options.recoilDuration) : 0; }

  reset() {
    for (const m of this.muzzles.active) m.root.visible = false;
    for (const b of this.bursts.active) b.root.visible = false;
    this.muzzles.clear(); this.bursts.clear(); this.recoil.clear();
  }
  get stats() { return { impacts: this.bursts.active.length, impactAllocated: this.bursts.allocated, muzzles: this.muzzles.active.length, muzzleAllocated: this.muzzles.allocated }; }
}
