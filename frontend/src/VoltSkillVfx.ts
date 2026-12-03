import { t } from './i18n.mjs';
import { Container, Sprite, Text } from 'pixi.js';
import { EffectPool } from './energyMotion.mjs';
import { voltTextures } from './VoltVfx';
import type { VoltEffect } from './store';

type Art = Awaited<ReturnType<typeof voltTextures>>;
const sprite = (texture: Sprite['texture']) => { const s = new Sprite(texture); s.anchor.set(.5); return s; };
type Discharge = { root: Container; ring: Sprite; flash: Sprite; portal: Sprite; trail: Sprite; arcs: Sprite[]; sparks: Sprite[]; radius: number; age: number; blink: boolean };

/** Same bounded discharge animation for reactive sparks and Blink arrival. */
export class VoltSkillVfx {
  readonly layer = new Container();
  private readonly pool: EffectPool<Discharge>;
  constructor(art: Art) {
    this.layer.eventMode = 'none';
    this.pool = new EffectPool(32, () => {
      const root = new Container(), ring = sprite(art.shock_ring), flash = sprite(art.impact_flash), portal = sprite(art.shock_ring), trail = sprite(art.electric_arc);
      trail.anchor.set(3 / 52, .5);
      const arcs = Array.from({ length: 12 }, () => { const s = sprite(art.electric_arc); s.anchor.set(3 / 52, .5); return s; });
      const sparks = Array.from({ length: 16 }, () => sprite(art.spark));
      root.addChild(portal, trail, ring, ...arcs, ...sparks, flash); this.layer.addChild(root);
      return { root, ring, flash, portal, trail, arcs, sparks, radius: 0, age: 0, blink: false };
    });
  }
  trigger(event: VoltEffect, age = 0) {
    if (age >= .65) return;
    const d = this.pool.acquire(); if (!d) return;
    d.age = Math.max(0, age); d.radius = event.kind === 2 ? 55 : event.radius; d.blink = event.kind === 1;
    d.root.visible = true; d.root.position.set(event.x, event.y);
    d.portal.position.set(event.fromX - event.x, event.fromY - event.y); d.portal.visible = d.trail.visible = d.blink;
    d.trail.position.copyFrom(d.portal.position); d.trail.rotation = Math.atan2(event.y - event.fromY, event.x - event.fromX);
    d.trail.scale.set(Math.hypot(event.x - event.fromX, event.y - event.fromY) / 46, .7);
  }
  update(dt: number) {
    for (let i = this.pool.active.length - 1; i >= 0; i--) {
      const d = this.pool.active[i]; d.age += dt; const h = d.age / .65;
      if (h >= 1) { this.pool.release(i).root.visible = false; continue; }
      const ease = 1 - (1 - h) ** 3, fade = (1 - h) ** 1.7, step = Math.floor(d.age / .045);
      d.ring.scale.set((.12 + .88 * ease) * d.radius / 29); d.ring.alpha = fade * .8;
      d.flash.scale.set(.55 + ease * 1.6); d.flash.alpha = (1 - h) ** 3;
      d.portal.scale.set(.8 + ease * 1.3); d.portal.alpha = fade;
      d.trail.alpha = Math.max(0, 1 - d.age / .18) * .55;
      for (let j = 0; j < d.arcs.length; j++) {
        const s = d.arcs[j], a = j * Math.PI / 6 + step * .19, r = ease * d.radius * .7;
        s.position.set(Math.cos(a) * r, Math.sin(a) * r); s.rotation = a + .6;
        s.scale.set(.6 + ease * Math.min(1.6, d.radius / 130)); s.alpha = (step + j) % 3 ? fade : 0;
      }
      for (let j = 0; j < d.sparks.length; j++) {
        const s = d.sparks[j], a = j * 2.399963, r = ease * d.radius * (.45 + j % 4 * .15);
        s.position.set(Math.cos(a) * r, Math.sin(a) * r); s.rotation = a; s.scale.set((.7 + j % 3 * .15) * (1 - h * .5)); s.alpha = fade;
      }
    }
  }
  reset() { for (const d of this.pool.active) d.root.visible = false; this.pool.clear(); }
  get stats() { return { active: this.pool.active.length, allocated: this.pool.allocated }; }
}

export class BossStunVfx {
  readonly root = new Container();
  private readonly sparks: Sprite[];
  private readonly label = new Text({ text: '', style: { fontFamily: 'system-ui', fontSize: 18, fontWeight: 'bold', fill: 0xffe679, stroke: { color: 0x34230f, width: 4 } } });
  constructor(art: Art) {
    this.root.eventMode = 'none'; this.label.anchor.set(.5); this.label.y = -150;
    this.sparks = Array.from({ length: 5 }, () => sprite(art.spark)); this.root.addChild(...this.sparks, this.label);
  }
  update(until: number, tick: number, x: number, y: number, visible: boolean) {
    this.root.visible = visible && until > tick; if (!this.root.visible) return;
    this.root.position.set(x, y); this.label.text = t`STUNNED ${((until - tick) / 60).toFixed(1)}s`;
    for (let j = 0; j < this.sparks.length; j++) {
      const a = tick * .09 + j * Math.PI * 2 / this.sparks.length, s = this.sparks[j];
      s.position.set(Math.cos(a) * 55, -121 + Math.sin(a) * 12); s.rotation = a; s.scale.set(.9);
    }
  }
}
