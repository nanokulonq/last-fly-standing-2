import { Assets, Container, Graphics, Sprite, type Texture } from 'pixi.js';
import { sharedLoad } from './sharedLoad.mjs';
import { vladKeys, vladCombines, type VladFrame } from './store';
import type { ViewFrame } from './views/types';

const names = ['legback', 'legfront', 'armback', 'torso', 'mhead', 'armfront', 'key', 'combine'] as const;
type Art = Record<typeof names[number], Texture>;
export const vladTextures = sharedLoad(() => Promise.all(names.map(async name =>
  [name, await Assets.load<Texture>(`/assets/vlad/${name}.svg`)])) .then(entries => Object.fromEntries(entries) as Art));
const radians = Math.PI / 180;
function part(texture: Texture, x: number, y: number) {
  const root = new Container(); root.pivot.set(x, y); root.position.set(x, y); root.addChild(new Sprite(texture)); return root;
}
class VladRig extends Container {
  private readonly body = this.addChild(new Container());
  private readonly backLeg: Container; private readonly frontLeg: Container;
  private readonly backArm: Container; private readonly frontArm: Container; private readonly head: Container;
  private readonly injection: Container;
  private readonly plunger: Graphics;
  constructor(art: Art) {
    super(); this.pivot.set(180, 150);
    this.body.pivot.set(180, 198); this.body.position.set(180, 198);
    this.backLeg = this.body.addChild(part(art.legback, 193, 195));
    this.frontLeg = this.body.addChild(part(art.legfront, 165, 195));
    this.backArm = this.body.addChild(part(art.armback, 207, 125));
    this.body.addChild(new Sprite(art.torso));
    this.head = this.body.addChild(part(art.mhead, 177, 107));
    this.frontArm = this.body.addChild(part(art.armfront, 140, 126));
    // Alternate empty hand and syringe are prebuilt once; the supplied wrench hand stays intact.
    this.injection = this.body.addChild(part(art.armback, 207, 125));
    this.injection.addChild(new Graphics().moveTo(202, 190).lineTo(216, 190).stroke({ color: 0xcbdde5, width: 2 })
      .rect(216, 186, 24, 8).fill(0xe6f4f4).stroke({ color: 0x263e43, width: 1.5 })
      .rect(218, 188, 16, 4).fill(0x74e948));
    this.plunger = this.injection.addChild(new Graphics().rect(238, 189, 10, 2).fill(0x7d9ba4).rect(246, 184, 3, 12).fill(0xc9dce2));
  }
  pose(state: VladFrame, walk: number, weight: number, scene: number, duration: number, multiplier: number) {
    const transforming = state.phase === 1, progress = Math.max(0, Math.min(1, scene / duration));
    const growth = transforming ? 1 + (multiplier - 1) * Math.max(0, Math.min(1, (progress - .5) * 2)) : state.size;
    this.scale.set(.72 * growth * state.facing, .72 * growth);
    const phase = walk * 1.55 * Math.PI * 2, a = Math.sin(phase), b = Math.cos(phase), amp = 19 * weight;
    this.body.y = 198 - 3 * Math.abs(b) * weight;
    this.body.rotation = a * 1.8 * weight * radians;
    this.frontLeg.y = 195 - Math.max(0, b) * 5 * weight; this.backLeg.y = 195 - Math.max(0, -b) * 5 * weight;
    this.frontLeg.rotation = a * amp * radians; this.backLeg.rotation = -a * amp * radians;
    this.frontArm.rotation = -a * amp * .78 * radians; this.backArm.rotation = a * amp * .85 * radians;
    this.head.rotation = a * 2.7 * weight * radians;
    // A readable windup, fast wrench sweep and smooth recovery, driven by the boss clock.
    const t = state.strikeTime;
    if (!transforming && t >= 0 && t < .52) {
      const swing = t < .12 ? -.65 * t / .12 : t < .24 ? -.65 + 2.55 * (t - .12) / .12 : 1.9 * (1 - (t - .24) / .28);
      this.frontArm.rotation = swing; this.body.rotation = -swing * .07;
    }
    this.injection.visible = transforming && progress >= .28 && progress < .85;
    this.frontArm.visible = !this.injection.visible;
    this.injection.rotation = .8 * Math.min(1, Math.max(0, (progress - .28) / .13));
    this.plunger.x = -8 * Math.max(0, Math.min(1, (progress - .45) / .12));
    if (transforming) {
      this.head.rotation = progress < .28 ? Math.sin(scene * 25) * .06 : -.08;
      this.body.rotation = progress > .5 ? Math.sin(scene * 32) * .025 : 0;
    }
  }
}
class FlightViews {
  readonly root = new Container();
  private readonly active = new Map<number, Sprite>(); private readonly pool: Sprite[] = [];
  constructor(private readonly texture: Texture, private readonly combines: boolean) { }
  reset() { for (const s of this.active.values()) { s.visible = false; this.pool.push(s); } this.active.clear(); this.root.visible = false; }
  update(samples: typeof vladKeys, motion: number) {
    this.root.visible = true;
    for (const [id, s] of this.active) if (!samples.has(id)) { this.active.delete(id); s.visible = false; this.pool.push(s); }
    for (const [id, f] of samples) {
      let s = this.active.get(id);
      if (!s && this.active.size < 128) {
        s = this.pool.pop() ?? new Sprite(this.texture); s.anchor.set(.5);
        if (!s.parent) this.root.addChild(s); this.active.set(id, s);
      }
      if (!s) continue;
      const age = Math.max(0, (motion - f.tick) / 60);
      s.visible = true; s.position.set(f.x + f.vx * age, f.y + f.vy * age);
      // The supplied combine's cutter points up. Rotation always puts that cutter first.
      s.rotation = f.angle + Math.PI / 2 + (this.combines ? 0 : motion * .25);
      s.scale.set(this.combines ? f.radius * 2 / 320 : f.radius * 4 / 100);
    }
  }
}
export class VladView {
  readonly fighter: VladRig;
  readonly keys: FlightViews; readonly combines: FlightViews;
  private walk = 0; private lastWalk = 0; private stepped = -Infinity; private weight = 0;
  constructor(art: Art) { this.fighter = new VladRig(art); this.keys = new FlightViews(art.key, false); this.combines = new FlightViews(art.combine, true); }
  reset() { this.fighter.visible = false; this.keys.reset(); this.combines.reset(); this.walk = this.lastWalk = this.weight = 0; this.stepped = -Infinity; }
  update(c: ViewFrame) {
    const state = c.world.vlad;
    this.fighter.visible = !!state && c.world.tick >= 0 && (c.world.bossHp > 0 || state.phase === 1);
    if (!state) return;
    if (state.walkTime !== this.lastWalk) { this.lastWalk = state.walkTime; this.stepped = c.now; }
    const walking = c.living && !c.cinematic && c.now - this.stepped < 160 && c.world.frost.timur.scale > 0;
    this.weight += (Number(walking) - this.weight) * (1 - Math.exp(-c.dt * 18));
    this.walk += (state.walkTime - this.walk) * (1 - Math.exp(-c.dt * 24));
    const scene = (c.world.tick - state.started) / 60 + c.extrapolate;
    this.fighter.position.set(c.bossX, c.bossY);
    this.fighter.pose(state, this.walk, this.weight, scene, c.room.settings.vladTransformationDuration, c.room.settings.vladPhaseMultiplier);
    this.keys.update(vladKeys, c.displayMotion); this.combines.update(vladCombines, c.displayMotion);
    this.keys.root.visible = this.combines.root.visible = c.living && !c.cinematic;
  }
}
