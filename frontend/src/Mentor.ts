import { Assets, Container, Graphics, Sprite, Texture } from 'pixi.js';
import { MentorFinaleView } from './MentorFinale';
import { sharedLoad } from './sharedLoad.mjs';
import { ARENA_WIDTH, ARENA_HEIGHT } from './arenaGeometry.mjs';
import { mentorFlights, mentorMoney, type MentorFrame } from './store';
import type { ViewFrame } from './views/types';

const names = ['torso', 'headbob', 'armL', 'armR', 'legL', 'legR', 'shinL', 'shinR', 'torpedo', 'flame', 'money', 'alexander', 'table', 'plane'] as const;
type Art = Record<typeof names[number], Texture>;
export const mentorTextures = sharedLoad(() => Promise.all(names.map(async name =>
  [name, await Assets.load<Texture>((name === 'alexander' || name === 'table' || name === 'plane' ? `/assets/alexander/${name === 'alexander' ? 'character' : name}.svg` : `/assets/mentor/${name}.svg`))])) .then(entries => Object.fromEntries(entries) as Art));
const radians = Math.PI / 180;
const BEAMS_PER_AXIS = 7, TORPEDO_SCALE = 1.4;
// Match the reference CSS ease-in-out keyframes without SVG/CSS work during rendering.
function ease(t: number) { return t * t * (3 - 2 * t); }
function swing(phase: number, a: number, b: number) { return a + (b - a) * ease(phase < .5 ? phase * 2 : 2 - phase * 2); }
function knee(t: number) {
  if (t < .25) return -5 + 40 * ease(t / .25);
  if (t < .55) return 35 * (1 - ease((t - .25) / .3));
  if (t < .8) return 0;
  return -5 * ease((t - .8) / .2);
}
function part(texture: Texture, x: number, y: number) {
  const root = new Container(); root.pivot.set(x, y); root.position.set(x, y); root.addChild(new Sprite(texture)); return root;
}
export class MentorRig extends Container {
  private readonly body = this.addChild(new Container());
  private readonly leftLeg: Container; private readonly rightLeg: Container;
  private readonly leftShin: Container; private readonly rightShin: Container;
  private readonly leftArm: Container; private readonly rightArm: Container; private readonly head: Container;
  constructor(art: Art) {
    super(); this.pivot.set(180, 160);
    this.rightArm = this.body.addChild(part(art.armR, 214, 126));
    this.rightLeg = this.body.addChild(part(art.legR, 194, 210));
    this.rightShin = this.rightLeg.addChild(part(art.shinR, 194, 263));
    this.leftLeg = this.body.addChild(part(art.legL, 165, 210));
    this.leftShin = this.leftLeg.addChild(part(art.shinL, 165, 263));
    this.body.addChild(new Sprite(art.torso));
    this.leftArm = this.body.addChild(part(art.armL, 145, 126));
    this.head = this.body.addChild(part(art.headbob, 180, 111));
  }
  pose(state: Pick<MentorFrame, 'facing'>, walkTime: number, weight: number) {
    this.scale.set(.65 * state.facing, .65);
    const t = (walkTime / .94) % 1, opposite = (t + .5) % 1;
    this.body.y = -5 * (1 - Math.cos(t * Math.PI * 4)) / 2 * weight;
    this.head.rotation = swing(t, -2, 2) * radians * weight;
    this.leftLeg.rotation = swing(t, 24, -25) * radians * weight; this.rightLeg.rotation = swing(opposite, 24, -25) * radians * weight;
    this.leftShin.rotation = knee(t) * radians * weight; this.rightShin.rotation = knee(opposite) * radians * weight;
    this.leftArm.rotation = swing(opposite, 19, -19) * radians * weight; this.rightArm.rotation = swing(t, 19, -19) * radians * weight;
  }
}
class TorpedoView {
  readonly root = new Container();
  readonly flame: Sprite;
  constructor(art: Art) {
    this.flame = this.root.addChild(new Sprite(art.flame)); this.flame.anchor.set(1, .5); this.flame.position.x = -30 * TORPEDO_SCALE;
    const body = this.root.addChild(new Sprite(art.torpedo)); body.anchor.set(.5); body.scale.set(TORPEDO_SCALE);
    this.flame.scale.set(TORPEDO_SCALE);
  }
}
class MoneyView {
  readonly root = new Container();
  readonly notes: Sprite[];
  event!: MentorFrame['money'][number];
  constructor(art: Art) {
    this.notes = Array.from({ length: 3 }, () => { const s = this.root.addChild(new Sprite(art.money)); s.anchor.set(.5); s.scale.set(.55); return s; });
  }
}
export class MentorView {
  readonly fighter: MentorRig;
  readonly finale: MentorFinaleView;
  readonly ground = new Container(); readonly flights = new Container(); readonly effects = new Container();
  private readonly aura = this.ground.addChild(new Graphics().circle(0, 0, 1).fill({ color: 0x68d49b, alpha: .09 }).stroke({ color: 0x91e9ba, alpha: .55, width: .012 }));
  private readonly auraRing = this.ground.addChild(new Graphics());
  private readonly beams = Array.from({ length: BEAMS_PER_AXIS }, () => {
    const root = this.ground.addChild(new Container());
    const layers = [0x2199f2, 0x60dcff, 0xe7fcff].map(color => { const s = root.addChild(new Sprite(Texture.WHITE)); s.tint = color; s.anchor.set(.5); return s; });
    return { root, layers };
  });
  private readonly active = new Map<number, TorpedoView>(); private readonly pool: TorpedoView[] = [];
  private readonly money: MoneyView[] = []; private readonly moneyPool: MoneyView[] = [];
  private walk = 0; private lastWalk = 0; private lastStepAt = -Infinity; private walkWeight = 0;
  constructor(private readonly art: Art) {
    this.fighter = new MentorRig(art); this.finale = new MentorFinaleView(art);
    for (let i = 0; i < 16; i++) {
      const a = i * Math.PI / 8;
      this.auraRing.arc(0, 0, 1, a, a + .12).stroke({ color: 0x92e4b7, alpha: .7, width: .016 });
    }
  }
  reset() {
    this.finale.reset();
    this.fighter.visible = this.ground.visible = this.flights.visible = this.effects.visible = false;
    for (const f of this.active.values()) { f.root.visible = false; this.pool.push(f); } this.active.clear();
    while (this.money.length) { const m = this.money.pop()!; m.root.visible = false; this.moneyPool.push(m); }
    this.walk = this.lastWalk = this.walkWeight = 0; this.lastStepAt = -Infinity;
  }
  update(c: ViewFrame) {
    const state = c.world.mentor, settings = c.room.settings;
    this.finale.update(c);
    const alive = c.living && !c.cinematic && c.world.bossHp > 0 && !!state;
    this.fighter.visible = !!state && c.world.tick >= 0 && (c.world.bossHp > 0 || c.cinematic);
    this.ground.visible = this.flights.visible = alive; this.effects.visible = c.living && !c.cinematic;
    if (!state) { mentorMoney.length = 0; return; }
    // Ease the sampled gait clock without changing the authoritative body position.
    if (state.walkTime !== this.lastWalk) { this.lastWalk = state.walkTime; this.lastStepAt = c.now; }
    const walking = alive && c.now - this.lastStepAt < 160 && c.world.frost.timur.scale > 0;
    this.walkWeight += (Number(walking) - this.walkWeight) * (1 - Math.exp(-c.dt * 18));
    this.walk += (state.walkTime - this.walk) * (1 - Math.exp(-c.dt * 24));
    this.fighter.position.set(c.bossX, c.bossY); this.fighter.pose(state, this.walk, state.mentorEyes.phase ? 0 : this.walkWeight);
    const radius = settings.mentorAuraRadius;
    this.aura.visible = this.auraRing.visible = alive && radius > 0 && c.world.frost.timur.scale > 0;
    this.aura.position.set(c.bossX, c.bossY); this.aura.scale.set(radius);
    this.auraRing.position.set(c.bossX, c.bossY); this.auraRing.scale.set(radius * (.98 + .02 * Math.sin(c.displayMotion * .08)));
    this.auraRing.rotation = c.displayMotion * .008;
    const pulse = .9 + .1 * Math.sin(c.displayMotion * .6), width = settings.mentorBeamWidth;
    for (let i = 0; i < this.beams.length; i++) {
      const beam = this.beams[i], vertical = state.beamAxis === 1, fraction = (i + 1) / (BEAMS_PER_AXIS + 1);
      beam.root.visible = alive && state.beamPhase !== 0;
      beam.root.position.set(vertical ? ARENA_WIDTH * fraction : ARENA_WIDTH / 2, vertical ? ARENA_HEIGHT / 2 : ARENA_HEIGHT * fraction);
      beam.root.rotation = vertical ? Math.PI / 2 : 0;
      const firing = state.beamPhase === 2;
      for (let j = 0; j < 3; j++) {
        const sprite = beam.layers[j]; sprite.width = vertical ? ARENA_HEIGHT : ARENA_WIDTH;
        sprite.height = width * (j === 0 ? 1.65 : j === 1 ? 1 : .22);
        sprite.alpha = firing ? (j === 0 ? .12 : j === 1 ? .68 : .95) * pulse : (j === 0 ? .035 : j === 1 ? .12 : .24) * (.7 + .3 * Math.sin(c.displayMotion * .25) ** 2);
      }
    }
    for (const [id, f] of this.active) if (!mentorFlights.has(id)) { this.active.delete(id); f.root.visible = false; this.pool.push(f); }
    for (const [id, sample] of mentorFlights) {
      let f = this.active.get(id);
      if (!f && this.active.size < 128) {
        f = this.pool.pop() ?? new TorpedoView(this.art); if (!f.root.parent) this.flights.addChild(f.root); this.active.set(id, f);
      }
      if (!f) continue;
      const motion = c.displayMotion, old = sample.previous;
      const blend = old && sample.tick > old.tick ? Math.max(0, Math.min(1, (motion - old.tick) / (sample.tick - old.tick))) : 1;
      const age = Math.max(0, (motion - sample.tick) / 60);
      f.root.visible = true;
      f.root.position.set(old && blend < 1 ? old.x + (sample.x - old.x) * blend : sample.x + sample.vx * age,
        old && blend < 1 ? old.y + (sample.y - old.y) * blend : sample.y + sample.vy * age);
      const delta = old ? Math.atan2(Math.sin(sample.angle - old.angle), Math.cos(sample.angle - old.angle)) : 0;
      f.root.rotation = old && blend < 1 ? old.angle + delta * blend : sample.angle;
      f.flame.scale.set(TORPEDO_SCALE * (1 + .2 * Math.sin(motion * 1.7 + id)), TORPEDO_SCALE * (1 + .12 * Math.cos(motion + id)));
    }
    for (const event of mentorMoney) {
      if (this.money.length >= 96 || (c.displayMotion - event.tick) / 60 > .75) continue;
      const m = this.moneyPool.pop() ?? new MoneyView(this.art); m.event = event; m.root.visible = true;
      if (!m.root.parent) this.effects.addChild(m.root); this.money.push(m);
    }
    mentorMoney.length = 0;
    for (let i = this.money.length - 1; i >= 0; i--) {
      const m = this.money[i], age = (c.displayMotion - m.event.tick) / 60;
      if (age >= .85) { m.root.visible = false; this.moneyPool.push(m); this.money[i] = this.money[this.money.length - 1]; this.money.pop(); continue; }
      for (let n = 0; n < m.notes.length; n++) {
        const t = Math.max(0, Math.min(1, (age - n * .07) / .65)), bend = Math.sin(t * Math.PI);
        m.notes[n].position.set(m.event.x + (c.bossX - m.event.x) * t + bend * (n - 1) * 32,
          m.event.y + (c.bossY - 30 - m.event.y) * t - bend * 48);
        m.notes[n].rotation = Math.sin(t * 11 + n) * .35; m.notes[n].alpha = t > .85 ? (1 - t) / .15 : 1;
      }
    }
  }
}
