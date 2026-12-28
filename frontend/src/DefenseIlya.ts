import { Container, Sprite, type Graphics, type Texture } from 'pixi.js';
import type { DefenseArt } from './DefenseArt';

const KNIVES = 3, SCALE = .32, KNIFE = .34;
// Limb lengths and the sole of either shoe relative to its ankle, in source units.
const THIGH = 43, SHIN = 45, SOLE = 18, HEEL = -14, TOE = 34;
// The planted foot travels from +REACH to -REACH. The cycle is longer than two steps to keep
// the cadence of the other walkers at ordinary size.
const REACH = 32, CYCLE = 62, STANCE = 84;
// A knife stays in orbit until the projectile arrives, then spins away.
const IMPACT = .16, FALL = .45;

function orbit(phase: number, index: number) {
  const angle = phase * 2.6 + index * Math.PI * 2 / KNIVES;
  return { x: 62 * Math.cos(angle), y: 4 + 19 * Math.sin(angle), front: Math.sin(angle) >= 0,
    angle: Math.atan2(19 * Math.cos(angle), -62 * Math.sin(angle)) };
}

/** Tracks when each knife was spent. The first sample shows the current count without effects. */
export class Knives {
  private count: number;
  private readonly lost = Array<number>(KNIVES).fill(-Infinity);

  constructor(count = 0) { this.count = count; }

  update(count: number, time: number) {
    for (let i = count; i < this.count; i++) this.lost[i] = time;
    this.count = count;
  }

  visible(time: number) {
    let count = this.count;
    while (count < KNIVES && time - this.lost[count] < IMPACT) count++;
    return count;
  }

  /** Blocked shots must not flash as damage. */
  blocking(time: number) { return this.count > 0 || time - this.lost[0] < IMPACT + .25; }

  draw(g: Graphics, knife: (x: number, y: number, scale: number, alpha: number, rotation: number) => void,
       x: number, y: number, time: number, phase: number) {
    for (let i = this.count; i < KNIVES; i++) {
      const age = time - this.lost[i] - IMPACT;
      if (age < 0 || age > FALL) continue;
      const f = age / FALL, from = orbit(phase - age, i), side = Math.sign(from.x) || 1;
      const kx = x + from.x, ky = y + from.y;
      knife(kx + side * 48 * f, ky - 45 * f + 85 * f * f, KNIFE, 1 - f * f, from.angle + side * f * 11);
      if (f > .5) continue;
      const spark = f * 2;
      g.star(kx, ky, 6, 18 * (1 - spark), 6 * (1 - spark)).fill({ color: 0xfff3b0, alpha: 1 - spark });
      g.circle(kx, ky, 9 + 21 * spark).stroke({ color: 0xffffff, width: 3, alpha: 1 - spark });
    }
  }
}

export function ilyaWalk(root: Container, art: DefenseArt['ilya']) {
  const figure = new Container();
  figure.scale.set(SCALE);
  figure.pivot.set(176, 218);
  const blades = Array.from({ length: KNIVES }, () => {
    const blade = new Sprite(art.knife);
    blade.anchor.set(.5);
    blade.scale.set(KNIFE);
    return blade;
  });
  const behind = root.addChild(new Container());
  root.addChild(figure);
  const before = root.addChild(new Container());
  behind.addChild(...blades);

  // Cropped SVGs keep their joint at the local origin. Offsets match each viewBox.
  const part = (parent: Container, texture: Texture, x: number, y: number) => {
    const sprite = parent.addChild(new Sprite(texture));
    sprite.position.set(x, y);
    return sprite;
  };
  const joint = (parent: Container, x = 0, y = 0) => {
    const node = parent.addChild(new Container());
    node.position.set(x, y);
    return node;
  };
  const armFar = joint(figure, 202, 204);
  part(armFar, art['arm-far'], -14, -16);
  const foreFar = joint(armFar, 0, 37);
  part(foreFar, art['fore-far'], -17, -11);
  part(armFar, art['sleeve-far'], -20, -20);
  const leg = (x: number, side: 'far' | 'near') => {
    const near = side === 'near', thigh = joint(figure, x, 287);
    part(thigh, art[`thigh-${side}`], near ? -20 : -19, near ? -12 : -11);
    const shin = joint(thigh, 0, THIGH);
    part(shin, art[`shin-${side}`], near ? -16 : -15, near ? -14 : -12);
    const shoe = joint(shin, 0, SHIN);
    part(shoe, art[`shoe-${side}`], near ? -22 : -21, -8);
    return { thigh, shin, shoe };
  };
  const legFar = leg(184, 'far'), legNear = leg(167, 'near');
  const torso = part(figure, art.torso, 176, 284);
  torso.pivot.set(176 - 108, 284 - 153);
  const armNear = joint(figure, 132, 205);
  part(armNear, art['arm-near'], -15, -16);
  const foreNear = joint(armNear, 0, 37);
  part(foreNear, art['fore-near'], -18, -11);
  part(armNear, art['sleeve-near'], -21, -23);
  const head = part(figure, art.head, 174, 155);
  head.pivot.set(68, 147);

  // Two-bone IK. `pitch` tilts the shoe, and the ankle rises so that its sole never sinks.
  const place = ({ thigh, shin, shoe }: typeof legFar, x: number, lift: number, pitch: number, bob: number) => {
    const sin = Math.sin(pitch), low = SOLE * Math.cos(pitch) + Math.max(TOE * sin, HEEL * sin);
    const y = STANCE + SOLE - low - lift - bob;
    const d = Math.min(THIGH + SHIN - .1, Math.hypot(x, y));
    const upper = Math.atan2(-x, y) - Math.acos((THIGH ** 2 + d * d - SHIN ** 2) / (2 * THIGH * d));
    const bend = Math.PI - Math.acos((THIGH ** 2 + SHIN ** 2 - d * d) / (2 * THIGH * SHIN));
    thigh.y = 287 + bob;
    thigh.rotation = upper;
    shin.rotation = bend;
    shoe.rotation = pitch - upper - bend;
  };
  const step = (limb: typeof legFar, phase: number, bob: number) => {
    const p = phase - Math.floor(phase);
    if (p < .5) {
      // Land on the heel, roll flat, then push off the toe.
      const s = p * 2, land = Math.max(0, 1 - s / .2), push = Math.max(0, (s - .65) / .35);
      place(limb, REACH * (1 - 2 * s), 0, .4 * push * push - .18 * land, bob);
    } else {
      const s = p * 2 - 1, ease = s * s * (3 - 2 * s);
      place(limb, REACH * (2 * s - 1), 15 * Math.sin(Math.PI * s), .4 - .58 * ease, bob);
    }
  };

  return (distance: number, moving: boolean, time: number, effects: { knives?: number }) => {
    const phase = distance / CYCLE, turn = phase * Math.PI * 2;
    // Lowest at heel contact, highest as one leg passes the other.
    const bob = moving ? 2.2 * Math.cos(2 * turn) : 0;
    if (moving) {
      step(legNear, phase, bob);
      step(legFar, phase + .5, bob);
    } else {
      place(legNear, -11, 0, 0, 0);
      place(legFar, 13, 0, 0, 0);
    }
    const swing = moving ? Math.cos(turn) : 0, lean = moving ? .035 : 0;
    torso.y = 284 + bob;
    torso.rotation = lean;
    head.position.set(174 + 129 * lean, 155 + bob);
    head.rotation = lean + (moving ? .02 * Math.sin(2 * turn) : 0);
    // Arms oppose their legs. The elbow folds only on the way forward.
    armNear.position.set(132 + 79 * lean, 205 + bob);
    armFar.position.set(202 + 79 * lean, 204 + bob);
    armNear.rotation = .07 + .42 * swing;
    armFar.rotation = -.07 - .42 * swing;
    foreNear.rotation = -.23 - .3 * Math.max(0, -swing);
    foreFar.rotation = -.23 - .3 * Math.max(0, swing);

    // Facing mirrors the whole rig. Undo it for the orbit so that turning never makes knives jump.
    const facing = Math.sign(root.scale.x) || 1;
    blades.forEach((blade, i) => {
      blade.visible = i < (effects.knives ?? 0);
      if (!blade.visible) return;
      const at = orbit(time, i), parent = at.front ? before : behind;
      if (blade.parent !== parent) parent.addChild(blade);
      blade.position.set(at.x * facing, at.y);
      blade.scale.x = KNIFE * facing;
      blade.rotation = at.angle * facing;
    });
  };
}
