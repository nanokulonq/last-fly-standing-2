import { Container, Graphics } from 'pixi.js';
import { EffectPool } from './energyMotion.mjs';
import { MAX_PLAYERS } from './protocol.mjs';
import type { Impact } from './store';
import type { ViewFrame } from './views/types';

type Disc = ViewFrame['world']['aceDiscs'][number];
const lime = 0xc4ff77, mint = 0x7dffdd, gold = 0xffc258;
const orbit = 1, returning = 3, embedded = 4;

function discRig() {
  const root = new Container(), trail = new Container(), blade = new Graphics();
  for (const [length, width, opacity] of [[62, 12, .16], [43, 7, .33], [29, 3, .72]]) {
    trail.addChild(new Graphics().poly([-length, 0, -9, -width, 12, 0, -9, width]).fill({ color: 0xffffff, alpha: opacity }));
  }
  const teeth: number[] = [];
  for (let i = 0; i < 36; i++) {
    const theta = i * Math.PI / 18, radius = i % 3 === 1 ? 18 : 13;
    teeth.push(radius * Math.cos(theta), radius * Math.sin(theta));
  }
  blade.circle(0, 0, 23).fill({ color: 0xadf979, alpha: .14 })
    .poly(teeth).fill(0xd0ff97).stroke({ color: 0x5da879, width: 1 })
    .circle(0, 0, 10).fill(0x263049).circle(0, 0, 7).stroke({ color: mint, width: 2 })
    .circle(0, 0, 3).fill(0xfaffdc);
  const sparks = Array.from({ length: 5 }, (_, i) => new Graphics().ellipse(0, 0, 5 - i * .4, 1.4).fill(i % 2 ? lime : gold));
  root.addChild(trail, blade, ...sparks);
  return { root, trail, blade, sparks, last: undefined as Disc | undefined, seen: false };
}

export class AceDiscVfx {
  readonly layer = new Container();
  private readonly active = new Map<number, ReturnType<typeof discRig>>();
  private readonly idle: ReturnType<typeof discRig>[] = [];
  private readonly bursts = new EffectPool(40, () => {
    const root = new Graphics().circle(0, 0, 15).stroke({ color: 0xffffff, width: 1.7 })
      .poly([3, -2, 26, -5, 10, 0, 25, 4, 0, 2]).fill(0xffffff)
      .moveTo(-13, 9).lineTo(-18, 15).moveTo(0, -16).lineTo(0, -25).moveTo(9, 12).lineTo(18, 20)
      .stroke({ color: 0xffffff, width: 2, cap: 'round' });
    this.layer.addChild(root);
    return { root, age: 0 };
  });

  hit(hit: Impact, age: number) {
    if (hit.damage > 0) this.burst(hit.x, hit.y, hit.angle, gold, age);
  }

  private burst(x: number, y: number, angle: number, tint: number, age = 0) {
    if (age >= .22) return;
    const flash = this.bursts.acquire();
    if (!flash) return;
    flash.age = age;
    flash.root.visible = true;
    flash.root.position.set(x, y);
    flash.root.rotation = angle;
    flash.root.tint = tint;
  }

  update(c: ViewFrame) {
    if (c.clearingCombat || c.cinematic) { this.reset(); return; }
    for (const view of this.active.values()) view.seen = false;
    for (const disc of c.world.aceDiscs) {
      const key = disc.owner * 3 + disc.slot;
      let view = this.active.get(key);
      if (!view) {
        view = this.idle.pop();
        if (!view) {
          if (this.active.size >= 3 * MAX_PLAYERS) continue;
          view = discRig();
          this.layer.addChild(view.root);
        }
        view.root.position.set(disc.x, disc.y);
        view.root.visible = true;
        this.active.set(key, view);
      }
      if (view.last?.mode !== disc.mode) {
        if (view.last) this.burst(disc.x, disc.y, disc.angle, disc.mode === returning ? mint : lime);
        if (disc.mode === orbit) view.root.position.set(disc.x, disc.y);
      }
      const time = c.displayMotion + disc.slot * 5, smoothing = 1 - Math.exp(-c.elapsed * 45);
      view.root.x += (disc.x - view.root.x) * smoothing;
      view.root.y += (disc.y - view.root.y) * smoothing;
      view.blade.rotation = time * (disc.mode === embedded ? .67 : .4);
      view.trail.visible = disc.mode !== embedded;
      view.trail.rotation = disc.angle;
      view.trail.scale.set(disc.mode === orbit ? .47 : 1.12, disc.mode === orbit ? .55 : 1);
      const tint = disc.mode === returning ? mint : lime;
      for (const plume of view.trail.children) (plume as Graphics).tint = tint;
      view.blade.tint = disc.mode === embedded ? gold : tint;
      for (let i = 0; i < view.sparks.length; i++) {
        const spark = view.sparks[i], phase = (time * .14 + i / view.sparks.length) % 1;
        const direction = disc.angle + Math.PI + (i - 2) * .5;
        spark.visible = disc.mode === embedded;
        spark.alpha = 1 - phase;
        spark.rotation = direction;
        spark.position.set(Math.cos(direction) * (12 + phase * 34), Math.sin(direction) * (12 + phase * 34));
      }
      view.last = disc;
      view.seen = true;
    }
    for (const [key, view] of this.active) if (!view.seen) {
      if (view.last?.mode === embedded) this.burst(view.root.x, view.root.y, view.last.angle, gold);
      this.release(view);
      this.active.delete(key);
    }
    for (let i = this.bursts.active.length - 1; i >= 0; i--) {
      const flash = this.bursts.active[i];
      flash.age += c.elapsed;
      const progress = flash.age / .22;
      if (progress >= 1) this.bursts.release(i).root.visible = false;
      else { flash.root.alpha = 1 - progress; flash.root.scale.set(.55 + 1.5 * progress); }
    }
  }

  private release(view: ReturnType<typeof discRig>) {
    view.root.visible = false;
    view.last = undefined;
    this.idle.push(view);
  }

  reset() {
    for (const view of this.active.values()) this.release(view);
    this.active.clear();
    for (const flash of this.bursts.active) flash.root.visible = false;
    this.bursts.clear();
  }
}
