import { Container, Graphics } from 'pixi.js';
import { Fly, flyTextures } from './Fly';
import { MAX_PLAYERS } from './protocol.mjs';
import type { ViewFrame } from './views/types';

type Art = Awaited<ReturnType<typeof flyTextures>>;
const LIMIT = MAX_PLAYERS * 10, LIFETIME = 180, FADE = 10;

function rig(art: Art) {
  const root = new Container(), fly = new Fly(art, 0);
  const ring = new Graphics().ellipse(0, 10, 28, 17).stroke({ width: 2, color: 0x6fdcff })
    .ellipse(0, 10, 22, 12).stroke({ width: 1, color: 0xa57bff });
  const flare = new Graphics().poly([15, 0, 32, -6, 48, 0, 32, 6]).fill({ color: 0x9deaff, alpha: .8 })
    .poly([25, 0, 36, -2, 45, 0, 36, 2]).fill(0xffffff);
  const bar = new Container(), fill = new Graphics().rect(0, 0, 42, 4).fill(0x99efff);
  bar.position.set(-21, -48);
  bar.addChild(new Graphics().roundRect(-2, -2, 46, 8, 3).fill(0x211d38), fill);
  root.addChild(ring, fly, flare, bar);
  root.eventMode = 'none';
  return { root, fly, ring, flare, bar, fill, seen: false, removedAt: -1, firstSeenAt: 0 };
}

export class AceEchoVfx {
  readonly layer = new Container();
  private readonly active = new Map<number, ReturnType<typeof rig>>();
  private readonly free: ReturnType<typeof rig>[] = [];
  constructor(private readonly art: Art) {}

  update(c: ViewFrame) {
    if (c.clearingCombat || c.world.tick < 0) { this.reset(); return; }
    const now = c.displayMotion;
    for (const view of this.active.values()) view.seen = false;
    for (const echo of c.world.aceEchoes ?? []) {
      const timed = echo.until !== 0;
      if ((timed && echo.until <= now) || !c.actors.has(echo.owner)) continue;
      let view = this.active.get(echo.id);
      if (!view) {
        view = this.free.pop();
        if (!view) {
          if (this.active.size >= LIMIT) continue;
          view = rig(this.art);
          this.layer.addChild(view.root);
        }
        view.fly.reset();
        view.firstSeenAt = now;
        this.active.set(echo.id, view);
      }
      view.seen = true;
      view.removedAt = -1;
      view.root.visible = true;
      view.root.position.set(echo.x, echo.y);
      const age = Math.max(0, now - (timed ? echo.until - LIFETIME : view.firstSeenAt));
      const appear = Math.min(1, (age + 2) / 10), shotAge = now - echo.lastShot;
      view.root.alpha = .75 * appear * (timed ? Math.min(1, (echo.until - now) / FADE) : 1);
      view.ring.scale.set(1 + .12 * Math.sin(now * .2) + (1 - appear) * .8);
      view.fly.update(c.cinematic ? 0 : c.dt, echo.angle, true, 0, 0, 0, 0x89e2ff);
      view.flare.rotation = echo.angle;
      view.flare.visible = echo.lastShot >= 0 && shotAge >= -2 && shotAge < 8;
      view.flare.alpha = 1 - Math.max(0, shotAge) / 8;
      view.bar.visible = echo.maxHp > 0;
      view.fill.scale.x = echo.maxHp > 0 ? echo.hp / echo.maxHp : 0;
    }
    for (const [id, view] of this.active) if (!view.seen) {
      if (view.removedAt < 0) view.removedAt = now;
      const remaining = Math.max(0, 1 - (now - view.removedAt) / FADE);
      view.flare.visible = view.bar.visible = false;
      view.root.alpha = .45 * remaining;
      view.ring.scale.set(1.7 - remaining * .7);
      if (remaining === 0) {
        view.root.visible = false;
        this.active.delete(id);
        this.free.push(view);
      }
    }
  }

  reset() {
    for (const view of this.active.values()) {
      view.root.visible = false;
      this.free.push(view);
    }
    this.active.clear();
  }
}
