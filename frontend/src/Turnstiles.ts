import { Container, Graphics, GraphicsContext } from 'pixi.js';
import type { Turnstile } from './store';

// Match the three collision bars in Turnstiles.java in arena coordinates.
const HALF_WIDTH = 65, TOP = -54, BOTTOM = 58, BAR_RADIUS = 7, SPIN = Math.PI / 2;

export class Turnstiles {
  readonly layer = new Container();
  private readonly views = new Map<number, Graphics>();
  private readonly pool: Graphics[] = [];
  private readonly shape = new GraphicsContext()
    .moveTo(-HALF_WIDTH, BOTTOM).lineTo(-HALF_WIDTH, TOP).lineTo(HALF_WIDTH, TOP).lineTo(HALF_WIDTH, BOTTOM)
    .stroke({ color: 0x645145, width: BAR_RADIUS * 2, cap: 'round', join: 'round' })
    .moveTo(-HALF_WIDTH, BOTTOM).lineTo(-HALF_WIDTH, TOP).lineTo(HALF_WIDTH, TOP).lineTo(HALF_WIDTH, BOTTOM)
    .stroke({ color: 0xe1b990, width: 9, cap: 'round', join: 'round' })
    .circle(-HALF_WIDTH, TOP, 4).circle(HALF_WIDTH, TOP, 4).fill(0xffebc1);

  update(state: ReadonlyMap<number, Turnstile>, motionTick: number, extrapolation: number, alpha: number, pulling: boolean) {
    for (const [id, view] of this.views) if (!state.has(id)) {
      view.visible = false; this.pool.push(view); this.views.delete(id);
    }
    for (const [id, gate] of state) {
      let view = this.views.get(id);
      if (!view) {
        view = this.pool.pop() ?? this.layer.addChild(new Graphics(this.shape));
        view.visible = true; this.views.set(id, view);
      }
      const age = (motionTick - gate.tick) / 60 + extrapolation;
      const old = gate.previous ?? gate;
      if (pulling) {
        const oldAge = (motionTick - old.tick) / 60;
        const x = old.x + old.vx * oldAge, y = old.y + old.vy * oldAge, angle = old.angle + SPIN * oldAge;
        view.position.set(x + (gate.x - x) * alpha, y + (gate.y - y) * alpha);
        view.rotation = angle + (gate.angle - angle) * alpha;
        view.scale.set(old.scale + (gate.scale - old.scale) * alpha);
        view.alpha = .75;
      } else {
        view.position.set(gate.x + gate.vx * age, gate.y + gate.vy * age);
        view.rotation = gate.angle + SPIN * age;
        view.scale.set(1); view.alpha = 1;
      }
    }
  }

  destroy() { this.layer.destroy({ children: true }); this.shape.destroy(); }
}
