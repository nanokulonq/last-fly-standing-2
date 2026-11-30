import { Container, Sprite } from 'pixi.js';
import { energyTextures } from './EnergyTextures';
import { EffectPool } from './energyMotion.mjs';
import { hitDefaults } from './hitStagger.mjs';
import type { PlayerHit } from './store';

type Burst = { root: Container; star: Sprite; core: Sprite; particles: Sprite[]; label: Container; glyphs: Sprite[]; age: number; angle: number };

/** Shared atlas, bounded lazy pool, and no per-frame drawing or filters. */
export class PlayerHitVfx {
  readonly layer = new Container();
  private readonly textures = energyTextures();
  private readonly bursts = new EffectPool<Burst>(hitDefaults.maxBursts, () => {
    const sprite = (texture: Sprite['texture']) => { const s = new Sprite(texture); s.anchor.set(.5); return s; };
    const root = new Container(), star = sprite(this.textures.hitStar.texture), core = sprite(this.textures.core.texture);
    const particles = Array.from({ length: hitDefaults.particles }, (_, i) => {
      const s = sprite(this.textures.particle.texture); s.tint = i % 2 ? 0xffcd70 : 0xff694d; return s;
    });
    const label = new Container(), glyphs = Array.from({ length: 12 }, () => sprite(this.textures.hurtGlyphs.get('0')!.texture));
    label.addChild(...glyphs); root.addChild(star, core, ...particles, label); this.layer.addChild(root);
    return { root, star, core, particles, label, glyphs, age: 0, angle: 0 };
  });

  constructor() { this.layer.label = 'player-hit-vfx'; this.layer.eventMode = 'none'; }

  hit(hit: PlayerHit, age = 0, centerX = hit.x, centerY = hit.y) {
    if (age >= hitDefaults.duration || hit.damage <= 0) return;
    const b = this.bursts.acquire(); if (!b) return;
    b.age = Math.max(0, age); b.angle = hit.angle;
    b.root.position.set(hit.x, hit.y); b.root.visible = true;
    b.label.position.set(centerX - hit.x, centerY - hit.y - 48);
    const text = `−${Number(hit.damage.toFixed(1))}`;
    for (let i = 0; i < b.glyphs.length; i++) {
      const g = b.glyphs[i]; g.visible = i < text.length;
      if (g.visible) { g.texture = this.textures.hurtGlyphs.get(text[i])!.texture; g.x = (i - (text.length - 1) / 2) * 15; }
    }
  }

  update(dt: number) {
    for (let i = this.bursts.active.length - 1; i >= 0; i--) {
      const b = this.bursts.active[i]; b.age += dt;
      const h = b.age / hitDefaults.duration;
      if (h >= 1) { this.bursts.release(i).root.visible = false; continue; }
      b.star.alpha = b.core.alpha = Math.max(0, 1 - b.age / .15);
      b.star.scale.set(.6 + h * 2); b.star.rotation = b.angle;
      b.core.scale.set(.6 + h * 2);
      for (let j = 0; j < b.particles.length; j++) {
        const p = b.particles[j], angle = b.angle + j * Math.PI / 4, r = 10 + h * (48 + j % 3 * 6);
        p.position.set(Math.cos(angle) * r, Math.sin(angle) * r);
        p.rotation = angle; p.scale.set(1 - h * .7); p.alpha = 1 - h;
      }
      b.label.pivot.y = h * 26; b.label.alpha = Math.min(1, (1 - h) * 2);
    }
  }

  reset() { for (const b of this.bursts.active) b.root.visible = false; this.bursts.clear(); }
  get stats() { return { active: this.bursts.active.length, allocated: this.bursts.allocated }; }
}
