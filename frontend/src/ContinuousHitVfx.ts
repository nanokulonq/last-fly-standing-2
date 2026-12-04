import { Container, Sprite } from 'pixi.js';
import { energyTextures } from './EnergyTextures';
import type { Impact } from './store';

/** One reusable number per boss; continuous damage never creates splats or particle bursts. */
export class ContinuousHitVfx {
  readonly layer = new Container();
  private readonly bosses: ({ root: Container; glyphs: Sprite[]; pending: number; clock: number; age: number; amount: number } | undefined)[] = new Array(6);
  constructor() { this.layer.visible = false; }
  hit(hit: Impact, age: number, x: number, y: number) {
    if (hit.damage <= 0 || age >= .9 || hit.boss < 0 || hit.boss >= this.bosses.length) return;
    let label = this.bosses[hit.boss];
    if (!label) {
      const root = new Container(), glyphs = Array.from({ length: 16 }, () => {
        const s = new Sprite(energyTextures().glyphs.get('0')!.texture); s.anchor.set(.5); s.tint = 0xe1e7f5; return s;
      });
      root.addChild(...glyphs); root.scale.set(.7); root.visible = false; this.layer.addChild(root);
      label = { root, glyphs, pending: 0, clock: 0, age: 1, amount: 0 }; this.bosses[hit.boss] = label;
    }
    label.pending += hit.damage;
    label.root.position.set(x, y - 51);
  }
  update(dt: number) {
    this.layer.visible = false;
    for (const label of this.bosses) {
      if (!label) continue;
      label.age += dt; label.clock += dt;
      if (label.pending > 0 && label.clock >= .5) {
        label.amount = Math.round(label.pending * 10) / 10;
        label.pending = label.clock = label.age = 0;
        const text = `−${label.amount.toFixed(1)}`;
        for (let i = 0; i < label.glyphs.length; i++) {
          const glyph = label.glyphs[i]; glyph.visible = i < text.length;
          if (glyph.visible) { glyph.texture = energyTextures().glyphs.get(text[i])!.texture; glyph.x = (i - (text.length - 1) / 2) * 15; }
        }
      }
      label.root.visible = label.age < .9;
      this.layer.visible ||= label.root.visible;
      label.root.alpha = .8 * Math.min(1, Math.max(0, (.9 - label.age) / .3));
      label.root.pivot.y = Math.min(label.age, .5) * 10;
      if (!label.root.visible && label.pending === 0) label.clock = 0;
    }
  }
  reset() {
    this.layer.visible = false;
    for (const label of this.bosses) if (label) { label.root.visible = false; label.pending = label.clock = label.amount = 0; label.age = 1; }
  }
  get stats() {
    return { allocated: this.bosses.filter(Boolean).length, active: this.bosses.filter(b => b?.root.visible).length,
      pending: this.bosses.reduce((sum, b) => sum + (b?.pending ?? 0), 0), amounts: this.bosses.map(b => b?.amount ?? 0) };
  }
}
