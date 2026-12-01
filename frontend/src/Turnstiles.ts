import { Assets, Container, Sprite, type Texture } from 'pixi.js';
import type { Turnstile } from './store';

const WIDTH = 144, SPIN = Math.PI / 2;
let cachedTexture: Promise<Texture> | undefined;
export function turnstileTexture() {
  return cachedTexture ??= Assets.load<Texture>('/assets/turnstile-arena.svg');
}

export class Turnstiles {
  readonly layer = new Container();
  private readonly views = new Map<number, Sprite>();
  private readonly pool: Sprite[] = [];
  private readonly baseScale: number;

  constructor(private readonly texture: Texture) {
    this.layer.eventMode = 'none';
    this.baseScale = WIDTH / texture.width;
  }

  update(state: ReadonlyMap<number, Turnstile>, motionTick: number, extrapolation: number, alpha: number, pulling: boolean) {
    for (const [id, view] of this.views) if (!state.has(id)) {
      view.visible = false; this.pool.push(view); this.views.delete(id);
    }
    for (const [id, gate] of state) {
      let view = this.views.get(id);
      if (!view) {
        view = this.pool.pop();
        if (!view) {
          view = this.layer.addChild(new Sprite(this.texture));
          view.anchor.set(.5);
        }
        view.visible = true; this.views.set(id, view);
      }
      const age = (motionTick - gate.tick) / 60 + extrapolation;
      const old = gate.previous ?? gate;
      if (pulling) {
        const oldAge = (motionTick - old.tick) / 60;
        const x = old.x + old.vx * oldAge, y = old.y + old.vy * oldAge, angle = old.angle + SPIN * oldAge;
        view.position.set(x + (gate.x - x) * alpha, y + (gate.y - y) * alpha);
        view.rotation = angle + (gate.angle - angle) * alpha;
        view.scale.set(this.baseScale * (old.scale + (gate.scale - old.scale) * alpha));
        view.alpha = .75;
      } else {
        view.position.set(gate.x + gate.vx * age, gate.y + gate.vy * age);
        view.rotation = gate.angle + SPIN * age;
        view.scale.set(this.baseScale); view.alpha = 1;
      }
    }
  }

  reset() {
    for (const view of this.views.values()) { view.visible = false; this.pool.push(view); }
    this.views.clear();
  }
  destroy() { this.layer.destroy({ children: true, texture: false }); }
}
