import { Container, Graphics } from 'pixi.js';
import { EffectPool } from './energyMotion.mjs';
import { ProjectileStyle } from './projectiles.mjs';
import type { Impact } from './store';
import type { ViewFrame } from './views/types';

type Mark = ViewFrame['world']['aceMarks'][number];
const gold = 0xffa93c, white = 0xfff0bd, ember = 0xf35d30;

export function aceBolt() {
  return new Graphics()
    .poly([-63, 0, -31, -8, 2, -6, 12, 0, 2, 6, -31, 8]).fill({ color: ember, alpha: .26 })
    .poly([-52, 0, -12, -4, 3, -4, 9, 0, 3, 4, -12, 4]).fill(gold)
    .ellipse(2, 0, 7, 2.8).fill(white)
    .circle(-39, 3, 1.2).circle(-55, -3, 1.5).fill(gold);
}

function reticle() {
  const root = new Container(), brackets = new Graphics();
  for (const sign of [-1, 1]) for (const side of [-1, 1]) {
    brackets.moveTo(sign * 18, side * 32).lineTo(sign * 32, side * 32).lineTo(sign * 32, side * 18);
  }
  brackets.stroke({ color: gold, width: 3, cap: 'round' });
  const echoes = [35, 40].map(radius => new Graphics().circle(0, 0, radius).stroke({ width: 1, color: ember }));
  const pips = Array.from({ length: 15 }, () => new Graphics().roundRect(-2, -4, 4, 8, 2).fill(white));
  root.addChild(...echoes, brackets, ...pips);
  root.visible = false;
  return { root, brackets, echoes, pips, sample: undefined as Mark | undefined, count: 0 };
}

export class AceTracerVfx {
  readonly layer = new Container();
  readonly overlay = new Container();
  private readonly targets = new Map<number, ReturnType<typeof reticle>>();
  private readonly bursts = new EffectPool(48, () => {
    const root = new Container();
    const shock = new Graphics().circle(0, 0, 27).stroke({ width: 2, color: gold })
      .circle(0, 0, 23).stroke({ width: 1, color: ember });
    const flare = new Graphics().poly([0, -22, 5, -5, 23, 0, 5, 5, 0, 22, -5, 5, -23, 0, -5, -5]).fill(white);
    const sparks = Array.from({ length: 8 }, (_, i) => new Graphics().ellipse(0, 0, 7, 2).fill(i % 2 ? gold : ember));
    root.addChild(shock, flare, ...sparks);
    this.layer.addChild(root);
    return { root, shock, flare, sparks, age: 0, size: 1 };
  });

  hit(hit: Impact, age: number) {
    if (hit.damage <= 0 || age >= .45) return;
    const effect = this.bursts.acquire();
    if (!effect) return;
    effect.age = age;
    effect.size = hit.kind === ProjectileStyle.tracerBurst ? 2.9 : hit.kind === ProjectileStyle.tracer ? 1.3 : .65;
    effect.root.visible = true;
    effect.root.position.set(hit.x, hit.y);
    effect.root.rotation = hit.angle;
  }

  updateBursts(dt: number) {
    for (let i = this.bursts.active.length - 1; i >= 0; i--) {
      const effect = this.bursts.active[i];
      effect.age += dt;
      const t = effect.age / .45;
      if (t >= 1) { this.bursts.release(i).root.visible = false; continue; }
      const radius = 1 - (1 - t) ** 3;
      effect.root.scale.set(effect.size);
      effect.shock.scale.set(.4 + radius * 2.2); effect.shock.alpha = (1 - t) ** 2;
      effect.flare.scale.set(.65 + radius * .75); effect.flare.alpha = Math.max(0, 1 - t * 3);
      for (let j = 0; j < effect.sparks.length; j++) {
        const spark = effect.sparks[j], angle = j * Math.PI / 4, length = 8 + radius * (32 + j % 3 * 7);
        spark.position.set(Math.cos(angle) * length, Math.sin(angle) * length);
        spark.rotation = angle;
        spark.alpha = (1 - t) ** 2;
      }
    }
  }

  updateMarks(c: ViewFrame) {
    for (const view of this.targets.values()) { view.sample = undefined; view.count = 0; }
    const tick = c.displayMotion;
    if (!c.clearingCombat && !c.cinematic) for (const mark of c.world.aceMarks ?? []) {
      if (mark.until <= tick) continue;
      let view = this.targets.get(mark.boss);
      if (!view) {
        view = reticle();
        this.targets.set(mark.boss, view);
        this.overlay.addChild(view.root);
      }
      view.count++;
      const current = view.sample;
      if (!current || mark.hits / mark.required > current.hits / current.required
          || mark.hits / mark.required === current.hits / current.required && mark.until < current.until) view.sample = mark;
    }
    for (const view of this.targets.values()) {
      const mark = view.sample;
      view.root.visible = Boolean(mark);
      if (!mark) continue;
      const pulse = Math.sin(tick * .15), progress = mark.hits / mark.required;
      view.root.position.set(mark.x, mark.y);
      view.root.scale.set(Math.max(.9, Math.min(1.7, mark.radius / 52)));
      view.root.alpha = Math.min(1, (mark.until - tick) / 22);
      view.brackets.rotation = tick * .011;
      view.brackets.scale.set(1 + .055 * pulse);
      view.brackets.alpha = .65 + progress * .35;
      for (let i = 0; i < view.echoes.length; i++) {
        view.echoes[i].visible = view.count > i + 1;
        view.echoes[i].alpha = .42 + .08 * pulse;
      }
      for (let i = 0; i < view.pips.length; i++) {
        const pip = view.pips[i], angle = 2 * Math.PI * i / mark.required - Math.PI / 2;
        pip.visible = i < mark.required;
        if (!pip.visible) continue;
        pip.position.set(Math.cos(angle) * 29, Math.sin(angle) * 29);
        pip.rotation = angle + Math.PI / 2;
        pip.alpha = i < mark.hits ? 1 : .22;
      }
    }
  }

  reset() {
    for (const view of this.targets.values()) view.root.visible = false;
    for (const effect of this.bursts.active) effect.root.visible = false;
    this.bursts.clear();
  }
  destroy() {
    this.reset();
    this.layer.destroy({ children: true });
    this.overlay.destroy({ children: true });
  }
}
